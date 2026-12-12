package com.vinyl.shared.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val VinylLightColorScheme = lightColorScheme(
    primary = Color(0xFFB84A27),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBD0),
    onPrimaryContainer = Color(0xFF3C0C00),
    secondary = Color(0xFF6F5B4F),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF5E2D6),
    onSecondaryContainer = Color(0xFF28180F),
    tertiary = Color(0xFF8A6D3B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF7E3BE),
    onTertiaryContainer = Color(0xFF2B1E05),
    background = Color(0xFFFAF8F5),
    onBackground = Color(0xFF1E1A17),
    surface = Color(0xFFFAF8F5),
    onSurface = Color(0xFF1E1A17),
    surfaceVariant = Color(0xFFECE6DD),
    onSurfaceVariant = Color(0xFF635A52),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F1EB),
    surfaceContainer = Color(0xFFEFEAE2),
    surfaceContainerHigh = Color(0xFFE9E3D9),
    surfaceContainerHighest = Color(0xFFE2DBD0),
    outline = Color(0xFF857A70),
    outlineVariant = Color(0xFFD8CEC4),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

private val VinylDarkColorScheme = darkColorScheme(
    primary = Color(0xFFF2845C),
    onPrimary = Color(0xFF481404),
    primaryContainer = Color(0xFF782C13),
    onPrimaryContainer = Color(0xFFFFDBD0),
    secondary = Color(0xFFD8C2B5),
    onSecondary = Color(0xFF3B2B22),
    secondaryContainer = Color(0xFF4E3D33),
    onSecondaryContainer = Color(0xFFF5E2D6),
    tertiary = Color(0xFFE0C38C),
    onTertiary = Color(0xFF3F2E0E),
    tertiaryContainer = Color(0xFF58441B),
    onTertiaryContainer = Color(0xFFF7E3BE),
    background = Color(0xFF131110),
    onBackground = Color(0xFFF3ECE6),
    surface = Color(0xFF131110),
    onSurface = Color(0xFFF3ECE6),
    surfaceVariant = Color(0xFF2C2724),
    onSurfaceVariant = Color(0xFFB8ABA0),
    surfaceContainerLowest = Color(0xFF0E0C0B),
    surfaceContainerLow = Color(0xFF1A1715),
    surfaceContainer = Color(0xFF211E1B),
    surfaceContainerHigh = Color(0xFF2A2623),
    surfaceContainerHighest = Color(0xFF342F2B),
    outline = Color(0xFF8C7F75),
    outlineVariant = Color(0xFF3D3631),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

private val VinylTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
)

private val VinylShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun VinylTheme(
    isDarkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (isDarkTheme) VinylDarkColorScheme else VinylLightColorScheme,
        typography = VinylTypography,
        shapes = VinylShapes,
        content = content,
    )
}
