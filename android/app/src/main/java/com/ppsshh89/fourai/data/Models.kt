package com.ppsshh89.fourai.data

import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 4원소 AI 모델 정의 및 지정된 구글 검색 AI 모드 웹 주소 조립기
 * 외부 유료 API나 API 키를 일절 사용하지 않고, 아래 4개 웹 검색 주소 규격만 사용한다.
 */
enum class AiElement(
    val key: String,
    val displayName: String,
    val shortSymbol: String,
    val roleTitle: String,
    val paramBadge: String,
    val accentHex: Long,
    val rolePrompt: String
) {
    HYDROGEN(
        key = "hydrogen",
        displayName = "Hydrogen · 핵심 조사",
        shortSymbol = "H",
        roleTitle = "빠른 핵심·후보 조사",
        paramBadge = "기본 AI 모드",
        accentHex = 0xFF4DABF7,
        rolePrompt = "너는 4원소 AI 단톡방의 첫 번째 전문가 'Hydrogen(빠른 핵심·후보 조사)'이야. " +
            "아래 질문에 대해 가장 유명하고 검증된 핵심 후보 2~3가지와 주요 특징을 " +
            "광고성 문구 없이 5줄 이내의 깔끔한 한국어 핵심 요약으로 브리핑해줘."
    ),
    HELIUM(
        key = "helium",
        displayName = "Helium · 실속 분석",
        shortSymbol = "He",
        roleTitle = "가성비·실속 분석",
        paramBadge = "arv=6",
        accentHex = 0xFFFFD43B,
        rolePrompt = "너는 4원소 AI 단톡방의 두 번째 전문가 'Helium(가성비·실속 분석)'이야. " +
            "아래 질문에 대해 가격 대비 만족도, 실제 이용자·현지인 평판, 주차·접근성·유지비 등 " +
            "현실적인 실속 포인트를 5줄 이내의 한국어로 날카롭게 정리해줘."
    ),
    NEON(
        key = "neon",
        displayName = "Neon · 팩트검증",
        shortSymbol = "Ne",
        roleTitle = "단점·광고 필터링·팩트체크",
        paramBadge = "arv=5",
        accentHex = 0xFF69DB7C,
        rolePrompt = "너는 4원소 AI 단톡방의 세 번째 전문가 'Neon(단점·광고 필터링·팩트체크)'이야. " +
            "아래 질문에 대해 협찬·과장 광고를 걸러내고 흔히 놓치는 단점, 호불호 요소, " +
            "웨이팅·주의사항 및 대안까지 냉정하게 5줄 이내의 한국어로 검증해줘."
    ),
    CARBON(
        key = "carbon",
        displayName = "Carbon · 의장 판결",
        shortSymbol = "C",
        roleTitle = "최종 의장 판결",
        paramBadge = "arv=4",
        accentHex = 0xFFFF6B6B,
        rolePrompt = "너는 4원소 AI 단톡방의 최종 결정권자 'Carbon 의장'이야. " +
            "아래 [원래 질문]과 세 전문가(Hydrogen·Helium·Neon)의 의견을 교차 검증해 " +
            "과장·중복을 걸러내고 최종 1순위 결론, 추천 이유, 상황별 선택지를 명쾌한 한국어로 판결해줘."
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
 */
object SearchUrlBuilder {
    private val SEARCH_BASE_URL: String = "https://" + "www.google.com" + "/search"
    const val LOGIN_CHECK_URL: String = "https://accounts.google.com/"
    private const val MAX_SUMMARY_CHARS_PER_MODEL = 550

    /**
     * UTF-8 URL 인코딩 (웹의 encodeURIComponent와 동일하게 공백을 %20으로 처리)
     */
    private fun encodeQuery(text: String): String {
        return URLEncoder.encode(text, "UTF-8").replace("+", "%20")
    }

    /**
     * URL 길이 초과(HTTP 414) 방지를 위해 모델 답변 요약을 적정 길이로 압축한다.
     */
    fun summarizeForPrompt(raw: String, maxChars: Int = MAX_SUMMARY_CHARS_PER_MODEL): String {
        val cleaned = raw
            .replace("\r", "")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return if (cleaned.length <= maxChars) {
            cleaned
        } else {
            cleaned.take(maxChars).trimEnd() + "…"
        }
    }

    /**
     * 모델 역할 프롬프트가 주입된 전체 질문 텍스트 생성
     */
    fun buildPrompt(
        element: AiElement,
        originalQuestion: String,
        collectedAnswers: Map<AiElement, String> = emptyMap()
    ): String {
        if (element != AiElement.CARBON) {
            return "${element.rolePrompt}\n\n[질문]\n$originalQuestion"
        }

        val sb = StringBuilder()
        sb.append(element.rolePrompt)
        sb.append("\n\n[원래 질문]\n")
        sb.append(originalQuestion)

        AiElement.PANEL_MEMBERS.forEach { member ->
            val ans = collectedAnswers[member]?.trim().orEmpty()
            if (ans.isNotEmpty()) {
                sb.append("\n\n[${member.displayName} 의견]\n")
                sb.append(summarizeForPrompt(ans))
            }
        }
        return sb.toString()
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
 * 기본 예시 질문 목록
 */
val SAMPLE_QUESTIONS = listOf(
    "오창 양청리에서 제일 유명한 삼겹살집이 뭐야?",
    "100만원대 직장인·문서작업 가성비 노트북 추천해줘",
    "제주도 2박 3일 여행 시 렌트카 vs 대중교통 장단점 비교"
)
