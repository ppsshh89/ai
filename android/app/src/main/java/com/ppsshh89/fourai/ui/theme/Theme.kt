package com.ppsshh89.fourai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 다크모드 카카오톡 단톡방 + 카본 샴페인 골드 & 딥 네이비 컬러 팔레트
 */
object ChatColors {
    val RoomBackground = Color(0xFF1B2029)
    val RoomBackgroundDeep = Color(0xFF141923)
    val ChromeBackground = Color(0xFF12161D)
    val SurfaceCard = Color(0xFF202733)
    val AiBubble = Color(0xFF252C38)

    // Carbon 팀장 전용: 붉은색 완전 폐기 → 딥 네이비 & 샴페인 골드
    val CarbonBubble = Color(0xFF161B26)
    val Carbon = Color(0xFFE6C17A)        // 샴페인 골드 (테두리·배지·포인트)
    val CarbonSoftGold = Color(0xFFFFE066) // 본문 볼드 강조 1
    val CarbonMint = Color(0xFF63E6BE)     // 본문 볼드 강조 2

    val MyBubble = Color(0xFFFEE500)
    val TextOnYellow = Color(0xFF191919)
    val TextPrimary = Color(0xFFF1F3F5)
    val TextSecondary = Color(0xFFADB5BD)
    val TextMuted = Color(0xFF868E96)
    val BorderSubtle = Color(0x18FFFFFF)
    val BorderStrong = Color(0x28FFFFFF)

    val Hydrogen = Color(0xFF4DABF7)
    val Helium = Color(0xFFFFD43B)
    val Neon = Color(0xFF69DB7C)

    // 삭제/중지/오류 등 위험 액션 전용 (Carbon 카드에는 미사용)
    val Danger = Color(0xFFE07A7A)
}

private val FourAiDarkScheme = darkColorScheme(
    primary = ChatColors.MyBubble,
    onPrimary = ChatColors.TextOnYellow,
    secondary = ChatColors.Carbon,
    onSecondary = Color(0xFF12161D),
    background = ChatColors.RoomBackground,
    onBackground = ChatColors.TextPrimary,
    surface = ChatColors.ChromeBackground,
    onSurface = ChatColors.TextPrimary,
    surfaceVariant = ChatColors.AiBubble,
    onSurfaceVariant = ChatColors.TextSecondary,
    error = ChatColors.Danger
)

@Composable
fun FourAiChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FourAiDarkScheme,
        content = content
    )
}
