package com.ppsshh89.fourai.data

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 4원소 AI 모델 정의 (4단계 순차 릴레이: Hydrogen → Helium → Neon → Carbon)
 * 외부 유료 API나 API 키를 일절 사용하지 않고, 지정된 구글 검색 AI 모드 웹 주소 4개만 사용한다.
 */
enum class AiElement(
    val key: String,
    val displayName: String,
    val shortSymbol: String,
    val roleTitle: String,
    val paramBadge: String,
    val accentHex: Long,
    // 진행 배너에 표시할 단계 문구 (예: "1/4 Hydrogen 조사 중")
    val progressLabel: String
) {
    HYDROGEN(
        key = "hydrogen",
        displayName = "Hydrogen · 핵심 조사",
        shortSymbol = "H",
        roleTitle = "초안 및 후보 탐색",
        paramBadge = "기본 AI 모드",
        accentHex = 0xFF4DABF7,
        progressLabel = "Hydrogen 조사 중"
    ),
    HELIUM(
        key = "helium",
        displayName = "Helium · 실속 보완",
        shortSymbol = "He",
        roleTitle = "Hydrogen 검토 및 보완",
        paramBadge = "arv=6",
        accentHex = 0xFFFFD43B,
        progressLabel = "Helium 보완 중"
    ),
    NEON(
        key = "neon",
        displayName = "Neon · 팩트검증",
        shortSymbol = "Ne",
        roleTitle = "앞선 두 모델 팩트체크·약점 비판",
        paramBadge = "arv=5",
        accentHex = 0xFF69DB7C,
        progressLabel = "Neon 팩트체크 중"
    ),
    CARBON(
        key = "carbon",
        displayName = "Carbon · 의장 판결",
        shortSymbol = "C",
        roleTitle = "전체 토론 종합 및 최종 결론",
        paramBadge = "arv=4",
        accentHex = 0xFFFF6B6B,
        progressLabel = "Carbon 최종 판결 중"
    );

    companion object {
        // 순차 호출 대상 (봇 탐지 방지를 위해 1개씩 차례로 로드)
        val PANEL_MEMBERS = listOf(HYDROGEN, HELIUM, NEON)
        val ALL_ORDERED = listOf(HYDROGEN, HELIUM, NEON, CARBON)

        fun fromKey(key: String): AiElement? = entries.firstOrNull { it.key == key }
    }
}

/**
 * 지정된 구글 검색 AI 모드 주소 규격 생성기
 * 도메인은 반드시 "https://" + "www.google.com" + "/search" 로 결합한다.
 *
 * [릴레이 규칙] 앞 모델의 '정제된' 답변 일부를 다음 모델의 질문(q)에 포함시켜 순차 로드한다.
 * 질문 맨 앞에는 항상 {원래 질문}을 두어 구글 AI 모드 '대화목록' 제목이 깔끔하게 보이게 한다.
 */
object SearchUrlBuilder {
    private val SEARCH_BASE_URL: String = "https://" + "www.google.com" + "/search"
    private val GOOGLE_HOME_URL: String = "https://" + "www.google.com" + "/"

    /** 로그인 후 www.google.com 세션을 확인하기 위해 불러오는 주소 */
    val SESSION_CHECK_URL: String = GOOGLE_HOME_URL

    /** 구글 로그인 주소 (로그인 완료 시 www.google.com 으로 이동) */
    val LOGIN_URL: String =
        "https://" + "accounts.google.com" + "/ServiceLogin?hl=ko&continue=" + encodeQuery(GOOGLE_HOME_URL)

    // 릴레이 전달 시 이전 모델 답변 최대 글자 수 (URL 길이 제한 방지)
    private const val HELIUM_SEES_HYDROGEN = 450
    private const val NEON_SEES_HYDROGEN = 350
    private const val NEON_SEES_HELIUM = 350
    private const val CARBON_SEES_HYDROGEN = 300
    private const val CARBON_SEES_HELIUM = 300
    private const val CARBON_SEES_NEON = 350

    /**
     * UTF-8 URL 인코딩 (웹의 encodeURIComponent와 동일하게 공백을 %20으로 처리)
     */
    private fun encodeQuery(text: String): String {
        return URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }

