package io.github.aotlover9baseeth.synergy.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SynergyTokensTest {

    @Test
    fun `spacing tokens adhere to 4dp grid and minimum touch target`() {
        val gridTokens = listOf(
            SynergySpacing.xxs,
            SynergySpacing.xs,
            SynergySpacing.sm,
            SynergySpacing.md,
            SynergySpacing.lg,
            SynergySpacing.xl,
            SynergySpacing.screenMargin,
            SynergySpacing.minTouchTarget,
        )

        gridTokens.forEach { token ->
            assertTrue("Expected positive spacing for $token", token.value > 0f)
            assertEquals("Expected $token to align with 4dp grid", 0f, token.value % 4f, 0.0001f)
        }

        assertTrue(SynergySpacing.xxs < SynergySpacing.xs)
        assertTrue(SynergySpacing.xs < SynergySpacing.sm)
        assertTrue(SynergySpacing.sm < SynergySpacing.md)
        assertTrue(SynergySpacing.md < SynergySpacing.lg)
        assertTrue(SynergySpacing.lg < SynergySpacing.xl)
        assertEquals(48.dp, SynergySpacing.minTouchTarget)
        assertEquals(20.dp, SynergySpacing.screenMargin)
    }

    @Test
    fun `radii and shape tokens match specification`() {
        assertEquals(12.dp, SynergyRadii.sm)
        assertEquals(20.dp, SynergyRadii.segmentSelected)
        assertEquals(28.dp, SynergyRadii.cardLg)
        assertEquals(28.dp, SynergyRadii.pillAnimated)
        assertTrue(SynergyRadii.pillAnimated > SynergyRadii.segmentSelected)
        assertTrue(SynergyRadii.pillAnimated < SynergyRadii.pill)
        assertEquals(32.dp, SynergyRadii.cardXl)
        assertEquals(36.dp, SynergyRadii.hero)
        assertEquals(9999.dp, SynergyRadii.pill)

        val density = Density(1f)
        val size = Size(1000f, 1000f)
        assertEquals(8f, (SynergyShapes.extraSmall as RoundedCornerShape).topStart.toPx(size, density), 0.01f)
        assertEquals(12f, (SynergyShapes.small as RoundedCornerShape).topStart.toPx(size, density), 0.01f)
        assertEquals(20f, (SynergyShapes.medium as RoundedCornerShape).topStart.toPx(size, density), 0.01f)
        assertEquals(28f, (SynergyShapes.large as RoundedCornerShape).topStart.toPx(size, density), 0.01f)
        assertEquals(32f, (SynergyShapes.extraLarge as RoundedCornerShape).topStart.toPx(size, density), 0.01f)
    }

    @Test
    fun `theme mode and color source enums expose all expected entries`() {
        assertEquals(
            listOf(
                SynergyThemeMode.SYSTEM,
                SynergyThemeMode.LIGHT,
                SynergyThemeMode.DARK,
                SynergyThemeMode.AMOLED,
            ),
            SynergyThemeMode.entries,
        )
        assertEquals(
            listOf(
                SynergyColorSource.DYNAMIC,
                SynergyColorSource.SYNERGY_PALETTE,
            ),
            SynergyColorSource.entries,
        )
    }

    @Test
    fun `semanticColorsFor produces distinct non-unspecified accents for synergy palette`() {
        listOf(
            SynergyDarkColorScheme to true,
            SynergyLightColorScheme to false,
            SynergyAmoledColorScheme to true,
        ).forEach { (scheme, isDark) ->
            val semantic = semanticColorsFor(
                colorScheme = scheme,
                isDark = isDark,
                colorSource = SynergyColorSource.SYNERGY_PALETTE,
            )
            assertValidSemanticColors(semantic)
        }
    }

    @Test
    fun `semanticColorsFor derives distinct readable accents for dynamic schemes`() {
        val dynamicDark = darkColorScheme(
            primary = Color(0xFFA8C7FA),
            onPrimary = Color(0xFF062E6F),
            secondary = Color(0xFF81C995),
            onSecondary = Color(0xFF073B1A),
            secondaryContainer = Color(0xFF1F5230),
            onSecondaryContainer = Color(0xFFC4EED0),
            tertiary = Color(0xFFFDE293),
            onTertiary = Color(0xFF3F2E00),
        )
        val dynamicLight = lightColorScheme(
            primary = Color(0xFF1A73E8),
            onPrimary = Color(0xFFFFFFFF),
            secondary = Color(0xFF1E8E3E),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFC4EED0),
            onSecondaryContainer = Color(0xFF072711),
            tertiary = Color(0xFFB06000),
            onTertiary = Color(0xFFFFFFFF),
        )

        val darkSemantic = semanticColorsFor(dynamicDark, isDark = true, colorSource = SynergyColorSource.DYNAMIC)
        val lightSemantic = semanticColorsFor(dynamicLight, isDark = false, colorSource = SynergyColorSource.DYNAMIC)

        assertValidSemanticColors(darkSemantic)
        assertValidSemanticColors(lightSemantic)
        assertEquals(dynamicDark.primary, darkSemantic.anc)
        assertEquals(dynamicDark.tertiary, darkSemantic.normal)
        assertEquals(dynamicDark.secondary, darkSemantic.transparency)
        assertEquals(dynamicDark.secondaryContainer, darkSemantic.adaptive)
    }

    @Test
    fun `amoled color scheme uses pure black surface and background`() {
        assertEquals(Color.Black, SynergyAmoledColorScheme.surface)
        assertEquals(Color.Black, SynergyAmoledColorScheme.background)
        assertEquals(Color(0xFF111016), SynergyAmoledColorScheme.surfaceContainer)
        assertEquals(Color(0xFF1A1822), SynergyAmoledColorScheme.surfaceContainerHigh)
        assertEquals(Color(0xFF26232F), SynergyAmoledColorScheme.surfaceContainerHighest)
    }

    private fun assertValidSemanticColors(semantic: SynergySemanticColors) {
        val allColors = listOf(
            semantic.anc,
            semantic.onAnc,
            semantic.normal,
            semantic.onNormal,
            semantic.transparency,
            semantic.onTransparency,
            semantic.adaptive,
            semantic.onAdaptive,
            semantic.warning,
            semantic.onWarning,
        )
        allColors.forEach { color ->
            assertNotEquals(Color.Unspecified, color)
        }

        val modeAccents = setOf(
            semantic.anc,
            semantic.normal,
            semantic.transparency,
            semantic.adaptive,
        )
        assertEquals("Expected 4 distinct noise mode accents", 4, modeAccents.size)

        assertTrue(contrastRatio(semantic.anc, semantic.onAnc) >= 4.5f)
        assertTrue(contrastRatio(semantic.normal, semantic.onNormal) >= 4.5f)
        assertTrue(contrastRatio(semantic.transparency, semantic.onTransparency) >= 4.5f)
        assertTrue(contrastRatio(semantic.adaptive, semantic.onAdaptive) >= 4.5f)
        assertTrue(contrastRatio(semantic.warning, semantic.onWarning) >= 4.5f)
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val l1 = first.luminance()
        val l2 = second.luminance()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
