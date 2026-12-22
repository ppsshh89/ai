package com.ppsshh89.fourai.api

import com.ppsshh89.fourai.data.AiElement
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 4단계 동료 토론 티키타카 프롬프트 조립기 단위 테스트
 */
class DebatePromptsTest {

    private val q = "100만원대 직장인 문서작업 노트북 추천해줘"

    @Test
    fun `1단계 Hydrogen 초안 제안 말투 및 질문 포함 검증`() {
        val spec = DebatePrompts.build(AiElement.HYDROGEN, q, emptyMap())
        assertTrue(spec.systemInstruction.contains("내가 먼저 핵심부터 찾아봤는데~"))
        assertTrue(spec.userPrompt.contains(q))
    }

    @Test
    fun `2단계 Helium 앞선 Hydrogen 발언 인용 및 반박 보완 지시 검증`() {
        val hText = "레노버 아이디어패드 슬림5와 삼성 갤럭시북이 대표 후보야."
        val spec = DebatePrompts.build(
            AiElement.HELIUM,
            q,
            mapOf(AiElement.HYDROGEN to hText)
        )
        assertTrue(spec.systemInstruction.contains("하이드로젠 말도 맞는데"))
        assertTrue(spec.userPrompt.contains(hText))
    }

    @Test
    fun `3단계 Neon 두 발언 인용 및 팩트체크 말투 검증`() {
        val hText = "갤럭시북 기본형이 무난해."
        val heText = "가성비는 라이젠 노트북이 낫지."
        val spec = DebatePrompts.build(
            AiElement.NEON,
            q,
            mapOf(AiElement.HYDROGEN to hText, AiElement.HELIUM to heText)
        )
        assertTrue(spec.systemInstruction.contains("잠깐, 둘 다 놓친 게 있어!"))
        assertTrue(spec.userPrompt.contains(hText))
        assertTrue(spec.userPrompt.contains(heText))
    }

    @Test
    fun `4단계 Carbon 의장 2줄 요약 및 고추론 폴백 지시문 반영 검증`() {
        val collected = mapOf(
            AiElement.HYDROGEN to "초안",
            AiElement.HELIUM to "보완",
            AiElement.NEON to "검증"
        )
        val normal = DebatePrompts.build(AiElement.CARBON, q, collected, highReasoningFallback = false)
        val high = DebatePrompts.build(AiElement.CARBON, q, collected, highReasoningFallback = true)

        assertTrue(normal.systemInstruction.contains("쟁점 2줄 요약"))
        assertTrue(normal.userPrompt.contains("초안") && normal.userPrompt.contains("보완") && normal.userPrompt.contains("검증"))
        assertFalse(normal.systemInstruction.contains("[고추론 검증 모드]"))
        assertTrue(high.systemInstruction.contains("[고추론 검증 모드]"))
    }
}
