package com.ppsshh89.fourai.web

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AnswerCleaner 정밀 파싱·가독성 규칙 단위 테스트
 */
class AnswerCleanerTest {

    private val sampleQuestion = "청주 스타필드 빌리지에 아직 오픈안한 매장이 무엇일까?"
    private val samplePrompt = "$sampleQuestion (핵심 정보와 대표 후보 위주로 5줄 이내로 빠르게 조사해줘)"

    @Test
    fun `하단 면책문구 AI는 실수를 할 수 있으니 이후 전체 절단`() {
        val raw = """
            청주 스타필드 빌리지에 대한 AI 모드 대답
            청주 스타필드 빌리지는 12월 18일 그랜드 오픈했으며 일부 매장은 순차 개점 예정입니다.
            AI는 실수를 할 수 있으니 중요한 정보는 다시 확인하세요.
            개인정보처리방침 · 약관 · 2026-12-20 매일경제 기사 요약 스니펫
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertTrue(cleaned.contains("청주 스타필드 빌리지는 12월 18일"))
        assertFalse(cleaned.contains("AI는 실수를 할 수 있으니"))
        assertFalse(cleaned.contains("매일경제"))
        assertTrue(AnswerCleaner.hasCompletionFooter(raw))
    }

    @Test
    fun `하단 면책문구 AI 대답에는 오류가 있을 수 있습니다 이후 전체 절단`() {
        val raw = """
            본문 첫 줄입니다. 충분히 긴 테스트 문장으로 구성되어 있습니다.
            AI 대답에는 오류가 있을 수 있습니다. 자세히 알아보기
            관련 뉴스 출처 카드 1
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertFalse(cleaned.contains("오류가 있을 수 있습니다"))
        assertFalse(cleaned.contains("관련 뉴스 출처"))
        assertTrue(AnswerCleaner.hasCompletionFooter(raw))
    }

    @Test
    fun `하단 문구 알려 주셔서 감사합니다 뒤 공백 없이 Google은 붙은 케이스 절단`() {
        val raw = """
            청주 스타필드 빌리지에 대한 AI 모드 대답
            **청주 스타필드 빌리지** 일부 매장은 내년 상반기 오픈 예정입니다.
            알려 주셔서 감사합니다.Google은 사용자 의견을 수집하여 서비스 품질을 개선합니다.
            2026-12-19 충청일보 기사 스니펫
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertTrue(cleaned.contains("**청주 스타필드 빌리지**"))
        assertFalse(cleaned.contains("알려 주셔서 감사합니다"))
        assertFalse(cleaned.contains("Google은"))
        assertFalse(cleaned.contains("충청일보"))
        assertTrue(AnswerCleaner.hasCompletionFooter(raw))
    }

    @Test
    fun `하단 문구 법적 문제가 있는 경우 법적 삭제 요청 이후 전체 절단`() {
        val raw = """
            일부 식음료 매장이 인테리어 공사 중입니다.
            법적 문제가 있는 경우 법적 삭제 요청 페이지를 방문하세요.
            추가 약관 안내 텍스트
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertEquals("일부 식음료 매장이 인테리어 공사 중입니다.", cleaned)
        assertTrue(AnswerCleaner.hasCompletionFooter(raw))
    }

    @Test
    fun `첫 문장 주어 보존 - 헤더 뒤 질문 키워드 포함 문장 온전 유지`() {
        val raw = """
            $samplePrompt
            청주 스타필드 빌리지에 아직 오픈안한 매장이 무엇일까?에 대한 AI 모드 대답
            청주 스타필드 빌리지는 12월 18일 1차 오픈을 마쳤으며 아직 오픈하지 않은 매장은 아래와 같습니다.
            • **아웃백 스테이크하우스** (2층). 순차 오픈 예정입니다.
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertTrue(
            "첫 문장 주어가 잘리면 안 됨: $cleaned",
            cleaned.startsWith("청주 스타필드 빌리지는 12월 18일")
        )
        assertTrue(cleaned.contains("**아웃백 스테이크하우스** (2층)"))
    }

    @Test
    fun `헤더가 없어도 답변 서술어가 있는 첫 문장은 주어가 유지됨`() {
        val raw = """
            $sampleQuestion
            청주 스타필드 빌리지는 12월 18일 개장했습니다.
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertEquals("청주 스타필드 빌리지는 12월 18일 개장했습니다.", cleaned)
    }

    @Test
    fun `사이드바 문구 및 순수 UI 버튼 문구만 핀셋 제거하고 고유명사 보존`() {
        val raw = """
            청주 스타필드 빌리지에 대한 AI 모드 대답
            대화목록 검색
            새 대화목록
            노트북 추가
            어제 질문 옵션 더보기
            • **도쿄스테이크** (2층). 직화구이 전문점입니다. 대답이 마음에 드시나요?
            옵션 더보기
            복사
            공유
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertTrue(cleaned.contains("**도쿄스테이크** (2층). 직화구이 전문점입니다."))
        assertFalse(cleaned.contains("대화목록 검색"))
        assertFalse(cleaned.contains("새 대화목록"))
        assertFalse(cleaned.contains("노트북 추가"))
        assertFalse(cleaned.contains("옵션 더보기"))
        assertFalse(cleaned.contains("대답이 마음에 드시나요"))
    }

    @Test
    fun `글머리 기호 항목 사이 빈 줄 여백 보장 및 마침표 띄어쓰기 보정`() {
        val raw = """
            청주 스타필드 빌리지에 대한 AI 모드 대답
            총 2곳이 확인됩니다.자세한 내용은 매장 공지를 참고하세요.
            • **브랜드A** (1층).오픈 준비 중입니다.
            • **브랜드B** (2층).내년 초 입점 예정입니다.
            공식 안내 주소는 google.com 및 버전 v1.3.0 기준입니다.
        """.trimIndent()

        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertTrue(cleaned.contains("확인됩니다. 자세한 내용은"))
        assertTrue(cleaned.contains("(1층). 오픈 준비 중입니다."))
        assertTrue(cleaned.contains("(2층). 내년 초 입점 예정입니다."))
        assertTrue("불릿 사이 빈 줄이 있어야 함:\n$cleaned", cleaned.contains("준비 중입니다.\n\n• **브랜드B**"))
        assertTrue("도메인 보존 실패: $cleaned", cleaned.contains("google.com"))
        assertTrue("버전 보존 실패: $cleaned", cleaned.contains("v1.3.0"))
    }

    @Test
    fun `검색 중 줄 감지 및 제거 검증`() {
        val raw = "검색 중…\n청주 스타필드 빌리지 오픈 정보입니다."
        assertTrue(AnswerCleaner.isStillSearching(raw))
        val cleaned = AnswerCleaner.clean(raw, samplePrompt, sampleQuestion)
        assertFalse(cleaned.contains("검색 중"))
        assertTrue(cleaned.contains("청주 스타필드 빌리지 오픈 정보입니다."))
    }

    @Test
    fun `긴 본문 상한 절단 시 미닫힘 볼드 기호 정리`() {
        val repeated = "테스트 **강조구간** 문장입니다. ".repeat(140)
        val cleaned = AnswerCleaner.clean(repeated, samplePrompt, sampleQuestion)
        assertTrue(cleaned.endsWith("…(이하 생략)"))
        val bodyOnly = cleaned.removeSuffix("\n…(이하 생략)")
        val boldMarkerCount = Regex("\\*\\*").findAll(bodyOnly).count()
        assertEquals("볼드 기호가 짝수여야 함", 0, boldMarkerCount % 2)
    }
}
