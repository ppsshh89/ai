package com.ppsshh89.fourai.web

/**
 * 구글 AI 모드 화면에서 추출한 텍스트를 '순수하고 읽기 좋은 AI 답변 본문'으로 정제하는 정제기.
 *
 * 정제 규칙
 * 1) "에 대한 AI 모드 대답" 문구가 있으면 그 문구가 있는 줄의 '바로 다음 줄'부터를 본문으로 사용
 *    (이때 답변 첫 문장에 질문 키워드가 포함되어 있어도 절대 주어/키워드를 자르지 않음)
 * 2) 하단 면책 문구·약관·뉴스 출처 카드("AI는 실수를 할 수 있으니", "AI 대답에는 오류가 있을 수 있습니다",
 *    "알려 주셔서 감사합니다", "법적 문제가 있는 경우 법적 삭제 요청") 중 하나라도 나오면
 *    가장 먼저 등장하는 위치부터 끝까지 100% 절단
 * 3) 사이드바 오염 문구 및 순수 UI 버튼 문구만 핀셋 제거 (인라인 매장명·고유명사 보존)
 * 4) 글머리 기호(• ) 항목 사이 빈 줄 여백 추가 및 마침표 뒤 한글/영문 붙음 띄어쓰기 보정
 */
object AnswerCleaner {

    private const val HEADER_MARK = "에 대한 AI 모드 대답"

    // 하단 면책 문구·약관·법적 삭제 요청·피드백 감사 문구 (이후 모든 텍스트를 끝까지 절단)
    private val FOOTER_CUT_REGEX = Regex(
        "(?:" +
            "AI는\\s*실수를\\s*할\\s*수\\s*있으니" +
            "|AI\\s*(?:대답|답변)에는\\s*오류가\\s*있을\\s*수\\s*있습니다" +
            "|알려\\s*주셔서\\s*감사합니다" +
            "|법적\\s*문제가\\s*있는\\s*경우\\s*법적\\s*삭제\\s*요청" +
            ")[\\s\\S]*$"
    )

    // 구글 AI 모드 좌측 대화목록(사이드바) 오염 문구 — 포함된 줄은 100% 제거
    private val SIDEBAR_MARKERS = listOf(
        "옵션 더보기",
        "대화목록 검색",
        "새 대화목록",
        "노트북 추가"
    )

    // 인라인에 끼어든 순수 UI 버튼 문구 핀셋 제거용
    private val INLINE_UI_NOISE_REGEX = Regex(
        "(?:옵션\\s*더보기|대답이\\s*마음에\\s*드시나요\\??|답변이\\s*도움이\\s*되었나요\\??|링크\\s*복사|피드백\\s*보내기)"
    )

    // 단독 줄일 때만 제거할 순수 UI 버튼 문구
    private val STANDALONE_UI_LINES = setOf(
        "복사", "공유", "좋아요", "싫어요", "피드백", "피드백 보내기", "의견 보내기",
        "링크 복사", "옵션 더보기", "대답이 마음에 드시나요", "대답이 마음에 드시나요?",
        "답변이 도움이 되었나요", "답변이 도움이 되었나요?", "더보기", "접기",
        "모두 표시", "자세히 알아보기"
    )

    // 본문 끝자락의 '관련 추천 질문' 영역 헤더 줄 (단독 줄일 때만 이후를 제거)
    private val RELATED_HEADER_REGEX = Regex(
        "^(관련\\s*(추천\\s*)?질문|추천\\s*질문|후속\\s*질문|사람들이\\s*함께\\s*(검색|질문)한\\s*(질문|내용)|함께\\s*검색한\\s*내용|더\\s*알아보기)[:\\s]*$"
    )

    // "검색 중", "검색 중…", "검색 중..." 만 있는 줄
    private val SEARCHING_LINE_REGEX = Regex("(?m)^[ \\t]*검색\\s*중[.…·\\s]*$")

    // 실제 답변 문장으로 판단되는 종결/서술 표현 (이 표현이 있으면 첫 줄 에코로 오인하지 않음)
    private val ANSWER_SENTENCE_HINT_REGEX = Regex(
        "(?:니다|습니다|입니다|있습니다|없습니다|됩니다|어요|아요|해요|세요|예정|오픈|기준|운영|위치|판매|확인)[.!?]?$"
    )

    // 마침표 뒤 공백 없이 한글/영문/볼드 강조가 바로 붙은 경우 띄어쓰기 보정 (google.com, v1.2.0, 3.14 보호)
    private val MISSING_SPACE_AFTER_DOT_KOREAN_REGEX =
        Regex("(?<=[가-힣0-9\\)\\*])\\.(?=\\*{0,2}[가-힣])")
    private val MISSING_SPACE_AFTER_DOT_ENG_REGEX =
        Regex("(?<=[가-힣\\)])\\.(?=\\*{0,2}[A-Za-z])")
    // 볼드 닫힘 뒤 공백 없이 문장이 바로 이어지는 경우: "입니다.**다음" → "입니다.** 다음"
    private val MISSING_SPACE_AFTER_BOLD_DOT_REGEX =
        Regex("(?<=\\.\\*\\*)(?=[가-힣A-Za-z])")

