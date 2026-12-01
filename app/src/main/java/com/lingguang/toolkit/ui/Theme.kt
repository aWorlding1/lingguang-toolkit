package com.lingguang.toolkit.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 状态色（M3 没有内置的成功/警告色，统一放这里，全 App 只许从这里取） */
object LgPalette {
    val SuccessFg = Color(0xFF7BE0A0)
    val SuccessBg = Color(0xFF123222)
    val WarnFg = Color(0xFFFFD27A)
    val WarnBg = Color(0xFF3A2D0C)
    val ErrFg = Color(0xFFFFB4AB)
    val ErrBg = Color(0xFF4A1612)
}

/** 全 App 只有一套深色方案：单一紫色强调色。禁止使用动态取色(dynamicColor)，禁止出现棕色。 */
private val LgColorScheme = darkColorScheme(
    primary = Color(0xFFBBA7FF),
    onPrimary = Color(0xFF2B1A6B),
    primaryContainer = Color(0xFF433486),
    onPrimaryContainer = Color(0xFFE9E0FF),
    secondary = Color(0xFFCBC2E3),
    onSecondary = Color(0xFF332D4A),
    secondaryContainer = Color(0xFF3D3657),
    onSecondaryContainer = Color(0xFFE8DFFF),
    tertiary = Color(0xFF8FD8C4),
    onTertiary = Color(0xFF00382E),
    tertiaryContainer = Color(0xFF1B4F43),
    onTertiaryContainer = Color(0xFFB0F2DE),
    background = Color(0xFF131020),
    onBackground = Color(0xFFE8E1F5),
    surface = Color(0xFF131020),
    onSurface = Color(0xFFE8E1F5),
    surfaceVariant = Color(0xFF2E2742),
    onSurfaceVariant = Color(0xFFCBC2DE),
    outline = Color(0xFF958CAB),
    outlineVariant = Color(0xFF4A4260),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceContainerLowest = Color(0xFF0E0B19),
    surfaceContainerLow = Color(0xFF181427),
    surfaceContainer = Color(0xFF1D1830),
    surfaceContainerHigh = Color(0xFF282239),
    surfaceContainerHighest = Color(0xFF332D45),
)

private val LgTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
)

private val LgShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun LingguangTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LgColorScheme,
        typography = LgTypography,
        shapes = LgShapes,
        content = content,
    )
}
