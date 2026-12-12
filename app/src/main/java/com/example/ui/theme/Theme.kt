package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val YowiCozyTealColorScheme = lightColorScheme(
    primary = YowiDeepTeal,
    onPrimary = Color.White,
    primaryContainer = YowiSoftGrayWell,
    onPrimaryContainer = YowiCharcoalInk,
    secondary = YowiAmberAccent,
    onSecondary = Color.White,
    secondaryContainer = YowiButtercream,
    onSecondaryContainer = YowiCharcoalInk,
    tertiary = YowiPeachMascot,
    onTertiary = YowiCharcoalInk,
    tertiaryContainer = YowiPeachBg,
    onTertiaryContainer = YowiPeachInk,
    background = YowiTealBackdrop,
    onBackground = YowiCharcoalInk,
    surface = YowiCardWhite,
    onSurface = YowiCharcoalInk,
    surfaceVariant = YowiSoftGrayWell,
    onSurfaceVariant = YowiMutedSlate,
    outline = YowiOutlineSoft,
    outlineVariant = YowiTealBorder,
    error = YowiOverdueCoral,
    onError = Color.White,
    errorContainer = YowiOverdueBg,
    onErrorContainer = YowiOverdueCoral
)

val YowiShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun YowiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = YowiCozyTealColorScheme,
        typography = YowiTypography,
        shapes = YowiShapes,
        content = content
    )
}
