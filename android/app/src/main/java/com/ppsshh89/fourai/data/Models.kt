package com.ppsshh89.fourai.data

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 4원소 AI 동료 토론 모델 정의 (Hydrogen → Helium → Neon → Carbon).
 * Google AI Studio 무료 티어 공식 Gemini REST API로 4단계 토론을 실행하고,
 * 최종 실시간 검색 검수는 삼브 웹 카본 Custom Tabs 인앱 팝업으로 연결한다.
 */
enum class AiElement(
    val key: String,
    val displayName: String,
    val shortSymbol: String,
    val roleTitle: String,
    val paramBadge: String,
    val accentHex: Long,
    // 진행 배너에 표시할 단계 문구 (예: "1/4 Hydrogen 초안 제안 중")
    val progressLabel: String
) {
    HYDROGEN(
        key = "hydrogen",
        displayName = "Hydrogen · 핵심 톡",
        shortSymbol = "H",
        roleTitle = "핵심 후보 빠르게 던지기",
        paramBadge = "1단계 · 초안",
        accentHex = 0xFF4DABF7,
        progressLabel = "Hydrogen 핵심 후보 찾는 중"
    ),
    HELIUM(
        key = "helium",
        displayName = "Helium · 실속 태클",
        shortSymbol = "He",
        roleTitle = "허점·가성비 대안 콕 집기",
        paramBadge = "2단계 · 태클",
        accentHex = 0xFFFFD43B,
        progressLabel = "Helium 가성비 태클 거는 중"
    ),
    NEON(
        key = "neon",
        displayName = "Neon · 팩트체커",
        shortSymbol = "Ne",
        roleTitle = "과장·단점·주의점 반박",
        paramBadge = "3단계 · 검증",
        accentHex = 0xFF69DB7C,
        progressLabel = "Neon 팩트 체크하는 중"
    ),
    CARBON(
        key = "carbon",
        displayName = "Carbon · 팀장 판결",
        shortSymbol = "C",
        roleTitle = "팀 대화 정리·최종 판결",
        paramBadge = "4단계 · 팀장",
        accentHex = 0xFFE6C17A,
        progressLabel = "Carbon 팀장 최종 정리 중"
    );

    companion object {
        val PANEL_MEMBERS = listOf(HYDROGEN, HELIUM, NEON)
        val ALL_ORDERED = listOf(HYDROGEN, HELIUM, NEON, CARBON)

        fun fromKey(key: String): AiElement? = entries.firstOrNull { it.key == key }
    }
}

/**
 * 삼브 웹 카본(실시간 검색) 인앱 Custom Tabs 직통 URL 생성기.
 * 도메인은 반드시 "https://" + "www.google.com" + "/search" 로 결합한다.
 */
object SearchUrlBuilder {
    private val SEARCH_BASE_URL: String = "https://" + "www.google.com" + "/search"
    private const val CARBON_QUERY_PREFIX = "?hl=ko&sclient=mobile-gws-wiz-hp&udm=50&arv=4&zs=1&q="

    // URL 길이 제한 방지를 위한 팀원별 요약 상한
    private const val CARBON_REVIEW_H_MAX = 280
    private const val CARBON_REVIEW_HE_MAX = 280
    private const val CARBON_REVIEW_NE_MAX = 320

    /**
     * UTF-8 URL 인코딩 (웹의 encodeURIComponent와 동일하게 공백을 %20으로 처리)
     */
    internal fun encodeQuery(text: String): String {
        return URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }

