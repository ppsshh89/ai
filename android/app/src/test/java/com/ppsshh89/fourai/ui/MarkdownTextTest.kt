package com.ppsshh89.fourai.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 말풍선 마크다운 파서 단위 테스트
 */
class MarkdownTextTest {

    @Test
    fun `빈 줄 기준으로 문단 분리`() {
        val text = "첫 문단입니다.\n\n두 번째 문단입니다.\n\n\n세 번째 문단입니다."
        val paragraphs = splitIntoParagraphs(text)
        assertEquals(listOf("첫 문단입니다.", "두 번째 문단입니다.", "세 번째 문단입니다."), paragraphs)
    }

    @Test
    fun `불릿과 볼드 강조 마크다운 세그먼트 정확히 파싱`() {
        val line = "• **아웃백 스테이크하우스** (2층). **순차 오픈** 예정"
        val segs = parseMarkdownSegments(line)

        assertTrue(segs[0].isBulletMarker)
        assertEquals("• ", segs[0].text)

        assertTrue(segs[1].isBold)
        assertEquals("아웃백 스테이크하우스", segs[1].text)

        assertFalse(segs[2].isBold)
        assertEquals(" (2층). ", segs[2].text)

        assertTrue(segs[3].isBold)
        assertEquals("순차 오픈", segs[3].text)

        assertFalse(segs[4].isBold)
        assertEquals(" 예정", segs[4].text)
    }

    @Test
    fun `하이픈 불릿도 동일한 불릿 마커로 파싱`() {
        val segs = parseMarkdownSegments("- **핵심 결론** 요약")
        assertTrue(segs[0].isBulletMarker)
        assertEquals("• ", segs[0].text)
        assertTrue(segs[1].isBold)
        assertEquals("핵심 결론", segs[1].text)
    }

    @Test
    fun `닫히지 않은 볼드 마커는 기호를 제거하고 평문으로 안전 처리`() {
        val segs = parseMarkdownSegments("매장 **미닫힘 강조 문장")
        val combined = segs.joinToString("") { it.text }
        assertEquals("매장 미닫힘 강조 문장", combined)
        assertFalse(combined.contains("**"))
    }
}
