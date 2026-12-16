package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liuguang.player.ui.theme.LgHapticType
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.rememberLgHaptics

/**
 * 流光下拉刷新指示条（DESIGN.md §9 / §10）。
 * - 不用转圈，改为顶部一道“流光”光带：下拉越多（[pullProgress] 0f..1f）光带越亮越长；
 * - 刷新中（[isRefreshing]）光带在顶部来回流动，仅在可见且允许装饰动画时运行；
 * - 全程使用 drawBehind 绘制渐变 Brush，不新建 View，不触发重新布局；
 * - 拉满（pullProgress >= 1f）瞬间触发一次触感反馈。
 */
@Composable
fun LgLiuguangRefreshIndicator(
    pullProgress: Float,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    barHeight: Dp = 3.dp,
) {
    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val lifecycleStarted = rememberIsLifecycleStarted()
    val haptics = rememberLgHaptics()

    val clampedPull = pullProgress.coerceIn(0f, 1f)
    var hapticFired by remember { mutableStateOf(false) }
    LaunchedEffect(clampedPull, isRefreshing) {
        if (clampedPull >= 1f && !hapticFired && !isRefreshing) {
            hapticFired = true
            haptics.perform(LgHapticType.RefreshTrigger)
        } else if (clampedPull < 0.2f && !isRefreshing) {
            hapticFired = false
        }
    }

    val shouldAnimateSweep = isRefreshing && isVisible && motionEnabled && lifecycleStarted
    val sweepPhaseState = if (shouldAnimateSweep) {
        rememberLiuguangSweepPhase()
    } else {
        remember { mutableFloatStateOf(0.5f) }
    }

    val visibilityAlpha = when {
        isRefreshing -> 1f
        clampedPull <= 0.01f -> 0f
        else -> (0.25f + clampedPull * 0.75f).coerceIn(0f, 1f)
    }

    val gradientStops = remember(colors, visibilityAlpha) {
        listOf(
            Color.Transparent,
            colors.liuguangStart.copy(alpha = visibilityAlpha),
            colors.liuguangMid.copy(alpha = visibilityAlpha),
            colors.liuguangEnd.copy(alpha = visibilityAlpha),
            Color.Transparent,
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .drawBehind {
                if (visibilityAlpha <= 0f || size.width <= 0f || size.height <= 0f) return@drawBehind
                val sweepPhase = sweepPhaseState.value
                val bandWidth = if (isRefreshing) {
                    size.width * 0.65f
                } else {
                    size.width * (0.25f + clampedPull * 0.75f)
                }
                val startX = if (isRefreshing) {
                    (sweepPhase * (size.width + bandWidth)) - bandWidth
                } else {
                    (size.width - bandWidth) * 0.5f
                }
                val brush = Brush.horizontalGradient(
                    colors = gradientStops,
                    startX = startX,
                    endX = startX + bandWidth,
                )
                val corner = size.height * 0.5f
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset.Zero,
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(corner, corner),
                )
            },
    )
}

@Composable
private fun rememberLiuguangSweepPhase(): State<Float> {
    val transition = rememberInfiniteTransition(label = "lgLiuguangSweep")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "lgLiuguangSweepPhase",
    )
}

@Composable
internal fun LgLiuguangRefreshIndicatorPreview() {
    LgTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.s16),
        ) {
            LgLiuguangRefreshIndicator(pullProgress = 0.6f, isRefreshing = false)
            Spacer(modifier = Modifier.height(LgSpacing.s12))
            LgLiuguangRefreshIndicator(pullProgress = 1f, isRefreshing = true)
        }
    }
}
