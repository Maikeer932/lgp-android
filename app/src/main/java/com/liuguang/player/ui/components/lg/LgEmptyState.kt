package com.liuguang.player.ui.components.lg

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.liuguang.player.R
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled

/**
 * 空状态组件（DESIGN.md §6.11 / §9 / §10）。
 * - 居中简约矢量插画 + title3 标题 + 可选说明 + 行动按钮；
 * - 插画漂浮动画仅在 [isVisible] 为 true、页面处于 STARTED 以上生命周期、且允许装饰动画时运行，
 *   页面离开或进后台立即停止。
 */
@Composable
fun LgEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    @DrawableRes illustrationRes: Int = R.drawable.ic_lg_empty_film,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    isVisible: Boolean = true,
) {
    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val lifecycleStarted = rememberIsLifecycleStarted()
    val runFloatAnimation = isVisible && motionEnabled && lifecycleStarted
    val floatOffsetPxState = if (runFloatAnimation) {
        rememberFloatingOffsetPx()
    } else {
        remember { mutableFloatStateOf(0f) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LgSpacing.s32, vertical = LgSpacing.s32),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(id = illustrationRes),
            contentDescription = null,
            tint = colors.label2,
            modifier = Modifier
                .size(64.dp)
                .graphicsLayer {
                    translationY = floatOffsetPxState.value
                },
        )
        Spacer(modifier = Modifier.height(LgSpacing.s16))
        Text(
            text = title,
            style = LgTheme.type.title3,
            color = colors.label,
            textAlign = TextAlign.Center,
        )
        if (!description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(LgSpacing.s8))
            Text(
                text = description,
                style = LgTheme.type.footnote,
                color = colors.label2,
                textAlign = TextAlign.Center,
            )
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(modifier = Modifier.height(LgSpacing.s20))
            LgSecondaryButton(text = actionLabel, onClick = onAction)
        }
    }
}

@Composable
private fun rememberFloatingOffsetPx(): State<Float> {
    val amplitudePx = with(LocalDensity.current) { 4.dp.toPx() }
    val transition = rememberInfiniteTransition(label = "lgEmptyFloat")
    return transition.animateFloat(
        initialValue = -amplitudePx,
        targetValue = amplitudePx,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "lgEmptyFloatY",
    )
}

@Composable
internal fun rememberIsLifecycleStarted(): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    var started by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> started = true
                Lifecycle.Event.ON_STOP -> started = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return started
}

@Composable
internal fun LgEmptyStatePreview() {
    LgTheme {
        LgEmptyState(
            title = "还没有最近观看记录",
            description = "去首页挑一部片子，播放后会自动同步到这里",
            actionLabel = "去看看",
            onAction = {},
            modifier = Modifier.background(LgTheme.colors.bg),
        )
    }
}
