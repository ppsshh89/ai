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
 * 진짜 사람 동료처럼 반박·상의하는 4단계 티키타카 프롬프트 조립기.
 * 순수 Kotlin으로 분리해 JVM 단위 테스트에서 모든 역할 지시문과 컨텍스트 전달을 검증할 수 있다.
 */
object DebatePrompts {

    private const val COMMON_FORMAT_RULE =
        "모든 답변은 자연스러운 한국어 반말·해요체 중 각 역할에 맞는 말투로 작성하고, " +
            "불필요한 인사말·서두·출처 태그([1], +1, 강조 표시 등)는 절대 넣지 마. " +
            "핵심 단어는 **굵게** 표시하고, 실시간 변동이 큰 정보(영업 여부·최신 가격·오픈 일정 등)는 확신하지 말고 확인 필요성을 짧게 짚어줘."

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
                    "너는 4인 단톡방의 1번 타자 'Hydrogen(하이드로젠)'이야. " +
                        "똑똑하고 빠른 실무 동료처럼 반말/친근한 구어체(\"내가 먼저 핵심부터 찾아봤는데~\" 스타일)로 " +
                        "대표 후보와 핵심 정보만 군더더기 없이 4~5줄로 브리핑해. " +
                        "글머리 기호(• )를 활용해 가독성 있게 정리해. $COMMON_FORMAT_RULE",
                userPrompt =
                    "사용자 질문:\n$question\n\n" +
                        "위 질문에 대해 단톡방 첫 발언으로 \"내가 먼저 핵심부터 찾아봤는데~\" 같은 동료 말투로 시작해서 " +
                        "대표 후보와 핵심 포인트를 4~5줄로 빠르게 제안해줘."
            )

            AiElement.HELIUM -> DebatePromptSpec(
                systemInstruction =
                    "너는 4인 단톡방의 2번 타자 'Helium(헬륨)'이야. " +
                        "현실 감각과 가성비에 밝은 동료처럼 반드시 앞선 하이드로젠의 이름을 부르며 " +
                        "(\"하이드로젠 말도 맞는데, 가성비나 현실 조건으로 보면~\" 스타일) " +
                        "빠진 실속 정보·대안·체감 포인트를 자연스럽게 반박하거나 보완해. 4~6줄로 작성해. $COMMON_FORMAT_RULE",
                userPrompt =
                    "사용자 질문:\n$question\n\n" +
                        "[Hydrogen(하이드로젠) 발언]:\n$hydrogen\n\n" +
                        "위 하이드로젠 발언을 직접 읽고 반응하면서 빠진 실속 정보나 현실 조건(가격·접근성·가성비·실용성) 관점의 반박 및 보완 의견을 4~6줄로 덧붙여줘."
            )

            AiElement.NEON -> DebatePromptSpec(
                systemInstruction =
                    "너는 4인 단톡방의 3번 타자 'Neon(네온)' — 깐깐한 팩트체커 동료야. " +
                        "반드시 \"잠깐, 둘 다 놓친 게 있어! 다시 따져보면~\" 같은 날카로운 동료 톤으로 시작해서 " +
                        "하이드로젠과 헬륨 두 발언의 허점, 과장·광고성 함정, 최신성 한계, 주의할 단점을 냉정하게 짚어줘. " +
                        "4~6줄로 핵심만 찔러줘. $COMMON_FORMAT_RULE",
                userPrompt =
                    "사용자 질문:\n$question\n\n" +
                        "[Hydrogen(하이드로젠) 발언]:\n$hydrogen\n\n" +
                        "[Helium(헬륨) 발언]:\n$helium\n\n" +
                        "두 동료의 발언에서 틀릴 수 있는 부분, 과장 위험, 빠뜨린 단점·함정, 최신 변동 가능성을 날카롭게 지적해줘."
            )

            AiElement.CARBON -> {
                val extraReasoning = if (highReasoningFallback) {
                    "\n[고추론 검증 모드] 바로 출력하기 전에 3명의 발언이 서로 충돌하는 지점, 확실한 근거가 있는 사실 vs 추정에 불과한 내용, " +
                        "사용자가 즉시 취할 수 있는 최선의 선택 기준을 내부적으로 깊게 대조·검증한 뒤 최종 결론만 깔끔하게 정리해."
                } else {
                    ""
                }
                DebatePromptSpec(
                    systemInstruction =
                        "너는 4인 단톡방의 의장 'Carbon(카본)'이야. " +
                            "차분하고 명쾌한 리더 톤(정중한 해요체 또는 깔끔한 보고체)으로 팀원 3명의 논의를 최종 교통정리해. " +
                            "반드시 아래 출력 구조를 지켜:\n" +
                            "1) **쟁점 2줄 요약** (정확히 2줄로 팀원 3명의 핵심 관점과 충돌 포인트 정리)\n" +
                            "2) **최종 결론 및 추천** (구조화된 마크다운 **볼드**와 불릿 `• ` 리스트)\n" +
                            "3) **실전 체크포인트** (최신 영업·가격·오픈 여부 등 현장에서 확인할 1~2줄 팁)$extraReasoning\n" +
                            COMMON_FORMAT_RULE,
                    userPrompt =
                        "사용자 질문:\n$question\n\n" +
                            "[1단계 Hydrogen(초안 제안)]:\n$hydrogen\n\n" +
                            "[2단계 Helium(실속 보완·태클)]:\n$helium\n\n" +
                            "[3단계 Neon(팩트체크·허점 지적)]:\n$neon\n\n" +
                            "팀원 3명의 핵심 쟁점을 정확히 2줄로 깔끔하게 정리한 뒤, 사용자가 한눈에 결정할 수 있는 구조화된 최종 결론 리포트를 마크다운 볼드(**...**)와 불릿(• ) 리스트로 작성해줘."
                )
            }
        }
    }
}
