package com.ppsshh89.fourai.api

import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GeminiApiClient 엔드포인트·요청 본문·응답 파싱·자동 폴백 단위 테스트
 */
class GeminiApiClientTest {

    private val dummyPrompt = DebatePromptSpec(
        systemInstruction = "너는 한국어 테스트 도우미야.",
        userPrompt = "안녕하세요"
    )

    @Test
    fun `공식 Gemini generateContent 엔드포인트 URL 조립 검증`() {
        val url = GeminiApiClient.buildEndpointUrl("gemini-helium")
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-helium:generateContent",
            url
        )
    }

    @Test
    fun `gemini-helium 요청 JSON은 sampling 파라미터 없이 thinkingLevel을 포함`() {
        val json = GeminiApiClient.buildRequestBodyJson(
            model = "gemini-helium",
            prompt = dummyPrompt,
            thinkingLevel = "MEDIUM"
        )
        val root = JSONObject(json)
        val genConfig = root.getJSONObject("generationConfig")
        assertFalse("temperature는 생략되어야 함", genConfig.has("temperature"))
        assertFalse("topP는 생략되어야 함", genConfig.has("topP"))
        assertFalse("topK는 생략되어야 함", genConfig.has("topK"))
        assertEquals("MEDIUM", genConfig.getJSONObject("thinkingConfig").getString("thinkingLevel"))
    }

    @Test
    fun `gemini-2_5-pro 요청 JSON은 thinkingConfig를 생략해 호환성 확보`() {
        val json = GeminiApiClient.buildRequestBodyJson(
            model = "gemini-2.5-pro",
            prompt = dummyPrompt,
            thinkingLevel = "HIGH"
        )
        val root = JSONObject(json)
        assertFalse("구모델에는 thinkingConfig가 생략되어야 함", root.has("generationConfig"))
    }

    @Test
    fun `응답 JSON에서 thought 파트를 제외하고 마크다운을 깔끔하게 정규화`() {
        val responseJson = """
            {
              "candidates": [{
                "content": {
                  "parts": [
                    {"text": "내부 생각 과정입니다", "thought": true},
                    {"text": "```markdown\n- **핵심 1** 요약\n* **핵심 2** 정리\n```"}
                  ]
                }
              }]
            }
        """.trimIndent()

        val parsed = GeminiApiClient.parseResponseText(responseJson)
        assertFalse(parsed.contains("내부 생각 과정"))
        assertFalse(parsed.contains("```"))
        assertEquals("• **핵심 1** 요약\n• **핵심 2** 정리", parsed)
    }

    @Test
    fun `1차 모델 실패 시 2차 폴백 모델로 자동 전환`() = runBlocking {
        val calledUrls = mutableListOf<String>()
        val client = GeminiApiClient { url, _, _, _ ->
            calledUrls.add(url)
            if (url.contains("gemini-helium")) {
                RawHttpResponse(429, """{"error":{"message":"quota exceeded"}}""")
            } else {
                RawHttpResponse(200, """{"candidates":[{"content":{"parts":[{"text":"폴백 성공 응답"}]}}]}""")
            }
        }

        val result = client.generateWithFallback(
            apiKey = "AIzaTestKey1234",
            primaryModel = "gemini-helium",
            fallbackModel = "gemini-2.5-flash",
            primaryPrompt = dummyPrompt,
            isChairman = false
        )

        assertTrue(result is ApiCallResult.Success)
        val ok = result as ApiCallResult.Success
        assertEquals("gemini-2.5-flash", ok.modelUsed)
        assertTrue(ok.usedFallback)
        assertEquals("폴백 성공 응답", ok.text)
        assertEquals(2, calledUrls.size)
    }

    @Test
    fun `4단계 의장 모델 실패 시 고추론 폴백 프롬프트로 gemini-helium 호출`() = runBlocking {
        val seenBodies = mutableListOf<String>()
        val client = GeminiApiClient { url, _, body, _ ->
            seenBodies.add(body)
            if (url.contains("gemini-2.5-pro")) {
                RawHttpResponse(404, """{"error":{"message":"model not found"}}""")
            } else {
                RawHttpResponse(200, """{"candidates":[{"content":{"parts":[{"text":"의장 최종 리포트"}]}}]}""")
            }
        }

        val highPrompt = DebatePromptSpec("고추론 시스템 프롬프트", "고추론 사용자 프롬프트")
        val result = client.generateWithFallback(
            apiKey = "AIzaTestKey1234",
            primaryModel = "gemini-2.5-pro",
            fallbackModel = "gemini-helium",
            primaryPrompt = dummyPrompt,
            isChairman = true,
            fallbackPromptBuilder = { highPrompt }
        )

        assertTrue(result is ApiCallResult.Success)
        val ok = result as ApiCallResult.Success
        assertEquals("gemini-helium", ok.modelUsed)
        assertTrue(ok.usedFallback)
        assertTrue("고추론 프롬프트가 전달되어야 함", seenBodies[1].contains("고추론 시스템 프롬프트"))
        assertTrue("의장 폴백은 HIGH 추론이어야 함", seenBodies[1].contains("\"HIGH\""))
    }

    @Test
    fun `thinkingConfig로 HTTP 400 발생 시 thinkingConfig 없이 1회 즉시 재시도`() = runBlocking {
        var callCount = 0
        val client = GeminiApiClient { _, _, body, _ ->
            callCount++
            if (body.contains("thinkingConfig")) {
                RawHttpResponse(400, """{"error":{"message":"unknown field thinkingConfig"}}""")
            } else {
                RawHttpResponse(200, """{"candidates":[{"content":{"parts":[{"text":"재시도 성공"}]}}]}""")
            }
        }

        val result = client.generateWithFallback(
            apiKey = "AIzaTestKey1234",
            primaryModel = "gemini-helium",
            fallbackModel = "gemini-2.5-flash",
            primaryPrompt = dummyPrompt,
            isChairman = false
        )

        assertTrue(result is ApiCallResult.Success)
        assertEquals(2, callCount)
        assertEquals("gemini-helium", (result as ApiCallResult.Success).modelUsed)
    }

    @Test
    fun `API 키 인증 오류 403은 불필요한 폴백 없이 즉시 실패 반환`() = runBlocking {
        var callCount = 0
        val client = GeminiApiClient { _, _, _, _ ->
            callCount++
            RawHttpResponse(403, """{"error":{"message":"forbidden"}}""")
        }

        val result = client.generateWithFallback(
            apiKey = "BadKey",
            primaryModel = "gemini-helium",
            fallbackModel = "gemini-2.5-flash",
            primaryPrompt = dummyPrompt,
            isChairman = false
        )

        assertTrue(result is ApiCallResult.Failure)
        assertEquals(1, callCount)
        assertTrue((result as ApiCallResult.Failure).message.contains("권한이 거부"))
    }

    @Test
    fun `HTTP 오류 코드별 한국어 안내 메시지 변환 검증`() {
        assertTrue(GeminiApiClient.extractErrorMessage(400, """{"error":{"message":"API_KEY_INVALID"}}""").contains("유효하지"))
        assertTrue(GeminiApiClient.extractErrorMessage(404, """{"error":{"message":"not found"}}""").contains("찾을 수 없"))
        assertTrue(GeminiApiClient.extractErrorMessage(429, """{"error":{"message":"rate limit"}}""").contains("한도"))
        assertTrue(GeminiApiClient.extractErrorMessage(503, """{"error":{"message":"unavailable"}}""").contains("서버 일시 오류"))
    }
}
