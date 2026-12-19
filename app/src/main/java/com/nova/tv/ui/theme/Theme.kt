package com.nova.tv.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Nova {
    val Bg = Color(0xFF0A0A0F)
    val Surface = Color(0xFF15151D)
    val SurfaceHi = Color(0xFF20202B)
    val Accent = Color(0xFF8B5CF6)
    val AccentHi = Color(0xFFA78BFA)
    val TextHi = Color(0xFFF5F5F7)
    val TextMid = Color(0xFFB8B8C6)
    val TextLow = Color(0xFF777788)
    val Gold = Color(0xFFF5C518)
    val Live = Color(0xFFEF4444)

    val RailCollapsed = 64.dp
    val ContentStart = 28.dp

    val AccentBrush = Brush.linearGradient(listOf(Color(0xFF6D28D9), Color(0xFF8B5CF6), Color(0xFFEC4899)))
}

private val NovaTypography = Typography(
    displaySmall = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Nova.TextHi, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = Nova.TextHi),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Nova.TextHi),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Nova.TextHi),
    bodyMedium = TextStyle(fontSize = 14.sp, color = Nova.TextMid, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, color = Nova.TextMid),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Nova.TextMid),
)

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Nova.Accent,
            background = Nova.Bg,
            surface = Nova.Surface,
            onBackground = Nova.TextHi,
            onSurface = Nova.TextHi,
        ),
        typography = NovaTypography,
        content = content,
    )
}
