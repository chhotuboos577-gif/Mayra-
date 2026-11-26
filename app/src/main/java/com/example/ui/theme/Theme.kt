package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val MayraDarkColorScheme = darkColorScheme(
    primary = JarvisCyan,
    onPrimary = ObsidianVoid,
    primaryContainer = JarvisCyanDeep,
    onPrimaryContainer = JarvisCyanGlow,
    secondary = MayraIris,
    onSecondary = Color.White,
    secondaryContainer = MayraIrisDeep,
    onSecondaryContainer = MayraIrisSoft,
    tertiary = BioEmerald,
    onTertiary = ObsidianVoid,
    tertiaryContainer = BioEmeraldContainer,
    onTertiaryContainer = BioEmerald,
    background = ObsidianVoid,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianPanel,
    onSurfaceVariant = TextSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianPanel,
    surfaceContainerHigh = ObsidianPanelHigh,
    surfaceContainerHighest = Color(0xFF233252),
    outline = ObsidianOutline,
    outlineVariant = ObsidianOutlineSubtle,
    error = CrimsonAlert,
    onError = Color.White,
    errorContainer = CrimsonContainer,
    onErrorContainer = Color(0xFFFCA5A5)
)

val MayraShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MayraAiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MayraDarkColorScheme,
        typography = Typography,
        shapes = MayraShapes,
        content = content
    )
}
