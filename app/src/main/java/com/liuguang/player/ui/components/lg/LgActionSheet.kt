package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import kotlinx.coroutines.launch

@Immutable
data class LgActionSheetItem(
    val label: String,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 仿 iOS 底部操作表（DESIGN.md §6.8）。
 * 危险项使用 danger 色，底部单独一块“取消”。
 */
@Composable
fun LgActionSheet(
    visible: Boolean,
    actions: List<LgActionSheetItem>,
    onDismiss: () -> Unit,
    title: String? = null,
    message: String? = null,
    cancelLabel: String = "取消",
) {
    if (!visible) return

    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val slideStartPx = with(LocalDensity.current) { 180.dp.toPx() }
    val translateY = remember { Animatable(if (motionEnabled) slideStartPx else 0f) }
    val alphaAnim = remember { Animatable(if (motionEnabled) 0f else 1f) }

    LaunchedEffect(Unit) {
        if (motionEnabled) {
            launch { alphaAnim.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) }
            translateY.animateTo(
                0f,
                spring(dampingRatio = 0.92f, stiffness = 900f, visibilityThreshold = 1f),
            )
        } else {
            alphaAnim.snapTo(1f)
            translateY.snapTo(0f)
        }
    }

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
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = alphaAnim.value }
                    .background(colors.modalScrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    ),
            )

            LgActionSheetContent(
                title = title,
                message = message,
                actions = actions,
                cancelLabel = cancelLabel,
                onDismiss = onDismiss,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = LgSpacing.s12, vertical = LgSpacing.s12)
                    .graphicsLayer {
                        translationY = translateY.value
                        alpha = alphaAnim.value
                    },
            )
        }
    }
}

@Composable
private fun LgActionSheetContent(
    title: String?,
    message: String?,
    actions: List<LgActionSheetItem>,
    cancelLabel: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val hairline = LgSpacing.hairline()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LgSpacing.s8),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(LgTheme.shapes.m)
                .background(colors.bgElevated),
        ) {
            if (!title.isNullOrBlank() || !message.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!title.isNullOrBlank()) {
                        Text(
                            text = title,
                            style = LgTheme.type.footnote,
                            color = colors.label2,
                            textAlign = TextAlign.Center,
                        )
                    }
                    if (!message.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(LgSpacing.s4))
                        Text(
                            text = message,
                            style = LgTheme.type.caption1,
                            color = colors.label3,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(hairline)
                        .background(colors.separator),
                )
            }

            actions.forEachIndexed { index, item ->
                val interactionSource = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = LgSpacing.primaryButtonHeight)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = {
                                onDismiss()
                                item.onClick()
                            },
                        )
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = item.label,
                        style = LgTheme.type.body,
                        color = if (item.isDestructive) colors.danger else colors.tint,
                        maxLines = 1,
                    )
                }
                if (index < actions.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(hairline)
                            .background(colors.separator),
                    )
                }
            }
        }

        // 底部独立“取消”块
        val cancelInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = LgSpacing.primaryButtonHeight)
                .lgLiquidGlassButton(
                    onClick = onDismiss,
                    shape = LgTheme.shapes.m,
                    fillColor = colors.bgElevated,
                    inheritBackdrop = false,
                    interactionScale = 1.02f,
                    interactionSource = cancelInteraction,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = cancelLabel,
                style = LgTheme.type.headline,
                color = colors.tint,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun LgActionSheetPreview() {
    LgTheme {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.s12),
        ) {
            LgActionSheetContent(
                title = "确定删除这个服务器吗？",
                message = "删除后需要重新登录",
                actions = listOf(
                    LgActionSheetItem(label = "删除服务器", isDestructive = true, onClick = {}),
                ),
                cancelLabel = "取消",
                onDismiss = {},
            )
        }
    }
}
