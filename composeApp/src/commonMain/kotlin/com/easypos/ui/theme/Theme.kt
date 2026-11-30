package com.easypos.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Palette taken from the "POS Restaurant (Community)" Figma file. */
object PosColors {
    val Orange = Color(0xFFF2542D)
    val OrangeSoft = Color(0xFFFFE9E3)
    val Green = Color(0xFF1E9E63)
    val GreenSoft = Color(0xFFE2F5EB)
    val Canvas = Color(0xFFEDF1F7)
    val Card = Color.White
    val Border = Color(0xFFE3E8F0)
    val Ink = Color(0xFF1F2430)
    val Muted = Color(0xFF8A93A5)
    val Danger = Color(0xFFD93025)
    val DangerSoft = Color(0xFFFDE8E7)
    val Amber = Color(0xFFB7791F)
    val AmberSoft = Color(0xFFFFF4DB)
    val Blue = Color(0xFF2F6FED)
    val BlueSoft = Color(0xFFE6EEFD)
}

private val Colors = lightColorScheme(
    primary = PosColors.Orange,
    onPrimary = Color.White,
    primaryContainer = PosColors.OrangeSoft,
    onPrimaryContainer = PosColors.Orange,
    secondary = PosColors.Green,
    onSecondary = Color.White,
    secondaryContainer = PosColors.GreenSoft,
    background = PosColors.Canvas,
    onBackground = PosColors.Ink,
    surface = PosColors.Card,
    onSurface = PosColors.Ink,
    surfaceVariant = Color(0xFFF5F7FB),
    onSurfaceVariant = PosColors.Muted,
    outline = PosColors.Border,
    outlineVariant = PosColors.Border,
    error = PosColors.Danger,
)

private val Type = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp),
)

@Composable
fun PosTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}
