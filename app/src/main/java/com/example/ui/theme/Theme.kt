package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DevezDarkColorScheme = darkColorScheme(
    primary = ChampagneGold,
    onPrimary = OnGold,
    primaryContainer = Color(0xFF332814),
    onPrimaryContainer = ChampagneGoldBright,
    secondary = SedanNavyLight,
    onSecondary = CrispIvory,
    secondaryContainer = SedanNavyContainer,
    onSecondaryContainer = Color(0xFFCFE0FA),
    tertiary = DutyEmerald,
    onTertiary = Color(0xFF062519),
    tertiaryContainer = DutyEmeraldContainer,
    onTertiaryContainer = Color(0xFFA7F3D0),
    background = ObsidianBg,
    onBackground = CrispIvory,
    surface = CharcoalSurface,
    onSurface = CrispIvory,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = MutedSilver,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = CharcoalSurface,
    surfaceContainer = SlateSurfaceVariant,
    surfaceContainerHigh = SlateSurfaceHigh,
    surfaceContainerHighest = Color(0xFF2E3546),
    outline = OutlineSubtle,
    outlineVariant = Color(0xFF252A36),
    error = AlertCrimson,
    onError = Color(0xFF2D0B0E),
    errorContainer = AlertCrimsonContainer,
    onErrorContainer = Color(0xFFFECACA)
)

private val DevezLightColorScheme = lightColorScheme(
    primary = SedanNavy,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6E3FA),
    onPrimaryContainer = Color(0xFF0F213B),
    secondary = ChampagneGoldDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF4E6C5),
    onSecondaryContainer = Color(0xFF2E2208),
    tertiary = Color(0xFF0D7A56),
    onTertiary = Color.White,
    background = IvoryLightBg,
    onBackground = LightInk,
    surface = IvoryLightSurface,
    onSurface = LightInk,
    surfaceVariant = IvoryLightSurfaceVariant,
    onSurfaceVariant = LightMutedInk,
    outline = LightOutline,
    error = Color(0xFFB91C1C),
    onError = Color.White
)

private val DevezShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

// Default to the signature luxury dark obsidian & champagne gold theme matching the user's Devez Cabs banner.
@Composable
fun DevezCabsTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DevezDarkColorScheme else DevezLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = DevezShapes,
        content = content
    )
}