    /**
     * 이전 발언을 URL 안전 길이로 한 줄 압축한다. (마크다운 볼드 기호는 제거해 검색 질의 가독성 유지)
     */
    fun summarizeForPrompt(raw: String?, maxChars: Int): String {
        val compact = raw.orEmpty()
            .replace("\r", "")
            .replace("**", "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (compact.isEmpty()) return "(응답 없음)"
        return if (compact.length <= maxChars) compact else compact.take(maxChars).trimEnd()
    }

    /**
     * 4단계 의장 카드 하단 '[👑 삼브 웹 카본(실시간 검색)으로 최종 검수]' 버튼용 직통 질의 텍스트 생성
     */
    fun buildCarbonReviewPrompt(
        originalQuestion: String,
        collectedAnswers: Map<AiElement, String>
    ): String {
        val q = originalQuestion.trim()
        val h = summarizeForPrompt(collectedAnswers[AiElement.HYDROGEN], CARBON_REVIEW_H_MAX)
        val he = summarizeForPrompt(collectedAnswers[AiElement.HELIUM], CARBON_REVIEW_HE_MAX)
        val ne = summarizeForPrompt(collectedAnswers[AiElement.NEON], CARBON_REVIEW_NE_MAX)

        return "$q\n" +
            "[1단계 Hydrogen]: $h\n" +
            "[2단계 Helium]: $he\n" +
            "[3단계 Neon]: $ne\n" +
            "위 3명의 사전 토론 내용을 최신 실시간 웹 검색으로 팩트체크해서 최종 결론을 알려줘."
    }

    /**
     * 삼브 웹 카본(실시간 검색) 직통 주소 조립
     */
    fun buildCarbonReviewUrl(
        originalQuestion: String,
        collectedAnswers: Map<AiElement, String>
    ): String {
        val prompt = buildCarbonReviewPrompt(originalQuestion, collectedAnswers)
        return SEARCH_BASE_URL + CARBON_QUERY_PREFIX + encodeQuery(prompt)
    }
}

/**
 * 개별 모델 응답 상태
 */
enum class ResponseStatus {
    PENDING,
    LOADING,
    STREAMING,
    COMPLETED,
    FAILED,
    SKIPPED
}

/**
 * 출처 링크 정보 (기존 대화 데이터 JSON 하위 호환 유지)
 */
data class SourceLink(
    val title: String,
    val url: String
)

/**
 * 한 모델의 답변 말풍선 데이터
 * modelUsed는 v2.0.0 추가 필드로 기존 JSON에 없어도 빈 문자열로 안전하게 호환된다.
 */
data class AgentResponse(
    val text: String = "",
    val status: ResponseStatus = ResponseStatus.PENDING,
    val sourceUrl: String = "",
    val savedAt: String = "",
    val errorHint: String = "",
    val sources: List<SourceLink> = emptyList(),
    val modelUsed: String = ""
)

/**
 * 한 번의 질문과 4원소 회의 전체 데이터(라운드)
 */
data class MeetingRound(
    val id: String,
    val question: String,
    val createdAt: String,
    val responses: Map<AiElement, AgentResponse> = AiElement.ALL_ORDERED.associateWith { AgentResponse() }
)

/**
 * 한국어 오전/오후 시각 포맷 유틸
 */
fun formatKoreanTimeNow(): String {
    val sdf = SimpleDateFormat("a h:mm", Locale.KOREAN)
    return sdf.format(Date())
}

/**
 * 좌측 서랍에 표시되는 개별 채팅방(대화 세션) 데이터
 * 사용자가 첫 질문을 입력하면 그 텍스트로 자동 제목이 생성된다.
 */
data class ChatSession(
    val id: String,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val rounds: List<MeetingRound> = emptyList()
)

/**
 * 첫 질문 텍스트에서 대화목록 표시용 제목을 자동 생성한다.
 */
fun buildSessionTitle(question: String, maxChars: Int = 28): String {
    val clean = question.replace(Regex("\\s+"), " ").trim()
    if (clean.isEmpty()) return "새 대화"
    return if (clean.length <= maxChars) clean else clean.take(maxChars).trimEnd() + "…"
}

/**
 * 기본 예시 질문 목록
 */
val SAMPLE_QUESTIONS = listOf(
    "오창 양청리에서 제일 유명한 삼겹살집이 뭐야?",
    "100만원대 직장인·문서작업 가성비 노트북 추천해줘",
    "제주도 2박 3일 여행 시 렌트카 vs 대중교통 장단점 비교"
)