    /**
     * 이전 모델 답변의 핵심 앞부분만 최대 maxChars자까지 잘라 한 줄로 압축한다.
     */
    fun summarizeForPrompt(raw: String?, maxChars: Int): String {
        val compact = raw.orEmpty()
            .replace("\r", "")
            .replace(Regex("\\s+"), " ")
            .trim()
        if (compact.isEmpty()) return "(응답 없음)"
        return if (compact.length <= maxChars) compact else compact.take(maxChars).trimEnd()
    }

    /**
     * 단계별 릴레이 질문 텍스트 생성 (이 문자열이 그대로 q 파라미터가 된다)
     * collectedAnswers: 앞 단계에서 정제된 답변 (AiElement -> 순수 답변 본문)
     */
    fun buildPrompt(
        element: AiElement,
        originalQuestion: String,
        collectedAnswers: Map<AiElement, String> = emptyMap()
    ): String {
        val q = originalQuestion.trim()
        val h = collectedAnswers[AiElement.HYDROGEN]
        val he = collectedAnswers[AiElement.HELIUM]
        val ne = collectedAnswers[AiElement.NEON]

        return when (element) {
            AiElement.HYDROGEN ->
                "$q (핵심 정보와 대표 후보 위주로 5줄 이내로 빠르게 조사해줘)"

            AiElement.HELIUM ->
                "$q\n" +
                    "[앞선 Hydrogen 조사 결과]: ${summarizeForPrompt(h, HELIUM_SEES_HYDROGEN)}\n" +
                    "위 조사 결과를 검토해서 빠진 정보나 실속·가성비 관점의 보완 의견을 5줄 이내로 덧붙여줘."

            AiElement.NEON ->
                "$q\n" +
                    "[Hydrogen 의견]: ${summarizeForPrompt(h, NEON_SEES_HYDROGEN)}\n" +
                    "[Helium 보완]: ${summarizeForPrompt(he, NEON_SEES_HELIUM)}\n" +
                    "위 두 모델의 의견에서 틀린 팩트, 광고성 함정, 주의할 단점을 냉정하게 교차검증해줘."

            AiElement.CARBON ->
                "$q\n" +
                    "[1단계 Hydrogen]: ${summarizeForPrompt(h, CARBON_SEES_HYDROGEN)}\n" +
                    "[2단계 Helium]: ${summarizeForPrompt(he, CARBON_SEES_HELIUM)}\n" +
                    "[3단계 Neon 검증]: ${summarizeForPrompt(ne, CARBON_SEES_NEON)}\n" +
                    "너는 최종 의장이야. 앞선 3단계의 순차 논의를 모두 종합해 가장 정확하고 실용적인 최종 결론을 내려줘."
        }
    }

    /**
     * 각 모델의 정확한 쿼리 파라미터 규격으로 최종 웹 URL 조립
     */
    fun buildUrl(
        element: AiElement,
        originalQuestion: String,
        collectedAnswers: Map<AiElement, String> = emptyMap()
    ): String {
        val prompt = buildPrompt(element, originalQuestion, collectedAnswers)
        val q = encodeQuery(prompt)
        val queryString = when (element) {
            AiElement.HYDROGEN ->
                "?hl=ko&sclient=mobile-gws-wiz-hp&aep=126&udm=50&csuir=1&q=$q&oq=$q"
            AiElement.HELIUM ->
                "?hl=ko&sclient=mobile-gws-wiz-hp&aep=126&udm=50&arv=6&csuir=1&q=$q&oq=$q"
            AiElement.NEON ->
                "?hl=ko&sclient=mobile-gws-wiz-hp&aep=126&udm=50&arv=5&csuir=1&q=$q&oq=$q"
            AiElement.CARBON ->
                "?hl=ko&sclient=mobile-gws-wiz-hp&udm=50&arv=4&zs=1&q=$q&oq=$q"
        }
        return SEARCH_BASE_URL + queryString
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
 * 출처 링크 정보
 */
data class SourceLink(
    val title: String,
    val url: String
)

/**
 * 한 모델의 답변 말풍선 데이터
 */
data class AgentResponse(
    val text: String = "",
    val status: ResponseStatus = ResponseStatus.PENDING,
    val sourceUrl: String = "",
    val savedAt: String = "",
    val errorHint: String = "",
    val sources: List<SourceLink> = emptyList()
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
 * 캡차 또는 구글 로그인 수동 처리 요청 정보
 */
data class AuthPromptState(
    val kind: String, // "CAPTCHA" 또는 "LOGIN" 또는 "MANUAL_CHECK"
    val message: String,
    val element: AiElement? = null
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
