package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled

/**
 * 统一的按下回弹交互修饰符（仅 graphicsLayer）。
 */
fun Modifier.lgPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 0.96f,
    pressedAlpha: Float = 0.92f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val motionEnabled = rememberDecorativeMotionEnabled()
    val targetScale = if (enabled && pressed) pressedScale else 1f
    val targetAlpha = if (enabled && pressed) pressedAlpha else 1f

    val scaleState = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (motionEnabled) LgMotion.springSnappy() else LgMotion.fadeFast(),
        label = "lgPressScale",
    )
    val alphaState = animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = LgMotion.fadeFast(),
        label = "lgPressAlpha",
    )

    graphicsLayer {
        val currentScale = if (motionEnabled) scaleState.value else targetScale
        scaleX = currentScale
        scaleY = currentScale
        this.alpha = if (motionEnabled) alphaState.value else targetAlpha
    }
}

/**
 * 0.2.2 液态玻璃按钮按下微涨（scale 1.04 + 松手弹簧回弹，仅 graphicsLayer）。
 */
fun Modifier.lgLiquidPressScale(
    interactionSource: MutableInteractionSource,
    enabled: Boolean = true,
    pressedScale: Float = 1.04f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val motionEnabled = rememberDecorativeMotionEnabled()
    val targetScale = if (enabled && pressed) pressedScale else 1f

    val scaleState = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (motionEnabled) LgMotion.springBouncy() else LgMotion.fadeFast(),
        label = "lgLiquidPressScale",
    )

    graphicsLayer {
        val s = if (motionEnabled) scaleState.value else targetScale
        scaleX = s
        scaleY = s
    }
}

/**
 * 主液态玻璃按钮（0.5.0 参考 liquid_glass_widgets GlassButton）：白 16% 玻璃底 + 120° 方向光边 + 触点辉光 + 1.05 拉伸回弹。
 */
@Composable
fun LgPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(26.dp),
    leadingIcon: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    val contentColor = if (enabled) Color.White else colors.label3

    Row(
        modifier = modifier
            .height(52.dp)
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = shape,
                enabled = enabled,
                fillColor = LgLiquidGlassDefaults.ProminentFill,
                rimIntensity = 1.1f,
            )
            .padding(horizontal = LgSpacing.s20),
        horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            leadingIcon()
        }
        Text(
            text = text,
            style = LgTheme.type.headline.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * 次液态玻璃按钮：白 8% 通透玻璃 + 方向光边 + 触点辉光 + 拉伸回弹。
 */
@Composable
fun LgSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RoundedCornerShape(26.dp),
    leadingIcon: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    val contentColor = if (enabled) colors.label.copy(alpha = 0.90f) else colors.label3

    Row(
        modifier = modifier
            .height(52.dp)
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = shape,
                enabled = enabled,
                fillColor = LgLiquidGlassDefaults.ClearFill,
            )
            .padding(horizontal = LgSpacing.s20),
        horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            leadingIcon()
        }
        Text(
            text = text,
            style = LgTheme.type.headline,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/**
 * 文字按钮（0.5.0 起为 iOS 26 式小号液态玻璃胶囊）：36dp 高，accentBlue / 危险红字，触控区 ≥ 44dp。
 */
@Composable
fun LgTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
) {
    val colors = LgTheme.colors
    val contentColor = when {
        !enabled -> colors.label3
        destructive -> colors.danger
        else -> colors.accentBlue
    }

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = LgSpacing.minTouchTarget, minHeight = LgSpacing.minTouchTarget),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(36.dp)
                .lgLiquidGlassButton(
                    onClick = onClick,
                    shape = LgTheme.shapes.full,
                    enabled = enabled,
                    fillColor = LgLiquidGlassDefaults.ClearFill,
                )
                .padding(horizontal = LgSpacing.s12),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = LgTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}