    private val WHITESPACE_REGEX = Regex("\\s+")

    // 본문 최대 길이 (말풍선 및 DB 보호)
    private const val MAX_BODY_CHARS = 2600

    /** 원문에 하단 면책/완료 푸터 문구가 있는지 (스트리밍 종료 판단 보조) */
    fun hasCompletionFooter(raw: String): Boolean = FOOTER_CUT_REGEX.containsMatchIn(raw)

    /** 원문에 '검색 중' 진행 줄이 남아있는지 (아직 생성 중 판단 보조) */
    fun isStillSearching(raw: String): Boolean = SEARCHING_LINE_REGEX.containsMatchIn(raw)

    /**
     * @param raw 추출한 원문 (마크다운 볼드 **...** 및 구조적 줄바꿈 포함 가능)
     * @param prompt 내가 구글에 보낸 q 질문 프롬프트 전체 원문
     * @param originalQuestion 사용자가 입력한 원래 질문
     */
    fun clean(raw: String, prompt: String, originalQuestion: String): String {
        var text = raw.replace("\r", "").replace('\u00a0', ' ')

        // 1) "에 대한 AI 모드 대답" 구분 문구가 있으면 그 이전 상단 헤더 영역만 절단하고,
        //    그 뒤에 이어지는 답변 본문(첫 문장 주어 포함)은 온전히 보존한다.
        val headerIdx = text.indexOf(HEADER_MARK)
        val hasHeaderMark = headerIdx >= 0
        if (hasHeaderMark) {
            val lineEnd = text.indexOf('\n', headerIdx)
            text = if (lineEnd >= 0) text.substring(lineEnd + 1) else ""
        }

        // 2) 하단 면책 문구·약관·뉴스 출처 카드 등 가장 먼저 나오는 지점부터 끝까지 100% 절단
        text = FOOTER_CUT_REGEX.replace(text, "")

        // 3) 구분 문구(HEADER_MARK)가 없었던 경우에만 상단 질문 프롬프트 에코를 보수적으로 제거
        //    (질문 키워드 예: "청주 스타필드 빌리지"가 답변 첫 문장 주어로 나올 때 절대 자르지 않음)
        if (!hasHeaderMark) {
            text = removeExactPromptEchoAtTop(text, prompt)
            text = removeLeadingEchoLines(text, prompt, originalQuestion)
        } else {
            // 헤더가 있었더라도 전체 지시문 프롬프트(원래 질문 + 역할 지시문)가 그대로 박힌 경우에만 제거
            text = removeExactPromptEchoAtTop(text, prompt)
        }

        // 4) 검색 중 진행 줄 제거
        text = SEARCHING_LINE_REGEX.replace(text, "")

        // 5) 사이드바 문구·순수 UI 버튼 문구 핀셋 제거 + 관련 추천 질문 섹션 직전 절단
        val rawKept = mutableListOf<String>()
        var accumulatedChars = 0
        for (line in text.lines()) {
            var current = line.trimEnd()
            val trimmed = current.trim()

            if (trimmed.isEmpty()) {
                if (rawKept.isNotEmpty() && rawKept.last().isNotEmpty()) {
                    rawKept.add("")
                }
                continue
            }

            val plainLine = trimmed.replace("**", "").trim()
            if (STANDALONE_UI_LINES.contains(plainLine)) continue
            if (accumulatedChars >= 40 && RELATED_HEADER_REGEX.matches(plainLine)) {
                break
            }

            // 사이드바 전용 문구가 단독/행 단위로 들어간 경우 줄 제거, 본문 인라인이면 핀셋 제거
            if (SIDEBAR_MARKERS.any { trimmed.contains(it) }) {
                if (plainLine.length <= 45) {
                    continue
                }
                current = INLINE_UI_NOISE_REGEX.replace(current, "").trim()
            } else {
                current = INLINE_UI_NOISE_REGEX.replace(current, "").trimEnd()
            }

            val afterTrim = current.trim()
            val afterPlain = afterTrim.replace("**", "").trim()
            if (afterPlain.isEmpty() || STANDALONE_UI_LINES.contains(afterPlain)) continue

            // 마침표 뒤 공백 누락 보정 및 빈 볼드 마커 정리
            val spaced = normalizeReadabilitySpacing(afterTrim)
            rawKept.add(spaced)
            accumulatedChars += spaced.replace("**", "").length
        }

        // 6) 글머리 기호(• ) 항목 사이 빈 줄 여백 보장 및 연속 빈 줄 압축
        val formatted = mutableListOf<String>()
        for (line in rawKept) {
            if (line.isEmpty()) {
                if (formatted.isNotEmpty() && formatted.last().isNotEmpty()) {
                    formatted.add("")
                }
                continue
            }
            val isBullet = line.startsWith("• ") || line.startsWith("- ")
            val normalizedLine = if (line.startsWith("- ")) "• " + line.removePrefix("- ") else line
            if (isBullet && formatted.isNotEmpty() && formatted.last().isNotEmpty()) {
                formatted.add("")
            }
            formatted.add(normalizedLine)
        }

        var result = formatted.joinToString("\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (result.length > MAX_BODY_CHARS) {
            result = result.take(MAX_BODY_CHARS).trimEnd()
            // 상한 절단 시 닫히지 않은 마지막 ** 마커 정리
            if (countOccurrences(result, "**") % 2 != 0) {
                val lastBold = result.lastIndexOf("**")
                if (lastBold >= 0) {
                    result = result.removeRange(lastBold, lastBold + 2).trimEnd()
                }
            }
            result += "\n…(이하 생략)"
        }
        return result
    }

