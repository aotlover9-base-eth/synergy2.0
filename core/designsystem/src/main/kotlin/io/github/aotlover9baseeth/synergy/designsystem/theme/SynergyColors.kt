package io.github.aotlover9baseeth.synergy.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.math.max
import kotlin.math.min

enum class SynergyThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    AMOLED,
}

enum class SynergyColorSource {
    DYNAMIC,
    SYNERGY_PALETTE,
}

@Immutable
data class SynergySemanticColors(
    val anc: Color,
    val onAnc: Color,
    val normal: Color,
    val onNormal: Color,
    val transparency: Color,
    val onTransparency: Color,
    val adaptive: Color,
    val onAdaptive: Color,
    val warning: Color,
    val onWarning: Color,
)

val SynergyDarkColorScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFB9A6FF),
    onPrimary = Color(0xFF25106B),
    primaryContainer = Color(0xFF4B36B8),
    onPrimaryContainer = Color(0xFFEDE7FF),
    secondary = Color(0xFF7FE5C3),
    onSecondary = Color(0xFF00281E),
    secondaryContainer = Color(0xFF00513F),
    onSecondaryContainer = Color(0xFF9DF7D6),
    tertiary = Color(0xFFFFD08A),
    onTertiary = Color(0xFF2E1C00),
    tertiaryContainer = Color(0xFF634200),
    onTertiaryContainer = Color(0xFFFFDEA8),
    background = Color(0xFF111016),
    onBackground = Color(0xFFF2EEFA),
    surface = Color(0xFF111016),
    onSurface = Color(0xFFF2EEFA),
    surfaceVariant = Color(0xFF26232F),
    onSurfaceVariant = Color(0xFFB8B2C8),
    surfaceDim = Color(0xFF0D0C12),
    surfaceBright = Color(0xFF332F3E),
    surfaceContainerLowest = Color(0xFF0B0A0F),
    surfaceContainerLow = Color(0xFF17151E),
    surfaceContainer = Color(0xFF1C1A24),
    surfaceContainerHigh = Color(0xFF26232F),
    surfaceContainerHighest = Color(0xFF332F3E),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    outline = Color(0xFF8E879E),
    outlineVariant = Color(0xFF3D384B),
)

val SynergyLightColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF5843C8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6DFFF),
    onPrimaryContainer = Color(0xFF211066),
    secondary = Color(0xFF006B54),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFF9DF7D6),
    onSecondaryContainer = Color(0xFF002118),
    tertiary = Color(0xFF7D5700),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFDEA8),
    onTertiaryContainer = Color(0xFF271900),
    background = Color(0xFFFAF8FF),
    onBackground = Color(0xFF1A1726),
    surface = Color(0xFFFAF8FF),
    onSurface = Color(0xFF1A1726),
    surfaceVariant = Color(0xFFE9E2F5),
    onSurfaceVariant = Color(0xFF5D576E),
    surfaceDim = Color(0xFFDBD3EA),
    surfaceBright = Color(0xFFFAF8FF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F1FC),
    surfaceContainer = Color(0xFFF1ECF9),
    surfaceContainerHigh = Color(0xFFE9E2F5),
    surfaceContainerHighest = Color(0xFFDFD7EE),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    outline = Color(0xFF746E86),
    outlineVariant = Color(0xFFCEC7DC),
)

val SynergyAmoledColorScheme: ColorScheme = SynergyDarkColorScheme.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0A090F),
    surfaceContainer = Color(0xFF111016),
    surfaceContainerHigh = Color(0xFF1A1822),
    surfaceContainerHighest = Color(0xFF26232F),
)

fun semanticColorsFor(
    colorScheme: ColorScheme,
    isDark: Boolean,
    colorSource: SynergyColorSource,
): SynergySemanticColors = when (colorSource) {
    SynergyColorSource.SYNERGY_PALETTE -> if (isDark) {
        SynergySemanticColors(
            anc = Color(0xFFB9A6FF),
            onAnc = Color(0xFF25106B),
            normal = Color(0xFFFFD08A),
            onNormal = Color(0xFF2E1C00),
            transparency = Color(0xFF7FE5C3),
            onTransparency = Color(0xFF00281E),
            adaptive = Color(0xFF5CD6C0),
            onAdaptive = Color(0xFF002620),
            warning = Color(0xFFFFB74D),
            onWarning = Color(0xFF2E1B00),
        )
    } else {
        SynergySemanticColors(
            anc = Color(0xFF5843C8),
            onAnc = Color(0xFFFFFFFF),
            normal = Color(0xFF7D5700),
            onNormal = Color(0xFFFFFFFF),
            transparency = Color(0xFF006B54),
            onTransparency = Color(0xFFFFFFFF),
            adaptive = Color(0xFF006A60),
            onAdaptive = Color(0xFFFFFFFF),
            warning = Color(0xFF9E5100),
            onWarning = Color(0xFFFFFFFF),
        )
    }

    SynergyColorSource.DYNAMIC -> {
        val warning = if (isDark) Color(0xFFFFB74D) else Color(0xFF9E5100)
        val onWarning = if (isDark) Color(0xFF2E1B00) else Color(0xFFFFFFFF)
        SynergySemanticColors(
            anc = colorScheme.primary,
            onAnc = readableOnColor(colorScheme.primary, colorScheme.onPrimary),
            normal = colorScheme.tertiary,
            onNormal = readableOnColor(colorScheme.tertiary, colorScheme.onTertiary),
            transparency = colorScheme.secondary,
            onTransparency = readableOnColor(colorScheme.secondary, colorScheme.onSecondary),
            adaptive = colorScheme.secondaryContainer,
            onAdaptive = readableOnColor(
                colorScheme.secondaryContainer,
                colorScheme.onSecondaryContainer,
            ),
            warning = warning,
            onWarning = onWarning,
        )
    }
}

private fun readableOnColor(background: Color, preferred: Color): Color {
    if (contrastRatio(background, preferred) >= 4.5f) {
        return preferred
    }
    val darkCandidate = Color(0xFF111016)
    val lightCandidate = Color.White
    return if (contrastRatio(background, darkCandidate) >= contrastRatio(background, lightCandidate)) {
        darkCandidate
    } else {
        lightCandidate
    }
}

private fun contrastRatio(first: Color, second: Color): Float {
    val l1 = first.luminance()
    val l2 = second.luminance()
    val lighter = max(l1, l2)
    val darker = min(l1, l2)
    return (lighter + 0.05f) / (darker + 0.05f)
}

val LocalSynergySemanticColors = staticCompositionLocalOf {
    semanticColorsFor(
        colorScheme = SynergyDarkColorScheme,
        isDark = true,
        colorSource = SynergyColorSource.SYNERGY_PALETTE,
    )
}

val LocalReduceMotion = staticCompositionLocalOf { false }

val LocalHapticsEnabled = staticCompositionLocalOf { true }
