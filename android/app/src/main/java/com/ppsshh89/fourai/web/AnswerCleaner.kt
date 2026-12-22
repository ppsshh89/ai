package com.ppsshh89.fourai.web

/**
 * 구글 AI 모드 화면에서 가져온 원문 텍스트에서 '순수 AI 답변 본문'만 남기는 정제기.
 *
 * 정제 규칙
 * 1) "에 대한 AI 모드 대답" 문구가 있으면 그 문구가 있는 줄의 '바로 다음 줄'부터를 본문으로 사용
 * 2) 하단 "AI 대답에는 오류가 있을 수 있습니다" 이후 푸터 전체 제거
 * 3) 내가 보낸 질문 프롬프트 원문(전체 블록 / 상단 줄 단위 에코) 제거
 * 4) "검색 중" 진행 문구 제거
 */
object AnswerCleaner {

    private const val HEADER_MARK = "에 대한 AI 모드 대답"

    // 하단 푸터: 이 문구부터 끝까지 전부 제거
    private val FOOTER_REGEX =
        Regex("AI\\s*(대답|답변)에는\\s*오류가\\s*있을\\s*수\\s*있습니다[\\s\\S]*$")

    // 구글 AI 모드 좌측 대화목록(사이드바) 오염 문구 — 포함된 줄은 100% 제거
    private val SIDEBAR_MARKERS = listOf(
        "옵션 더보기",
        "대화목록 검색",
        "새 대화목록",
        "노트북 추가"
    )

    // 본문 끝자락의 '관련 추천 질문' 영역 헤더 줄 (단독 줄일 때만 이후를 제거)
    private val RELATED_HEADER_REGEX = Regex(
        "^(관련\\s*(추천\\s*)?질문|추천\\s*질문|후속\\s*질문|사람들이\\s*함께\\s*(검색|질문)한\\s*(질문|내용)|함께\\s*검색한\\s*내용|더\\s*알아보기)[:\\s]*$"
    )

    // "검색 중", "검색 중…", "검색 중..." 만 있는 줄
    private val SEARCHING_LINE_REGEX = Regex("(?m)^[ \\t]*검색\\s*중[.…·\\s]*$")

    private val WHITESPACE_REGEX = Regex("\\s+")

    // 본문 최대 길이 (말풍선 및 DB 보호)
    private const val MAX_BODY_CHARS = 2600

    /** 원문에 '답변 완료' 푸터 문구가 있는지 (스트리밍 종료 판단 보조) */
    fun hasCompletionFooter(raw: String): Boolean = FOOTER_REGEX.containsMatchIn(raw)

    /** 원문에 '검색 중' 진행 줄이 남아있는지 (아직 생성 중 판단 보조) */
    fun isStillSearching(raw: String): Boolean = SEARCHING_LINE_REGEX.containsMatchIn(raw)

    /**
     * @param raw 추출한 원문
     * @param prompt 내가 구글에 보낸 q 질문 프롬프트 전체 원문
     * @param originalQuestion 사용자가 입력한 원래 질문 (대화목록 제목 에코 제거용)
     */
    fun clean(raw: String, prompt: String, originalQuestion: String): String {
        var text = raw.replace("\r", "").replace('\u00a0', ' ')

        // 1) "에 대한 AI 모드 대답" 바로 다음 줄부터 본문으로 자르기
        val headerIdx = text.indexOf(HEADER_MARK)
        if (headerIdx >= 0) {
            val lineEnd = text.indexOf('\n', headerIdx)
            text = if (lineEnd >= 0) text.substring(lineEnd + 1) else ""
        }

        // 2) 하단 푸터 제거
        text = FOOTER_REGEX.replace(text, "")

        // 3) 질문 프롬프트 에코 제거
        text = removePromptBlock(text, prompt)
        text = removeLeadingEchoLines(text, prompt, originalQuestion)

        // 4) 검색 중 문구 제거
        text = SEARCHING_LINE_REGEX.replace(text, "")

        // 5) 사이드바 히스토리 오염 문구 포함 줄 100% 제거 + 관련 추천 질문 영역 직전까지 자르기
        val kept = mutableListOf<String>()
        var accumulatedChars = 0
        for (line in text.lines()) {
            val trimmed = line.trim()
            if (SIDEBAR_MARKERS.any { trimmed.contains(it) }) continue
            if (accumulatedChars >= 40 && RELATED_HEADER_REGEX.matches(trimmed)) {
                break
            }
            kept.add(line.trimEnd())
            accumulatedChars += trimmed.length
        }

        // 정리: 연속 빈 줄 압축
        text = kept.joinToString("\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        return if (text.length > MAX_BODY_CHARS) {
            text.take(MAX_BODY_CHARS).trimEnd() + "\n…(이하 생략)"
        } else {
            text
        }
    }

    /**
     * 프롬프트 전체가 공백/줄바꿈만 달라진 채 본문에 그대로 박혀 있으면 통째로 제거한다.
     */
    private fun removePromptBlock(text: String, prompt: String): String {
        val tokens = prompt.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
        if (tokens.size < 3) return text
        return runCatching {
            val pattern = tokens.joinToString("\\s*") { Regex.escape(it) }
            Regex(pattern).replace(text, "")
        }.getOrDefault(text)
    }

    /**
     * 상단에 남은 질문 에코(잘려서 "…"로 끝나는 경우 포함)를 줄 단위로 제거한다.
     * 본문 첫 줄이 질문과 무관하면 즉시 멈춘다.
     */
    private fun removeLeadingEchoLines(text: String, prompt: String, originalQuestion: String): String {
        val normPrompt = prompt.replace(WHITESPACE_REGEX, "")
        val normQuestionHead = originalQuestion.replace(WHITESPACE_REGEX, "").take(20)
        val lines = text.split("\n").toMutableList()

        while (lines.isNotEmpty()) {
            val line = lines.first().trim()
            if (line.isEmpty()) {
                lines.removeAt(0)
                continue
            }
            val norm = line.replace(WHITESPACE_REGEX, "").trimEnd('…', '.')
            val isEcho =
                (norm.length >= 6 && normPrompt.contains(norm)) ||
                    (normQuestionHead.length >= 8 && norm.startsWith(normQuestionHead))
            if (isEcho) lines.removeAt(0) else break
        }
        return lines.joinToString("\n")
    }
}
