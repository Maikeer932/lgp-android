package com.liuguang.player.ui.components.lg

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.liuguang.player.ui.theme.LgHapticType
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.rememberLgHaptics

private val SwitchTrackWidth = 51.dp
private val SwitchTrackHeight = 31.dp
private val SwitchThumbSize = 27.dp
private val SwitchTrackPadding = 2.dp

/**
 * iOS 样式开关（DESIGN.md §6.5 / §8 / §9）。
 * - 轨道 51x31dp，开启为 tint，关闭为 fill；
 * - 白色圆形拇指带轻阴影，仅通过 graphicsLayer.translationX 做弹簧位移动画；
 * - 切换时触发系统触感反馈。
 */
@Composable
fun LgSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val haptics = rememberLgHaptics()
    val interactionSource = remember { MutableInteractionSource() }

    val travelPx = with(LocalDensity.current) {
        (SwitchTrackWidth - SwitchThumbSize - SwitchTrackPadding * 2).toPx()
    }
    val targetFraction = if (checked) 1f else 0f
    val targetTrackColor = if (checked) colors.tint else colors.fill
    val thumbFractionState = animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = LgMotion.springSnappy(),
        label = "lgSwitchThumb",
    )
    val trackColorState = animateColorAsState(
        targetValue = targetTrackColor,
        animationSpec = LgMotion.fadeFast(),
        label = "lgSwitchTrack",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = SwitchTrackWidth, minHeight = LgSpacing.minTouchTarget)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onClick = {
                    haptics.perform(LgHapticType.Toggle)
                    onCheckedChange(!checked)
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = SwitchTrackWidth, height = SwitchTrackHeight)
                .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                .clip(LgTheme.shapes.full)
                .drawBehind {
                    val corner = size.height * 0.5f
                    drawRoundRect(
                        color = if (motionEnabled) trackColorState.value else targetTrackColor,
                        cornerRadius = CornerRadius(corner, corner),
                    )
                }
                .padding(SwitchTrackPadding),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(SwitchThumbSize)
                    .graphicsLayer {
                        val effectiveFraction = if (motionEnabled) thumbFractionState.value else targetFraction
                        translationX = effectiveFraction * travelPx
                        // 水滴横向拉伸形变：行进中段最扁长，到位后回弹为正圆
                        val midStretch = if (motionEnabled) {
                            (1f - kotlin.math.abs(effectiveFraction - 0.5f) * 2f).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        scaleX = 1f + midStretch * 0.24f
                        scaleY = 1f - midStretch * 0.10f
                    }
                    .shadow(elevation = 2.dp, shape = LgTheme.shapes.full, clip = false)
                    .clip(LgTheme.shapes.full)
                    .background(colors.label),
            )
        }
    }
}

@Composable
internal fun LgSwitchPreview() {
    LgTheme {
        Row(
            modifier = Modifier
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LgSwitch(checked = false, onCheckedChange = {})
            Spacer(modifier = Modifier.width(LgSpacing.s16))
            LgSwitch(checked = true, onCheckedChange = {})
        }
    }
}
