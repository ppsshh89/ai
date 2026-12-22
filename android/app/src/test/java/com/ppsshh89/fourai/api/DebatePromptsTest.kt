package com.ppsshh89.fourai.api

import com.ppsshh89.fourai.data.AiElement
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 찰진 단톡방 구어체 4단계 티키타카 프롬프트 조립기 단위 테스트
 */
class DebatePromptsTest {

    private val q = "100만원대 직장인 문서작업 노트북 추천해줘"

    @Test
    fun `1단계 Hydrogen 구어체 첫 톡 및 보고서 금지 문맥 격리 검증`() {
        val spec = DebatePrompts.build(AiElement.HYDROGEN, q, emptyMap())
        assertTrue(spec.systemInstruction.contains("내가 먼저 알아봤는데~"))
        assertTrue(spec.systemInstruction.contains("3~4줄"))
        assertTrue(spec.systemInstruction.contains("이전 채팅방 주제"))
        assertTrue(spec.userPrompt.contains("[현재 질문]"))
        assertTrue(spec.userPrompt.contains(q))
    }

    @Test
    fun `2단계 Helium 하이드로젠 발언 태클 및 대안 제시 검증`() {
        val hText = "레노버 아이디어패드 슬림5랑 갤럭시북이 무난해."
        val spec = DebatePrompts.build(
            AiElement.HELIUM,
            q,
            mapOf(AiElement.HYDROGEN to hText)
        )
        assertTrue(spec.systemInstruction.contains("야 하이드로젠, 그건 좀 아쉽지!"))
        assertTrue(spec.userPrompt.contains(hText))
    }

    @Test
    fun `3단계 Neon 둘 다 스톱 팩트체크 및 두 발언 인용 검증`() {
        val hText = "갤럭시북 기본형이 무난해."
        val heText = "가성비는 라이젠 노트북이 낫지."
        val spec = DebatePrompts.build(
            AiElement.NEON,
            q,
            mapOf(AiElement.HYDROGEN to hText, AiElement.HELIUM to heText)
        )
        assertTrue(spec.systemInstruction.contains("잠깐만 둘 다 스톱! 내가 팩트 체크해 보니까~"))
        assertTrue(spec.userPrompt.contains(hText))
        assertTrue(spec.userPrompt.contains(heText))
    }

    @Test
    fun `4단계 Carbon 팀장 자연스러운 총평 및 고추론 폴백 지시문 검증`() {
        val collected = mapOf(
            AiElement.HYDROGEN to "초안",
            AiElement.HELIUM to "보완",
            AiElement.NEON to "검증"
        )
        val normal = DebatePrompts.build(AiElement.CARBON, q, collected, highReasoningFallback = false)
        val high = DebatePrompts.build(AiElement.CARBON, q, collected, highReasoningFallback = true)

        assertTrue(normal.systemInstruction.contains("카본 팀장"))
        assertTrue(normal.systemInstruction.contains("보고서 말투는 절대 금지"))
        assertTrue(normal.userPrompt.contains("초안") && normal.userPrompt.contains("보완") && normal.userPrompt.contains("검증"))
        assertFalse(normal.systemInstruction.contains("[고추론 검증]"))
        assertTrue(high.systemInstruction.contains("[고추론 검증]"))
    }
}
