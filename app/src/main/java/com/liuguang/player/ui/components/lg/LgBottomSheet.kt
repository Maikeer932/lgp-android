package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.liuguang.player.R
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import kotlinx.coroutines.launch

// A drag may end inside the full-screen scrim. Only an unconsumed tap dismisses it.
@Composable
internal fun Modifier.dismissOnScrimTap(onDismiss: () -> Unit): Modifier {
    val action = rememberUpdatedState(onDismiss)
    return this
        .semantics { onClick(label = "关闭") { action.value(); true } }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (down.isConsumed) return@awaitEachGesture
                while (true) {
                    val change = awaitPointerEvent().changes.singleOrNull() ?: break
                    if (change.id != down.id || change.isConsumed ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                    ) break
                    if (!change.pressed) {
                        change.consume()
                        action.value()
                        break
                    }
                }
            }
        }
}

enum class LgSheetDetent {
    Half,
    Full,
}

/**
 * 居中玻璃弹出弹窗（0.5.9 由半屏底部弹层统一升级为居中自适应弹窗，解决横竖屏设置项截断/弹出不全问题）。
 * - 高度自适应包裹内容，上限 86% 屏高，超出由内部滚动容器完整滚动；
 * - 宽度在竖屏自适应边距、横屏居中限宽（320–460dp）；
 * - 保留原有参数签名以零改动兼容全部设置页与播放页调用点。
 */
@Composable
fun LgBottomSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    initialDetent: LgSheetDetent = LgSheetDetent.Half,
    allowFullExpand: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!visible) return

    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val scope = rememberCoroutineScope()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.setWindowAnimations(0)
            dialogWindow?.setDimAmount(0f)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscape = maxWidth > maxHeight
            val dialogWidth = if (isLandscape) {
                (maxWidth * 0.62f).coerceIn(320.dp, 460.dp)
            } else {
                (maxWidth - 36.dp).coerceAtLeast(280.dp).coerceAtMost(460.dp)
            }
            val dialogMaxHeight = (maxHeight * 0.86f).coerceAtLeast(220.dp)

            var dismissing by remember { mutableStateOf(false) }
            val progress = remember { Animatable(if (motionEnabled) 0f else 1f) }

            LaunchedEffect(Unit) {
                if (motionEnabled) {
                    progress.animateTo(1f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
                } else {
                    progress.snapTo(1f)
                }
            }

            fun dismissWithAnimation() {
                if (dismissing) return
                dismissing = true
                scope.launch {
                    if (motionEnabled) {
                        progress.animateTo(0f, tween(durationMillis = 120, easing = FastOutSlowInEasing))
                    }
                    onDismiss()
                }
            }

            // 遮罩层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = progress.value }
                    .background(colors.modalScrim)
                    .dismissOnScrimTap(::dismissWithAnimation),
            )

            // 居中深玻璃弹窗卡片
            val dialogShape = RoundedCornerShape(24.dp)
            val cardScale = 0.94f + 0.06f * progress.value
            Column(
                modifier = modifier
                    .align(Alignment.Center)
                    .width(dialogWidth)
                    .wrapContentHeight()
                    .heightIn(max = dialogMaxHeight)
                    .graphicsLayer {
                        alpha = progress.value
                        scaleX = cardScale
                        scaleY = cardScale
                    }
                    .clip(dialogShape)
                    .background(Color(0xF51A1C22))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), dialogShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(top = LgSpacing.s16, bottom = LgSpacing.s12),
            ) {
                if (!title.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = LgSpacing.pageHorizontal, end = LgSpacing.s12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = title,
                            style = LgTheme.type.title3,
                            color = colors.label,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .clickable(onClick = ::dismissWithAnimation),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_close),
                                contentDescription = "关闭",
                                tint = colors.label2,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(LgSpacing.s12))
                }

                content()
            }
        }
    }
}

@Composable
internal fun LgBottomSheetPreview() {
    LgTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(LgTheme.colors.bgElevated)
                .padding(LgSpacing.pageHorizontal),
        ) {
            Text(text = "字幕与音轨", style = LgTheme.type.title3, color = LgTheme.colors.label)
            Spacer(modifier = Modifier.height(LgSpacing.s12))
            Text(text = "简体中文（内置）", style = LgTheme.type.body, color = LgTheme.colors.label2)
        }
    }
}
