package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val GoldAiDarkColorScheme = darkColorScheme(
    primary = GoldPrimary,
    onPrimary = ObsidianNavy,
    primaryContainer = GoldContainer,
    onPrimaryContainer = GoldSoft,
    secondary = BullGreen,
    onSecondary = ObsidianNavy,
    secondaryContainer = BullGreenContainer,
    onSecondaryContainer = BullGreenSoft,
    tertiary = BearRed,
    onTertiary = TextPrimary,
    tertiaryContainer = BearRedContainer,
    onTertiaryContainer = BearRedSoft,
    background = ObsidianNavy,
    onBackground = TextPrimary,
    surface = SurfaceNavy,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceNavyElevated,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianNavy,
    surfaceContainerLow = SurfaceNavy,
    surfaceContainer = SurfaceNavyElevated,
    surfaceContainerHigh = SurfaceNavyHigher,
    surfaceContainerHighest = HairlineBorder,
    outline = HairlineBorder,
    outlineVariant = SurfaceNavyHigher,
    error = BearRed,
    onError = TextPrimary,
    errorContainer = BearRedContainer,
    onErrorContainer = BearRedSoft,
)

private val GoldAiShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
fun GoldAiTheme(
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = GoldAiDarkColorScheme,
            typography = GoldAiTypography,
            shapes = GoldAiShapes,
            content = content,
        )
    }
}
