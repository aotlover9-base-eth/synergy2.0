package io.github.aotlover9baseeth.synergy.designsystem.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SynergyTheme(
    themeMode: SynergyThemeMode = SynergyThemeMode.SYSTEM,
    colorSource: SynergyColorSource = SynergyColorSource.DYNAMIC,
    reduceMotion: Boolean = false,
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        SynergyThemeMode.SYSTEM -> isSystemInDarkTheme()
        SynergyThemeMode.LIGHT -> false
        SynergyThemeMode.DARK -> true
        SynergyThemeMode.AMOLED -> true
    }

    val context = LocalContext.current
    val useDynamic = colorSource == SynergyColorSource.DYNAMIC &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val colorScheme: ColorScheme = remember(context, isDark, themeMode, useDynamic) {
        val baseScheme: ColorScheme = when {
            useDynamic && isDark -> dynamicDarkColorScheme(context)
            useDynamic && !isDark -> dynamicLightColorScheme(context)
            isDark -> SynergyDarkColorScheme
            else -> SynergyLightColorScheme
        }

        if (themeMode == SynergyThemeMode.AMOLED) {
            baseScheme.copy(
                background = Color.Black,
                surface = Color.Black,
                surfaceDim = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerLow = Color(0xFF0A090F),
                surfaceContainer = Color(0xFF111016),
                surfaceContainerHigh = Color(0xFF1A1822),
                surfaceContainerHighest = Color(0xFF26232F),
            )
        } else {
            baseScheme
        }
    }

    val semanticColors = remember(colorScheme, isDark, colorSource) {
        semanticColorsFor(
            colorScheme = colorScheme,
            isDark = isDark,
            colorSource = colorSource,
        )
    }

    val expressiveMotionScheme = remember { MotionScheme.expressive() }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        shapes = SynergyShapes,
        typography = SynergyTypography,
        motionScheme = expressiveMotionScheme,
    ) {
        CompositionLocalProvider(
            LocalSynergySemanticColors provides semanticColors,
            LocalReduceMotion provides reduceMotion,
            LocalHapticsEnabled provides hapticsEnabled,
            content = content,
        )
    }
}

object SynergyTheme {
    val semanticColors: SynergySemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalSynergySemanticColors.current

    val spacing: SynergySpacing
        @Composable
        @ReadOnlyComposable
        get() = SynergySpacing

    val radii: SynergyRadii
        @Composable
        @ReadOnlyComposable
        get() = SynergyRadii

    val textStyles: SynergyTextStyles
        @Composable
        @ReadOnlyComposable
        get() = SynergyTextStyles

    val hapticsEnabled: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalHapticsEnabled.current
}
