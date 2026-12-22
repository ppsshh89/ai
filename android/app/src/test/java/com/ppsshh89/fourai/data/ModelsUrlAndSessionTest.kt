package com.ppsshh89.fourai.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 삼브 웹 카본 직통 검수 URL 규격 및 대화목록 자동 제목 생성 단위 테스트
 */
class ModelsUrlAndSessionTest {

    @Test
    fun `삼브 웹 카본 직통 검수 URL 파라미터 규격 및 3인 요약 포함 검증`() {
        val q = "오창 양청리에서 제일 유명한 삼겹살집이 뭐야?"
        val url = SearchUrlBuilder.buildCarbonReviewUrl(
            originalQuestion = q,
            collectedAnswers = mapOf(
                AiElement.HYDROGEN to "**숙성 삼겹 전문점**이 대표 후보입니다.",
                AiElement.HELIUM to "주차·가성비 기준으로는 B식당이 무난합니다.",
                AiElement.NEON to "주말 대기시간과 광고성 리뷰 주의가 필요합니다."
            )
        )

        val expectedPrefix = "https://" + "www.google.com" + "/search?hl=ko&sclient=mobile-gws-wiz-hp&udm=50&arv=4&zs=1&q="
        assertTrue("정확한 카본 URL 규격이어야 함: $url", url.startsWith(expectedPrefix))
        val decoded = java.net.URLDecoder.decode(url.removePrefix(expectedPrefix), "UTF-8")
        assertTrue(decoded.contains(q))
        assertTrue(decoded.contains("[1단계 Hydrogen]:"))
        assertTrue(decoded.contains("숙성 삼겹 전문점"))
        assertFalse("URL 검색 질의에 마크다운 **가 남으면 안 됨", decoded.contains("**"))
        assertTrue(decoded.contains("[2단계 Helium]:"))
        assertTrue(decoded.contains("[3단계 Neon]:"))
    }

    @Test
    fun `대화목록 자동 제목 생성 및 말줄임 검증`() {
        assertEquals("오창 양청리 삼겹살집", buildSessionTitle("  오창   양청리 삼겹살집  "))
        val longTitle = buildSessionTitle("가".repeat(40), maxChars = 10)
        assertEquals("가".repeat(10) + "…", longTitle)
        assertEquals("새 대화", buildSessionTitle("   "))
    }

    @Test
    fun `요약 압축 시 최대 길이 초과 절단 및 빈 값 처리`() {
        assertEquals("(응답 없음)", SearchUrlBuilder.summarizeForPrompt("   ", 100))
        val clipped = SearchUrlBuilder.summarizeForPrompt("가".repeat(500), 120)
        assertEquals(120, clipped.length)
    }
}
