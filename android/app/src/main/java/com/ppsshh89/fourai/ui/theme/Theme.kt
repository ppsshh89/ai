package com.ppsshh89.fourai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * 다크모드 카카오톡 단톡방 감성 컬러 팔레트
 */
object ChatColors {
    val RoomBackground = Color(0xFF1B2029)
    val RoomBackgroundDeep = Color(0xFF161B23)
    val ChromeBackground = Color(0xFF12161D)
    val SurfaceCard = Color(0xFF222935)
    val AiBubble = Color(0xFF262D38)
    val CarbonBubble = Color(0xFF2F2329)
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
    val Carbon = Color(0xFFFF6B6B)
}

private val FourAiDarkScheme = darkColorScheme(
    primary = ChatColors.MyBubble,
    onPrimary = ChatColors.TextOnYellow,
    secondary = ChatColors.Hydrogen,
    onSecondary = Color(0xFF12161D),
    background = ChatColors.RoomBackground,
    onBackground = ChatColors.TextPrimary,
    surface = ChatColors.ChromeBackground,
    onSurface = ChatColors.TextPrimary,
    surfaceVariant = ChatColors.AiBubble,
    onSurfaceVariant = ChatColors.TextSecondary,
    error = ChatColors.Carbon
)

@Composable
fun FourAiChatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FourAiDarkScheme,
        content = content
    )
}
