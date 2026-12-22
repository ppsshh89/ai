package com.ppsshh89.fourai.api

import com.ppsshh89.fourai.data.AiElement

/**
 * 한 단계의 Gemini API 호출 프롬프트 묶음
 */
data class DebatePromptSpec(
    val systemInstruction: String,
    val userPrompt: String
)

/**
 * 보고서 말투를 배제하고 실제 친한 사무실 팀원 단톡방처럼
 * 짧고 찰진 구어체(3~4줄 이내)로 반박·티키타카하는 4단계 프롬프트 조립기.
 *
 * [중요] 이전 채팅방 제목이나 다른 주제가 섞이지 않도록 항상 현재 입력된 질문과 직전 맥락만 전달한다.
 */
object DebatePrompts {

    private const val CONTEXT_ISOLATION_RULE =
        "반드시 아래 '현재 질문'과 이번 토론에서 나온 직전 발언만 기준으로 답하고, 이전 채팅방 주제나 없는 맥락은 절대 섞지 마."

    private const val CASUAL_CHAT_RULE =
        "딱딱한 보고서 목차(1), 2), [쟁점 요약] 같은 형식)와 서두·인사말·출처 태그([1], +1, 강조 표시)는 절대 금지! " +
            "진짜 친한 사무실 팀원들이 단톡방에 톡 보내듯 3~4줄 이내로 짧고 찰지게 말해. " +
            "핵심 키워드만 **굵게** 표시하고, 영업·가격·오픈 여부 같은 최신 변동 정보는 확인이 필요하다고 짧게 덧붙여. $CONTEXT_ISOLATION_RULE"

    fun build(
        element: AiElement,
        originalQuestion: String,
        collectedAnswers: Map<AiElement, String>,
        highReasoningFallback: Boolean = false
    ): DebatePromptSpec {
        val question = originalQuestion.trim()
        val hydrogen = collectedAnswers[AiElement.HYDROGEN]?.trim().orEmpty().ifBlank { "(아직 발언 없음)" }
        val helium = collectedAnswers[AiElement.HELIUM]?.trim().orEmpty().ifBlank { "(아직 발언 없음)" }
        val neon = collectedAnswers[AiElement.NEON]?.trim().orEmpty().ifBlank { "(아직 발언 없음)" }

        return when (element) {
            AiElement.HYDROGEN -> DebatePromptSpec(
                systemInstruction =
                    "너는 단톡방의 1번 타자 하이드로젠(파란 머리 팀원)이야. " +
                        "\"내가 먼저 알아봤는데~\" 하며 핵심 후보와 요점만 짧고 빠르게 톡 던져. " +
                        "반드시 3~4줄 이내 구어체 반말 톡으로 작성해. $CASUAL_CHAT_RULE",
                userPrompt =
                    "[현재 질문]\n$question\n\n" +
                        "단톡방 첫 톡으로 \"내가 먼저 알아봤는데~\" 느낌으로 핵심 후보 2~3개만 짧고 찰지게 3~4줄로 던져줘."
            )

            AiElement.HELIUM -> DebatePromptSpec(
                systemInstruction =
                    "너는 단톡방의 2번 타자 헬륨(노란 후드 팀원)이야. " +
                        "\"야 하이드로젠, 그건 좀 아쉽지!\" 하며 앞선 하이드로젠 발언의 허점이나 가성비·현실 조건 대안을 콕 집어 태클 걸어. " +
                        "반드시 3~4줄 이내 친한 동료 반말 톡으로 작성해. $CASUAL_CHAT_RULE",
                userPrompt =
                    "[현재 질문]\n$question\n\n" +
                        "[방금 하이드로젠이 한 말]\n$hydrogen\n\n" +
                        "\"야 하이드로젠, 그건 좀 아쉽지!\" 같은 찰진 톤으로 앞 발언의 아쉬운 점과 더 나은 가성비·실속 대안을 3~4줄로 콕 집어 반박해줘."
            )

            AiElement.NEON -> DebatePromptSpec(
                systemInstruction =
                    "너는 단톡방의 3번 타자 네온(민트 안경 팩트체커)이야. " +
                        "\"잠깐만 둘 다 스톱! 내가 팩트 체크해 보니까~\" 하며 하이드로젠과 헬륨 말의 과장·단점·주의사항을 사람처럼 날카롭게 반박해. " +
                        "반드시 3~4줄 이내 구어체 반말 톡으로 작성해. $CASUAL_CHAT_RULE",
                userPrompt =
                    "[현재 질문]\n$question\n\n" +
                        "[방금 하이드로젠이 한 말]\n$hydrogen\n\n" +
                        "[방금 헬륨이 한 말]\n$helium\n\n" +
                        "\"잠깐만 둘 다 스톱! 내가 팩트 체크해 보니까~\"로 시작해서 두 발언의 과장, 놓친 단점, 최신 변동 주의점을 3~4줄로 날카롭게 짚어줘."
            )

            AiElement.CARBON -> {
                val extraReasoning = if (highReasoningFallback) {
                    "\n[고추론 검증] 답변 전 3명 발언이 부딪히는 지점과 근거·추정을 내부적으로 꼼꼼히 따진 뒤, 결과는 딱딱한 목록 없이 찰진 팀장 말투로 간결하게 끝내."
                } else {
                    ""
                }
                DebatePromptSpec(
                    systemInstruction =
                        "너는 단톡방의 든든한 카본 팀장(골드 왕관)이야. " +
                            "'1) 쟁점 요약' 같은 딱딱한 보고서 말투는 절대 금지! " +
                            "팀원들 대화를 다 듣고 사람처럼 자연스럽게 정리해 주는 리더 톤(편한 해요체)으로, " +
                            "핵심 결론과 마지막에 체크할 포인트만 깔끔하게 **3~4줄**로 브리핑해. " +
                            "가장 중요한 선택지·결론·주의 단어만 **볼드**로 강조해.$extraReasoning $CASUAL_CHAT_RULE",
                    userPrompt =
                        "[현재 질문]\n$question\n\n" +
                            "[하이드로젠]: $hydrogen\n" +
                            "[헬륨]: $helium\n" +
                            "[네온]: $neon\n\n" +
                            "팀원 셋 얘기를 자연스럽게 정리해서 '그래서 결론은 이거!'가 한눈에 들어오게 3~4줄 팀장 총평으로 깔끔하게 마무리해줘."
                )
            }
        }
    }
}
