package com.ppsshh89.fourai.ui

import com.ppsshh89.fourai.api.ApiSettings
import com.ppsshh89.fourai.data.AiElement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2D 오피스 회의실 상태 헬퍼 및 파트 2/2 신규 기본값 단위 테스트
 */
class OfficeStageAndSettingsTest {

    @Test
    fun `4원소 캐릭터 발표 픽셀 말풍선 문구 검증`() {
        assertEquals("내가 먼저 찾아볼게!", officeBubbleText(AiElement.HYDROGEN))
        assertEquals("잠깐, 그건 아쉽지!", officeBubbleText(AiElement.HELIUM))
        assertEquals("팩트 체크한다!", officeBubbleText(AiElement.NEON))
        assertEquals("팀장 최종 정리!", officeBubbleText(AiElement.CARBON))
    }

    @Test
    fun `캐릭터 이동 보간 함수는 목표 도착 여부와 스텝 크기를 정확히 계산`() {
        val (x1, y1, done1) = moveToward(0f, 0f, 100f, 0f, maxStep = 25f)
        assertEquals(25f, x1, 0.01f)
        assertEquals(0f, y1, 0.01f)
        assertFalse(done1)

        val (x2, y2, done2) = moveToward(90f, 0f, 100f, 0f, maxStep = 25f)
        assertEquals(100f, x2, 0.01f)
        assertEquals(0f, y2, 0.01f)
        assertTrue(done2)
    }

    @Test
    fun `진짜 삼브 카본 자동 열기 기본값은 ON(true) 및 Carbon 액센트 샴페인 골드 검증`() {
        assertTrue(ApiSettings().autoOpenCarbonTab)
        assertEquals(0xFFE6C17AL, AiElement.CARBON.accentHex)
    }
}
