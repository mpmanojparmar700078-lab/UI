package com.uiagent.mobile.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.uiagent.mobile.R

enum class AppThemeMode(val storageKey: String) {
    RAINBOW("rainbow"),
    DAYLIGHT("daylight"),
    WARM_PAPER("warm_paper"),
    NIGHT_SLATE("night_slate");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: RAINBOW
    }
}

@Immutable
data class ChatPalette(
    val isDark: Boolean,
    val useRainbow: Boolean,
    val useAmbientMesh: Boolean,
    val background: Color,
    val sheetSurface: Color,
    val subtleSurface: Color,
    val glassSurface: Color,
    val settingsHighlightSurface: Color,
    val divider: Color,
    val primaryInk: Color,
    val mutedInk: Color,
    val accent: Color,
    val accentSecondary: Color,
    val onAccent: Color,
    val danger: Color,
    val listening: Color,
    val rainbowStops: List<Color>,
    val rainbowBubbleStops: List<Color>,
) {
    val rainbowSpectrumBrush: Brush
        get() = Brush.linearGradient(colors = rainbowStops)

    val rainbowHorizontalBrush: Brush
        get() = Brush.horizontalGradient(colors = rainbowStops)

    val rainbowBubbleBrush: Brush
        get() = Brush.linearGradient(colors = rainbowBubbleStops)

    val accentOrRainbowBrush: Brush
        get() = if (useRainbow) rainbowBubbleBrush else Brush.linearGradient(listOf(accent, accent))

    val borderOrRainbowBrush: Brush
        get() = if (useRainbow) rainbowHorizontalBrush else Brush.linearGradient(listOf(accent, accent))
}

private val FullRainbowStops = listOf(
    Color(0xFFEF4444), // Red
    Color(0xFFF59E0B), // Amber
    Color(0xFF10B981), // Emerald
    Color(0xFF2563EB), // Blue
    Color(0xFF8B5CF6), // Violet
    Color(0xFFEC4899), // Rose
)

// Darker high-contrast rainbow stops so white text stays crisp and readable (WCAG AA+)
private val HighContrastRainbowBubbleStops = listOf(
    Color(0xFFD92662), // Deep Rose-Red
    Color(0xFF9333EA), // Vivid Purple
    Color(0xFF2563EB), // Royal Blue
    Color(0xFF0D9488), // Rich Teal
)

// --bg-base: #090d18, --surface-glass: rgba(16, 22, 36, 0.64), --surface-border: rgba(255, 255, 255, 0.1)
private val RainbowPalette = ChatPalette(
    isDark = true,
    useRainbow = true,
    useAmbientMesh = true,
    background = Color(0xFF090D18),
    sheetSurface = Color(0xFF0D1322),
    subtleSurface = Color(0xA3101624),
    glassSurface = Color(0xA3101624),
    settingsHighlightSurface = Color(0xBF182038),
    divider = Color(0x1AFFFFFF),
    primaryInk = Color(0xFFF3F4F6),
    mutedInk = Color(0xFF9CA3AF),
    accent = Color(0xFFA78BFA),
    accentSecondary = Color(0xFF60A5FA),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFF87171),
    listening = Color(0xFFEF4444),
    rainbowStops = FullRainbowStops,
    rainbowBubbleStops = HighContrastRainbowBubbleStops,
)

private val DaylightPalette = ChatPalette(
    isDark = false,
    useRainbow = false,
    useAmbientMesh = false,
    background = Color(0xFFFFFFFF),
    sheetSurface = Color(0xFFFFFFFF),
    subtleSurface = Color(0xFFF4F5F7),
    glassSurface = Color(0xFFF4F5F7),
    settingsHighlightSurface = Color(0xFFEFF6FF),
    divider = Color(0xFFE5E7EB),
    primaryInk = Color(0xFF111827),
    mutedInk = Color(0xFF6B7280),
    accent = Color(0xFF2563EB),
    accentSecondary = Color(0xFF1D4ED8),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFB91C1C),
    listening = Color(0xFFDC2626),
    rainbowStops = FullRainbowStops,
    rainbowBubbleStops = HighContrastRainbowBubbleStops,
)

private val WarmPaperPalette = ChatPalette(
    isDark = false,
    useRainbow = false,
    useAmbientMesh = false,
    background = Color(0xFFFAF8F5),
    sheetSurface = Color(0xFFFAF8F5),
    subtleSurface = Color(0xFFF2EFE9),
    glassSurface = Color(0xFFF2EFE9),
    settingsHighlightSurface = Color(0xFFEBE5DA),
    divider = Color(0xFFE5E0D8),
    primaryInk = Color(0xFF1C1917),
    mutedInk = Color(0xFF78716C),
    accent = Color(0xFF2563EB),
    accentSecondary = Color(0xFF1D4ED8),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFB91C1C),
    listening = Color(0xFFDC2626),
    rainbowStops = FullRainbowStops,
    rainbowBubbleStops = HighContrastRainbowBubbleStops,
)

private val NightSlatePalette = ChatPalette(
    isDark = true,
    useRainbow = false,
    useAmbientMesh = true,
    background = Color(0xFF090D18),
    sheetSurface = Color(0xFF0D1322),
    subtleSurface = Color(0xA3101624),
    glassSurface = Color(0xA3101624),
    settingsHighlightSurface = Color(0xBF182038),
    divider = Color(0x1AFFFFFF),
    primaryInk = Color(0xFFF3F4F6),
    mutedInk = Color(0xFF9CA3AF),
    accent = Color(0xFF3B82F6),
    accentSecondary = Color(0xFF60A5FA),
    onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFF87171),
    listening = Color(0xFFEF4444),
    rainbowStops = FullRainbowStops,
    rainbowBubbleStops = HighContrastRainbowBubbleStops,
)

val LocalChatColors = staticCompositionLocalOf { RainbowPalette }

val OutfitFontFamily = FontFamily(
    Font(R.font.outfit, FontWeight.Normal),
    Font(R.font.outfit, FontWeight.Medium),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold),
)

val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold),
)

val JetBrainsMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold),
)

val AppTypography = Typography(
    titleMedium = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.1).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = OutfitFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = JetBrainsMonoFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

fun paletteFor(mode: AppThemeMode): ChatPalette = when (mode) {
    AppThemeMode.RAINBOW -> RainbowPalette
    AppThemeMode.DAYLIGHT -> DaylightPalette
    AppThemeMode.WARM_PAPER -> WarmPaperPalette
    AppThemeMode.NIGHT_SLATE -> NightSlatePalette
}

@Composable
fun UiAgentTheme(
    mode: AppThemeMode = AppThemeMode.RAINBOW,
    content: @Composable () -> Unit,
) {
    val palette = paletteFor(mode)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.primaryInk,
            surface = palette.background,
            onSurface = palette.primaryInk,
            surfaceVariant = palette.subtleSurface,
            onSurfaceVariant = palette.mutedInk,
            outline = palette.divider,
            error = palette.danger,
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.primaryInk,
            surface = palette.background,
            onSurface = palette.primaryInk,
            surfaceVariant = palette.subtleSurface,
            onSurfaceVariant = palette.mutedInk,
            outline = palette.divider,
            error = palette.danger,
        )
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !palette.isDark
            controller.isAppearanceLightNavigationBars = !palette.isDark
        }
    }

    CompositionLocalProvider(LocalChatColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

object ChatTheme {
    val colors: ChatPalette
        @Composable
        get() = LocalChatColors.current
}
