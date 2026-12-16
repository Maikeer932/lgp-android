package com.liuguang.player.ui.components.lg

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.IntOffset
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.tabularNums

/**
 * 数字滚动方向：变大向上（Up），变小向下（Down），不变则不滚动（None）。
 */
enum class LgRollingDirection {
    Up,
    Down,
    None,
    ;

    companion object {
        fun between(previous: Long, current: Long): LgRollingDirection = when {
            current > previous -> Up
            current < previous -> Down
            else -> None
        }

        fun between(previous: Double, current: Double): LgRollingDirection = when {
            current > previous -> Up
            current < previous -> Down
            else -> None
        }
    }
}

private class PreviousValueHolder<T>(var value: T)

/**
 * 数字滚动文本组件（DESIGN.md §2 / §8 / §9）。
 * - 强制使用等宽数字（tnum），避免变化时左右跳动；
 * - 变大时向上滚动，变小时向下滚动（AnimatedContent + 竖向位移 + springBouncy）；
 * - 装饰动画关闭时直接切换，无动画。
 */
@Composable
fun LgRollingNumberText(
    value: Long,
    modifier: Modifier = Modifier,
    format: (Long) -> String = { it.toString() },
    style: TextStyle = LgTheme.type.headline,
    color: Color = LgTheme.colors.label,
) {
    val motionEnabled = rememberDecorativeMotionEnabled()
    val previousHolder = remember { PreviousValueHolder(value) }
    val direction = LgRollingDirection.between(previousHolder.value, value)

    SideEffect {
        previousHolder.value = value
    }

    val tabularStyle = style.tabularNums()

    if (!motionEnabled || direction == LgRollingDirection.None) {
        Text(
            text = format(value),
            style = tabularStyle,
            color = color,
            maxLines = 1,
            modifier = modifier,
        )
        return
    }

    val enterSign = if (direction == LgRollingDirection.Up) 1 else -1
    val exitSign = -enterSign

    AnimatedContent(
        targetState = value,
        modifier = modifier,
        transitionSpec = {
            (slideInVertically(
                animationSpec = LgMotion.springBouncy<IntOffset>(),
                initialOffsetY = { fullHeight -> enterSign * fullHeight },
            ) + fadeIn(animationSpec = LgMotion.fadeFast()))
                .togetherWith(
                    slideOutVertically(
                        animationSpec = LgMotion.springBouncy<IntOffset>(),
                        targetOffsetY = { fullHeight -> exitSign * fullHeight },
                    ) + fadeOut(animationSpec = LgMotion.fadeFast()),
                )
        },
        label = "lgRollingNumber",
    ) { target ->
        Text(
            text = format(target),
            style = tabularStyle,
            color = color,
            maxLines = 1,
        )
    }
}

@Composable
internal fun LgRollingNumberTextPreview() {
    LgTheme {
        Row(
            modifier = Modifier
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.s16),
            horizontalArrangement = Arrangement.spacedBy(LgSpacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LgRollingNumberText(value = 12L, format = { "${it}人在线" })
            LgRollingNumberText(value = 2L, format = { "${it}倍速" }, color = LgTheme.colors.tint)
        }
    }
}
