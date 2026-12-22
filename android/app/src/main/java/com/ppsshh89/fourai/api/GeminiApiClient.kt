package com.ppsshh89.fourai.api

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder

/**
 * Gemini 공식 REST API 호출 결과
 */
sealed class ApiCallResult {
    data class Success(
        val text: String,
        val modelUsed: String,
        val usedFallback: Boolean = false,
        val fallbackNotice: String = ""
    ) : ApiCallResult()

    data class Failure(
        val message: String,
        val httpCode: Int = 0
    ) : ApiCallResult()
}

/**
 * 저수준 HTTP 실행 응답 (단위 테스트에서 가짜 transport를 주입할 수 있도록 분리)
 */
data class RawHttpResponse(
    val code: Int,
    val body: String
)

/**
 * 공식 Google Gemini REST API 경량 클라이언트.
 * 엔드포인트: https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent
 * 인증: x-goog-api-key 헤더 사용 (URL 쿼리 노출 방지)
 */
class GeminiApiClient(
    private val httpExecutor: (url: String, apiKey: String, jsonBody: String, timeoutMs: Int) -> RawHttpResponse =
        ::defaultHttpPost
) {

    /**
     * 1차 모델 호출 실패 시 2차 폴백 모델로 자동 전환하며 답변을 생성한다.
     * highReasoningFallbackBuilder가 주어지면 폴백 시 고추론 프롬프트로 교체해 호출한다.
     */
    suspend fun generateWithFallback(
        apiKey: String,
        primaryModel: String,
        fallbackModel: String,
        primaryPrompt: DebatePromptSpec,
        isChairman: Boolean,
        fallbackPromptBuilder: (() -> DebatePromptSpec)? = null
    ): ApiCallResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext ApiCallResult.Failure("API 키가 설정되지 않았습니다. 우측 상단 ⚙️ 설정에서 Google AI Studio 무료 키를 등록해 주세요.")
        }

        val firstModel = primaryModel.trim()
        val secondModel = fallbackModel.trim()

        val firstAttempt = callModelSafely(
            apiKey = cleanKey,
            model = firstModel,
            prompt = primaryPrompt,
            thinkingLevel = if (isChairman) "HIGH" else "MEDIUM"
        )
        if (firstAttempt is ApiCallResult.Success) {
            return@withContext firstAttempt
        }

        val firstError = firstAttempt as ApiCallResult.Failure
        // API 키 자체 오류(401/403)는 모델을 바꿔도 동일하게 실패하므로 즉시 안내
        if (firstError.httpCode == 401 || firstError.httpCode == 403 || firstError.message.contains("API 키가 유효하지")) {
            return@withContext firstError
        }

        // 1차와 2차 모델이 같다면 중복 호출 생략
        if (secondModel.isBlank() || secondModel == firstModel) {
            return@withContext firstError
        }

        val fallbackPrompt = fallbackPromptBuilder?.invoke() ?: primaryPrompt
        val secondAttempt = callModelSafely(
            apiKey = cleanKey,
            model = secondModel,
            prompt = fallbackPrompt,
            // 의장 폴백은 고추론(HIGH) 적용
            thinkingLevel = if (isChairman) "HIGH" else "MEDIUM"
        )
        return@withContext when (secondAttempt) {
            is ApiCallResult.Success -> secondAttempt.copy(
                usedFallback = true,
                fallbackNotice = "$firstModel 호출 실패로 $secondModel 자동 폴백"
            )
            is ApiCallResult.Failure -> ApiCallResult.Failure(
                message = "1차($firstModel): ${firstError.message}\n2차 폴백($secondModel): ${secondAttempt.message}",
                httpCode = secondAttempt.httpCode
            )
        }
    }

    /**
     * 설정 다이얼로그 [연결 테스트] 버튼용 최소 호출 검증
     */
    suspend fun testConnection(apiKey: String, model: String): ApiCallResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext ApiCallResult.Failure("먼저 API 키를 입력해 주세요.")
        }
        val cleanModel = model.trim().ifBlank { ApiSettings.DEFAULT_PANEL_MODEL }
        callModelSafely(
            apiKey = cleanKey,
            model = cleanModel,
            prompt = DebatePromptSpec(
                systemInstruction = "한국어로 아주 짧게 한 문장으로만 답해.",
                userPrompt = "연결 확인 중이야. '연결 정상'이라고만 짧게 답해줘."
            ),
            thinkingLevel = "MINIMAL"
        )
    }

    private fun callModelSafely(
        apiKey: String,
        model: String,
        prompt: DebatePromptSpec,
        thinkingLevel: String
    ): ApiCallResult {
        val useThinking = supportsThinkingLevel(model)
        val firstRes = executeOnce(apiKey, model, prompt, useThinking, thinkingLevel)
        if (firstRes is ApiCallResult.Success) return firstRes

        val fail = firstRes as ApiCallResult.Failure
        // 일부 구버전/프록시 환경에서 thinkingConfig가 400 INVALID_ARGUMENT를 내면 thinkingConfig 없이 1회 재시도
        if (useThinking && fail.httpCode == 400) {
            return executeOnce(apiKey, model, prompt, includeThinkingConfig = false, thinkingLevel = thinkingLevel)
        }
        return fail
    }

    private fun executeOnce(
        apiKey: String,
        model: String,
        prompt: DebatePromptSpec,
        includeThinkingConfig: Boolean,
        thinkingLevel: String
    ): ApiCallResult {
        val url = buildEndpointUrl(model)
        val body = buildRequestBodyJson(
            model = model,
            prompt = prompt,
            includeThinkingConfig = includeThinkingConfig,
            thinkingLevel = thinkingLevel
        )

        val response = try {
            httpExecutor(url, apiKey, body, REQUEST_TIMEOUT_MS)
        } catch (_: SocketTimeoutException) {
            return ApiCallResult.Failure("응답 대기 시간이 초과되었습니다($model). 잠시 후 다시 시도해 주세요.")
        } catch (e: IOException) {
            return ApiCallResult.Failure("네트워크 연결 오류($model): ${e.localizedMessage ?: "인터넷 상태를 확인해 주세요."}")
        } catch (e: Exception) {
            return ApiCallResult.Failure("요청 오류($model): ${e.localizedMessage ?: "알 수 없는 오류"}")
        }

        if (response.code !in 200..299) {
            return ApiCallResult.Failure(
                message = extractErrorMessage(response.code, response.body),
                httpCode = response.code
            )
        }

        val parsed = parseResponseText(response.body)
        if (parsed.isBlank()) {
            return ApiCallResult.Failure("모델($model)에서 빈 응답이 반환되었습니다. 다시 시도하거나 다른 모델명을 선택해 주세요.", response.code)
        }

        return ApiCallResult.Success(text = parsed, modelUsed = model)
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models/"
        private const val REQUEST_TIMEOUT_MS = 45_000

        /** 공식 Gemini REST API generateContent 엔드포인트 조립 */
        fun buildEndpointUrl(model: String): String {
            val encoded = URLEncoder.encode(model.trim(), "UTF-8").replace("+", "%20")
            return "$BASE_URL$encoded:generateContent"
        }

        /** Gemini Helium / Gemini 4 계열 여부 (temperature 대신 thinkingLevel 사용) */
        fun supportsThinkingLevel(model: String): Boolean {
            val m = model.trim().lowercase()
            return m.startsWith("gemini-helium") ||
                m.startsWith("gemini-4-") ||
                m.startsWith("gemini-3.8-") ||
                m.startsWith("gemini-3.6-")
        }

        /**
         * generateContent 요청 JSON 바디 생성.
         * Gemini Helium 공식 마이그레이션 가이드에 따라 temperature/topP/topK는 생략하고 thinkingLevel만 지정한다.
         */
        fun buildRequestBodyJson(
            model: String,
            prompt: DebatePromptSpec,
            includeThinkingConfig: Boolean = supportsThinkingLevel(model),
            thinkingLevel: String = "MEDIUM"
        ): String {
            val root = JSONObject()

            if (prompt.systemInstruction.isNotBlank()) {
                root.put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", prompt.systemInstruction))
                    )
                )
            }

            root.put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt.userPrompt))
                        )
                )
            )

            val genConfig = JSONObject()
            if (includeThinkingConfig && supportsThinkingLevel(model)) {
                genConfig.put(
                    "thinkingConfig",
                    JSONObject().put("thinkingLevel", thinkingLevel)
                )
            }
            if (genConfig.length() > 0) {
                root.put("generationConfig", genConfig)
            }

            return root.toString()
        }

        /**
         * generateContent JSON 응답에서 thought(내부 추론) 파트를 제외한 실제 답변 텍스트만 깔끔하게 추출한다.
         */
        fun parseResponseText(responseJson: String): String {
            return runCatching {
                val root = JSONObject(responseJson)
                val candidates = root.optJSONArray("candidates") ?: return ""
                if (candidates.length() == 0) return ""
                val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
                val parts = content.optJSONArray("parts") ?: return ""

                val sb = StringBuilder()
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val txt = part.optString("text", "")
                    if (txt.isNotEmpty()) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(txt)
                    }
                }
                cleanAssistantText(sb.toString())
            }.getOrDefault("")
        }

        /**
         * 모델 응답을 단톡방 말풍선에 맞게 가볍게 정규화한다.
         */
        fun cleanAssistantText(raw: String): String {
            var text = raw.replace("\r", "").trim()
            // 혹시 전체를 ```markdown ... ``` 코드펜스로 감싸 보낸 경우 벗겨냄
            if (text.startsWith("```") && text.endsWith("```")) {
                val firstNewline = text.indexOf('\n')
                val lastFence = text.lastIndexOf("```")
                if (firstNewline in 0 until lastFence) {
                    text = text.substring(firstNewline + 1, lastFence).trim()
                }
            }
            // "- " 또는 "* " 불릿을 통일된 "• "로 변환 (볼드 ** 문법은 건드리지 않음)
            val lines = text.lines().map { line ->
                val trimmed = line.trimStart()
                when {
                    trimmed.startsWith("- ") -> "• " + trimmed.removePrefix("- ").trimStart()
                    trimmed.startsWith("* ") && !trimmed.startsWith("**") -> "• " + trimmed.removePrefix("* ").trimStart()
                    else -> line.trimEnd()
                }
            }
            return lines.joinToString("\n")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
        }

        /**
         * HTTP 오류 코드 및 Gemini 오류 JSON을 사용자 친화적 한국어 메시지로 변환한다.
         */
        fun extractErrorMessage(httpCode: Int, errorBody: String): String {
            val serverMsg = runCatching {
                JSONObject(errorBody).optJSONObject("error")?.optString("message", "").orEmpty()
            }.getOrDefault("")
            val lower = serverMsg.lowercase()

            return when {
                httpCode == 400 && (lower.contains("api key") || lower.contains("api_key_invalid")) ->
                    "API 키가 유효하지 않습니다. 설정(⚙️)에서 Google AI Studio 키를 다시 확인해 주세요."
                httpCode == 401 || httpCode == 403 ->
                    "API 키 권한이 거부되었습니다(HTTP $httpCode). 키 상태나 제한 설정을 확인해 주세요."
                httpCode == 404 ->
                    "모델을 찾을 수 없거나 현재 키에서 지원되지 않습니다(HTTP 404)." +
                        if (serverMsg.isNotBlank()) " ($serverMsg)" else ""
                httpCode == 429 ->
                    "무료 티어 요청 한도를 잠시 초과했습니다(HTTP 429). 잠시 후 다시 시도하거나 설정에서 폴백 모델을 바꿔 주세요."
                httpCode >= 500 ->
                    "Google Gemini 서버 일시 오류입니다(HTTP $httpCode). 잠시 후 재시도해 주세요."
                serverMsg.isNotBlank() ->
                    "API 오류(HTTP $httpCode): $serverMsg"
                else ->
                    "API 호출 실패(HTTP $httpCode)"
            }
        }

        private fun defaultHttpPost(
            urlStr: String,
            apiKey: String,
            jsonBody: String,
            timeoutMs: Int
        ): RawHttpResponse {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection)
            return try {
                conn.requestMethod = "POST"
                conn.connectTimeout = 15_000
                conn.readTimeout = timeoutMs
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("x-goog-api-key", apiKey)

                conn.outputStream.use { out ->
                    out.write(jsonBody.toByteArray(Charsets.UTF_8))
                    out.flush()
                }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                RawHttpResponse(code, body)
            } finally {
                conn.disconnect()
            }
        }
    }
}
