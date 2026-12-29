package io.github.aotlover9baseeth.synergy.designsystem.theme

import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode

object SynergyMotion {
    const val RADAR_SWEEP_DURATION_MS: Int = 2400
    const val PENDING_PULSE_DURATION_MS: Int = 1100
    const val CONNECT_BURST_DURATION_MS: Int = 420

    @Composable
    fun isReducedMotion(): Boolean {
        if (LocalReduceMotion.current) return true
        if (LocalInspectionMode.current) return false
        val context = LocalContext.current
        return remember(context) {
            runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f,
                ) == 0f
            }.getOrDefault(false)
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun <T> spatialDefault(): FiniteAnimationSpec<T> =
        if (isReducedMotion()) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun <T> spatialFast(): FiniteAnimationSpec<T> =
        if (isReducedMotion()) snap() else MaterialTheme.motionScheme.fastSpatialSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun <T> spatialSlow(): FiniteAnimationSpec<T> =
        if (isReducedMotion()) snap() else MaterialTheme.motionScheme.slowSpatialSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun <T> effectsDefault(): FiniteAnimationSpec<T> =
        if (isReducedMotion()) snap() else MaterialTheme.motionScheme.defaultEffectsSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun <T> effectsFast(): FiniteAnimationSpec<T> =
        if (isReducedMotion()) snap() else MaterialTheme.motionScheme.fastEffectsSpec()

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    fun <T> effectsSlow(): FiniteAnimationSpec<T> =
        if (isReducedMotion()) snap() else MaterialTheme.motionScheme.slowEffectsSpec()

    fun ringPulseSpec(): InfiniteRepeatableSpec<Float> = infiniteRepeatable(
        animation = tween(
            durationMillis = RADAR_SWEEP_DURATION_MS,
            easing = LinearEasing,
        ),
        repeatMode = RepeatMode.Restart,
    )
}
