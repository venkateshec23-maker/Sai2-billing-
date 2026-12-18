package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val BrightLightColorScheme = lightColorScheme(
    primary = BrandMaroon,
    onPrimary = Color.White,
    primaryContainer = BrandMaroonContainer,
    onPrimaryContainer = BrandOnMaroonContainer,
    secondary = BrandGold,
    onSecondary = BrandGoldOn,
    secondaryContainer = BrandGoldContainer,
    onSecondaryContainer = BrandOnGoldContainer,
    tertiary = BrandEmerald,
    onTertiary = Color.White,
    tertiaryContainer = BrandEmeraldContainer,
    onTertiaryContainer = BrandOnEmeraldContainer,
    error = BrandError,
    onError = Color.White,
    errorContainer = BrandErrorContainer,
    onErrorContainer = BrandOnErrorContainer,
    background = SurfacePureWhite,
    onBackground = InkDark,
    surface = SurfacePureWhite,
    onSurface = InkDark,
    surfaceVariant = SurfaceSunlitGold,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = SurfacePureWhite,
    surfaceContainerLow = SurfaceIvoryLow,
    surfaceContainer = SurfaceSunlitGold,
    surfaceContainerHigh = SurfaceChampagneHigh,
    surfaceContainerHighest = SurfaceHighest,
    outline = GoldOutline,
    outlineVariant = GoldOutlineVariant
)

private val WarmDarkColorScheme = darkColorScheme(
    primary = DarkMaroon,
    onPrimary = DarkOnMaroon,
    primaryContainer = DarkMaroonContainer,
    onPrimaryContainer = Color(0xFFFFD9DC),
    secondary = DarkGold,
    onSecondary = DarkOnGold,
    secondaryContainer = DarkGoldContainer,
    onSecondaryContainer = Color(0xFFFFECB3),
    tertiary = Color(0xFF6EE7B7),
    onTertiary = Color(0xFF003822),
    tertiaryContainer = Color(0xFF065F46),
    onTertiaryContainer = Color(0xFFD1FAE5),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = DarkSurface,
    onBackground = Color(0xFFFDF2F3),
    surface = DarkSurface,
    onSurface = Color(0xFFFDF2F3),
    surfaceVariant = DarkSurfaceHigh,
    onSurfaceVariant = Color(0xFFE5C8CC),
    surfaceContainerLow = DarkSurfaceLow,
    surfaceContainer = DarkSurfaceHigh,
    surfaceContainerHigh = Color(0xFF3E2327),
    outline = Color(0xFFB38B3A),
    outlineVariant = Color(0xFF5A3B3F)
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ShreeSaiTheme(
    darkTheme: Boolean = false,
    isKannada: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) WarmDarkColorScheme else BrightLightColorScheme
    val typography = remember(isKannada) { buildAppTypography(isKannada) }
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = AppShapes,
        content = content
    )
}
