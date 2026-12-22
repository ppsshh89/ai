package com.ppsshh89.fourai.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight

/**
 * 말풍선 본문 마크다운 토큰
 */
data class BubbleTextSegment(
    val text: String,
    val isBold: Boolean = false,
    val isBulletMarker: Boolean = false
)

/**
 * 문단 분리를 수행한다. (빈 줄 기준 분리, 각 문단 내부 줄바꿈은 보존)
 */
fun splitIntoParagraphs(text: String): List<String> {
    if (text.isBlank()) return emptyList()
    return text.replace("\r", "")
        .split(Regex("\\n{2,}"))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
}

/**
 * 한 문단의 `**강조텍스트**` 마크다운과 선두 불릿(`• `)을 순수 Kotlin 세그먼트로 파싱한다.
 * 단위 테스트(JVM)에서 Compose 런타임 없이 검증할 수 있도록 분리했다.
 */
fun parseMarkdownSegments(paragraph: String): List<BubbleTextSegment> {
    if (paragraph.isEmpty()) return emptyList()

    val result = mutableListOf<BubbleTextSegment>()
    val lines = paragraph.split("\n")

    lines.forEachIndexed { lineIdx, rawLine ->
        if (lineIdx > 0) {
            result.add(BubbleTextSegment("\n"))
        }

        var line = rawLine
        if (line.startsWith("• ")) {
            result.add(BubbleTextSegment("• ", isBold = true, isBulletMarker = true))
            line = line.removePrefix("• ")
        } else if (line.startsWith("- ")) {
            result.add(BubbleTextSegment("• ", isBold = true, isBulletMarker = true))
            line = line.removePrefix("- ")
        }

        var cursor = 0
        while (cursor < line.length) {
            val start = line.indexOf("**", cursor)
            if (start < 0) {
                result.add(BubbleTextSegment(line.substring(cursor)))
                break
            }
            val end = line.indexOf("**", start + 2)
            if (end < 0) {
                // 닫히지 않은 ** 는 원문 기호 오염 없이 평문 처리
                result.add(BubbleTextSegment(line.substring(cursor).replace("**", "")))
                break
            }

            if (start > cursor) {
                result.add(BubbleTextSegment(line.substring(cursor, start)))
            }
            val boldContent = line.substring(start + 2, end)
            if (boldContent.isNotEmpty()) {
                result.add(BubbleTextSegment(boldContent, isBold = true))
            }
            cursor = end + 2
        }
    }

    return result
}

/**
 * 말풍선용 AnnotatedString 생성기
 * - `**핵심 키워드**`: Bold + 밝은 강조색 (secondaryBoldColor 지정 시 소프트 골드·에메랄드 민트처럼 2색 교차 강조)
 * - `• `: 모델 포인트 색 + Bold
 */
fun buildBubbleAnnotatedString(
    paragraph: String,
    accentColor: Color,
    boldColor: Color,
    secondaryBoldColor: Color = boldColor
): AnnotatedString {
    val segments = parseMarkdownSegments(paragraph)
    var boldToggle = 0
    return buildAnnotatedString {
        segments.forEach { seg ->
            when {
                seg.isBulletMarker -> {
                    pushStyle(SpanStyle(color = accentColor, fontWeight = FontWeight.Black))
                    append(seg.text)
                    pop()
                }
                seg.isBold -> {
                    val chosen = if (boldToggle % 2 == 0) boldColor else secondaryBoldColor
                    boldToggle++
                    pushStyle(SpanStyle(color = chosen, fontWeight = FontWeight.Bold))
                    append(seg.text)
                    pop()
                }
                else -> append(seg.text)
            }
        }
    }
}
