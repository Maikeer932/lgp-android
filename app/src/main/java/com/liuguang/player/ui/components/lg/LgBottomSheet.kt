package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import kotlinx.coroutines.launch

enum class LgSheetDetent {
    Half,
    Full,
}

/**
 * 底部弹层（DESIGN.md §6.7 / §8 / §10）。
 * - 顶部 36x5dp 拖动条、圆角 r.l（22dp）；
 * - 支持两档高度（一半 / 全屏）与跟手下拉关闭；
 * - 拖动与出入仅改 graphicsLayer.translationY / alpha，不依赖实验性 ModalBottomSheet。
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
        // 0.3.8 禁用系统 Dialog 默认窗口入场/暗幕动画，避免与 Compose 丝滑滑出动画叠影冲突造成停滞感
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            dialogWindow?.setWindowAnimations(0)
            dialogWindow?.setDimAmount(0f)
        }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val sheetHeightDp = maxHeight * 0.92f
            val sheetHeightPx = with(density) { sheetHeightDp.toPx().coerceAtLeast(1f) }
            val halfOffsetPx = sheetHeightPx * 0.45f
            val fullOffsetPx = 0f

            var detent by remember(initialDetent) { mutableStateOf(initialDetent) }
            var dismissing by remember { mutableStateOf(false) }
            val targetOffsetPx = if (detent == LgSheetDetent.Full && allowFullExpand) {
                fullOffsetPx
            } else {
                halfOffsetPx
            }

            val enterSpring = remember {
                spring<Float>(
                    dampingRatio = 0.92f,
                    stiffness = 900f,
                    visibilityThreshold = 1f,
                )
            }
            val exitTween = remember {
                tween<Float>(
                    durationMillis = 175,
                    easing = FastOutSlowInEasing,
                )
            }

            val offsetY = remember { Animatable(if (motionEnabled) sheetHeightPx else targetOffsetPx) }
            val scrimAlpha = remember { Animatable(if (motionEnabled) 0f else 1f) }

            LaunchedEffect(Unit) {
                if (motionEnabled) {
                    launch { scrimAlpha.animateTo(1f, tween(160, easing = FastOutSlowInEasing)) }
                    offsetY.animateTo(targetOffsetPx, enterSpring)
                } else {
                    scrimAlpha.snapTo(1f)
                    offsetY.snapTo(targetOffsetPx)
                }
            }

            fun dismissWithAnimation() {
                if (dismissing) return
                dismissing = true
                scope.launch {
                    if (motionEnabled) {
                        launch { scrimAlpha.animateTo(0f, tween(140, easing = FastOutSlowInEasing)) }
                        offsetY.animateTo(sheetHeightPx, exitTween)
                    }
                    onDismiss()
                }
            }

            // 遮罩层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = scrimAlpha.value }
                    .background(colors.modalScrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = ::dismissWithAnimation,
                    ),
            )

            // 弹层主体（0.3.8 使用轻量哑光深玻璃底，避免 32dp 实时高斯模糊在滑动期间掉帧停滞）
            val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            Column(
                modifier = modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(sheetHeightDp)
                    .graphicsLayer {
                        translationY = offsetY.value.coerceAtLeast(0f)
                    }
                    .clip(sheetShape)
                    .background(Color(0xF51A1C22))
                    .border(1.dp, Color.White.copy(alpha = 0.12f), sheetShape)
                    .draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { delta ->
                            scope.launch {
                                val next = (offsetY.value + delta).coerceIn(fullOffsetPx, sheetHeightPx)
                                offsetY.snapTo(next)
                            }
                        },
                        onDragStopped = { velocity ->
                            scope.launch {
                                val current = offsetY.value
                                val dismissThreshold = halfOffsetPx + (sheetHeightPx - halfOffsetPx) * 0.30f
                                when {
                                    velocity > 900f || current > dismissThreshold -> {
                                        dismissWithAnimation()
                                    }
                                    allowFullExpand && (velocity < -800f || current < halfOffsetPx * 0.55f) -> {
                                        detent = LgSheetDetent.Full
                                        offsetY.animateTo(fullOffsetPx, enterSpring)
                                    }
                                    else -> {
                                        detent = LgSheetDetent.Half
                                        offsetY.animateTo(halfOffsetPx, enterSpring)
                                    }
                                }
                            }
                        },
                    )
                    .navigationBarsPadding(),
            ) {
                // 顶部拖动条
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = LgSpacing.s8, bottom = LgSpacing.s12),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = LgSpacing.sheetHandleWidth, height = LgSpacing.sheetHandleHeight)
                            .clip(LgTheme.shapes.full)
                            .background(colors.fill),
                    )
                }

                if (!title.isNullOrBlank()) {
                    Text(
                        text = title,
                        style = LgTheme.type.title3,
                        color = colors.label,
                        modifier = Modifier.padding(
                            horizontal = LgSpacing.pageHorizontal,
                            vertical = LgSpacing.s4,
                        ),
                    )
                    Spacer(modifier = Modifier.height(LgSpacing.s8))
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
                .clip(LgTheme.shapes.sheetTop)
                .background(LgTheme.colors.bgElevated)
                .padding(LgSpacing.pageHorizontal),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = LgSpacing.s8),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = LgSpacing.sheetHandleWidth, height = LgSpacing.sheetHandleHeight)
                        .clip(LgTheme.shapes.full)
                        .background(LgTheme.colors.fill),
                )
            }
            Text(text = "字幕与音轨", style = LgTheme.type.title3, color = LgTheme.colors.label)
            Spacer(modifier = Modifier.height(LgSpacing.s12))
            Text(text = "简体中文（内置）", style = LgTheme.type.body, color = LgTheme.colors.label2)
        }
    }
}
