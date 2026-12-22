package com.ppsshh89.fourai.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 기존 검증된 4개 모델 URL 규격 및 세션 제목 생성 보호 단위 테스트
 */
class ModelsUrlAndSessionTest {

    @Test
    fun `4개 모델 URL 파라미터 규격이 훼손되지 않고 유지됨`() {
        val q = "청주 스타필드 빌리지"
        val hUrl = SearchUrlBuilder.buildUrl(AiElement.HYDROGEN, q)
        val heUrl = SearchUrlBuilder.buildUrl(AiElement.HELIUM, q, mapOf(AiElement.HYDROGEN to "수소 답변"))
        val neUrl = SearchUrlBuilder.buildUrl(
            AiElement.NEON,
            q,
            mapOf(AiElement.HYDROGEN to "수소 답변", AiElement.HELIUM to "헬륨 답변")
        )
        val cUrl = SearchUrlBuilder.buildUrl(
            AiElement.CARBON,
            q,
            mapOf(
                AiElement.HYDROGEN to "수소 답변",
                AiElement.HELIUM to "헬륨 답변",
                AiElement.NEON to "네온 답변"
            )
        )

        val expectedPrefix = "https://" + "www.google.com" + "/search?"
        assertTrue(hUrl.startsWith(expectedPrefix) && hUrl.contains("udm=50") && hUrl.contains("csuir=1"))
        assertTrue(heUrl.startsWith(expectedPrefix) && heUrl.contains("udm=50") && heUrl.contains("arv=6"))
        assertTrue(neUrl.startsWith(expectedPrefix) && neUrl.contains("udm=50") && neUrl.contains("arv=5"))
        assertTrue(cUrl.startsWith(expectedPrefix) && cUrl.contains("udm=50") && cUrl.contains("arv=4") && cUrl.contains("zs=1"))
    }

    @Test
    fun `대화목록 자동 제목 생성 및 말줄임 검증`() {
        assertEquals("오창 양청리 삼겹살집", buildSessionTitle("  오창   양청리 삼겹살집  "))
        val longTitle = buildSessionTitle("가".repeat(40), maxChars = 10)
        assertEquals("가".repeat(10) + "…", longTitle)
        assertEquals("새 대화", buildSessionTitle("   "))
    }
}