    /**
     * 문장 가독성 보정:
     * - 마침표 뒤 공백 없이 한글/영문이 붙은 경우 띄어쓰기 삽입 (도메인/소수/버전 보호)
     * - 빈 볼드 마커(****) 및 중복 공백 정리
     */
    internal fun normalizeReadabilitySpacing(line: String): String {
        var out = line
            .replace(Regex("\\*{4,}"), "**")
            .replace(Regex("\\*\\*\\s*\\*\\*"), "")
        out = MISSING_SPACE_AFTER_DOT_KOREAN_REGEX.replace(out, ". ")
        out = MISSING_SPACE_AFTER_DOT_ENG_REGEX.replace(out, ". ")
        out = MISSING_SPACE_AFTER_BOLD_DOT_REGEX.replace(out, " ")
        out = out.replace(Regex("[ \\t]{2,}"), " ")
        return out.trim()
    }

    /**
     * 전송한 전체 프롬프트(지시문 포함 25자 이상)가 답변 본문 맨 앞에 그대로 에코된 경우에만 제거한다.
     * 사용자 질문 키워드가 답변 본문 안에 자연스럽게 쓰인 경우는 절대 건드리지 않는다.
     */
    private fun removeExactPromptEchoAtTop(text: String, prompt: String): String {
        val trimmedPrompt = prompt.trim()
        if (trimmedPrompt.length < 25) return text
        val tokens = trimmedPrompt.split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (tokens.size < 4) return text

        return runCatching {
            val leadPattern = "^\\s*" + tokens.joinToString("\\s*") { Regex.escape(it) } + "[\\s:：·…]*"
            Regex(leadPattern).replace(text, "")
        }.getOrDefault(text)
    }

    /**
     * 상단 헤더 구분 문구("에 대한 AI 모드 대답")가 없을 때에만
     * 질문 원문과 거의 일치하는 순수 에코 줄(말줄임 포함)을 제한적으로 제거한다.
     * 실제 답변 첫 문장(서술어 포함)의 주어는 절대 잘라내지 않는다.
     */
    private fun removeLeadingEchoLines(text: String, prompt: String, originalQuestion: String): String {
        val normPrompt = prompt.replace(WHITESPACE_REGEX, "")
        val normQuestion = originalQuestion.replace(WHITESPACE_REGEX, "")
        val lines = text.split("\n").toMutableList()

        while (lines.isNotEmpty()) {
            val line = lines.first().trim()
            if (line.isEmpty()) {
                lines.removeAt(0)
                continue
            }
            val plain = line.replace("**", "").trim()
            val norm = plain.replace(WHITESPACE_REGEX, "")
            val normWithoutEllipsis = norm.trimEnd('…', '.')

            // 답변 문장 서술어가 있는 줄은 질문 단어로 시작하더라도 절대 에코로 지우지 않음
            if (ANSWER_SENTENCE_HINT_REGEX.containsMatchIn(plain)) break

            val isExactQuestionLine = normQuestion.length >= 4 && normWithoutEllipsis == normQuestion
            val isExactPromptChunk =
                normWithoutEllipsis.length >= 10 &&
                    normPrompt.contains(normWithoutEllipsis) &&
                    !plain.contains("•")

            if (isExactQuestionLine || isExactPromptChunk) {
                lines.removeAt(0)
            } else {
                break
            }
        }
        return lines.joinToString("\n")
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        var count = 0
        var idx = 0
        while (true) {
            val found = haystack.indexOf(needle, idx)
            if (found < 0) break
            count++
            idx = found + needle.length
        }
        return count
    }
}
