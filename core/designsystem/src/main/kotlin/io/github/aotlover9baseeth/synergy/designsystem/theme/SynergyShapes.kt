package io.github.aotlover9baseeth.synergy.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.Shapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

object SynergyRadii {
    val zero: Dp = 0.dp
    val sm: Dp = 12.dp
    val segmentSelected: Dp = 20.dp
    val cardLg: Dp = 28.dp
    val pillAnimated: Dp = 28.dp
    val cardXl: Dp = 32.dp
    val hero: Dp = 36.dp
    val pill: Dp = 9999.dp
}

val SynergyShapes: Shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(SynergyRadii.sm),
    medium = RoundedCornerShape(SynergyRadii.segmentSelected),
    large = RoundedCornerShape(SynergyRadii.cardLg),
    extraLarge = RoundedCornerShape(SynergyRadii.cardXl),
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun cookieBackdropShape(): Shape = remember { MaterialShapes.Cookie12Sided.toShape() }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun sunnyBurstShape(): Shape = remember { MaterialShapes.Sunny.toShape() }
