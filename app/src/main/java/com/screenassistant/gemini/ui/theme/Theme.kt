package com.screenassistant.gemini.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val ColorOverlayDivider = androidx.compose.ui.graphics.Color(0xFF1B263B)

private val GeminiDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianBlack,
    primaryContainer = DeepCyanContainer,
    onPrimaryContainer = BrightCyan,
    secondary = LuminousBlue,
    onSecondary = FrostWhite,
    secondaryContainer = DeepBlueContainer,
    onSecondaryContainer = CoolSilver,
    tertiary = IndigoAccent,
    onTertiary = FrostWhite,
    background = ObsidianBlack,
    onBackground = FrostWhite,
    surface = DeepCharcoal,
    onSurface = FrostWhite,
    surfaceVariant = SurfaceCard,
    onSurfaceVariant = MutedSlate,
    surfaceContainerLowest = ObsidianBlack,
    surfaceContainerLow = DeepCharcoal,
    surfaceContainer = ElevatedSurface,
    surfaceContainerHigh = SurfaceCard,
    surfaceContainerHighest = SurfaceCardHighest,
    outline = SubtleBorder,
    outlineVariant = ColorOverlayDivider,
    error = RoseError,
    onError = FrostWhite,
    errorContainer = RoseContainer,
    onErrorContainer = FrostWhite
)

val GeminiShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun GeminiAssistantTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = GeminiDarkColorScheme,
        typography = GeminiTypography,
        shapes = GeminiShapes,
        content = content
    )
}
