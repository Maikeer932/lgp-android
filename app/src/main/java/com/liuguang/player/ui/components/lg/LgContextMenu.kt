package com.liuguang.player.ui.components.lg

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.liuguang.player.R
import com.liuguang.player.ui.theme.LgHapticType
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.rememberLgHaptics
import kotlinx.coroutines.launch

@Immutable
data class LgContextMenuItem(
    val label: String,
    @DrawableRes val iconRes: Int? = null,
    val isDestructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 仿 iOS 长按上下文菜单容器（DESIGN.md §6.10 / §9）。
 * 长按触发触感反馈，弹出遮罩 + 轻微放大浮起的预览内容 + 下方圆角菜单列表。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LgContextMenuBox(
    menuItems: List<LgContextMenuItem>,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    previewContent: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val haptics = rememberLgHaptics()
    var expanded by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .lgPressScale(interactionSource = interactionSource)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onClick?.invoke() },
                onLongClick = {
                    if (menuItems.isNotEmpty()) {
                        haptics.perform(LgHapticType.LongPress)
                        expanded = true
                    }
                },
            ),
    ) {
        content()
    }

    if (expanded) {
        LgContextMenuOverlay(
            menuItems = menuItems,
            onDismiss = { expanded = false },
            preview = previewContent ?: content,
        )
    }
}

@Composable
fun LgContextMenuOverlay(
    menuItems: List<LgContextMenuItem>,
    onDismiss: () -> Unit,
    preview: @Composable () -> Unit,
) {
    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val scale = remember { Animatable(if (motionEnabled) 0.96f else 1.03f) }
    val alphaAnim = remember { Animatable(if (motionEnabled) 0f else 1f) }

    LaunchedEffect(Unit) {
        if (motionEnabled) {
            launch { alphaAnim.animateTo(1f, LgMotion.fadeFast()) }
            scale.animateTo(1.03f, LgMotion.springStandard())
        } else {
            alphaAnim.snapTo(1f)
            scale.snapTo(1.03f)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = alphaAnim.value }
                .background(colors.modalScrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                )
                .padding(horizontal = LgSpacing.s24),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(LgSpacing.s16),
            ) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                    },
                ) {
                    preview()
                }

                LgContextMenuCard(
                    menuItems = menuItems,
                    onDismiss = onDismiss,
                    modifier = Modifier.widthIn(min = 220.dp, max = 280.dp),
                )
            }
        }
    }
}

@Composable
private fun LgContextMenuCard(
    menuItems: List<LgContextMenuItem>,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val hairline = LgSpacing.hairline()

    Column(
        modifier = modifier
            .clip(LgTheme.shapes.m)
            .background(colors.bgElevated),
    ) {
        menuItems.forEachIndexed { index, item ->
            val itemColor = if (item.isDestructive) colors.danger else colors.label
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = LgSpacing.listRowMinHeight)
                    .clickable {
                        onDismiss()
                        item.onClick()
                    }
                    .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = item.label,
                    style = LgTheme.type.body,
                    color = itemColor,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                if (item.iconRes != null) {
                    Icon(
                        painter = painterResource(id = item.iconRes),
                        contentDescription = null,
                        tint = itemColor,
                        modifier = Modifier.size(LgSpacing.iconListRow),
                    )
                }
            }
            if (index < menuItems.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(hairline)
                        .background(colors.separator),
                )
            }
        }
    }
}

@Composable
internal fun LgContextMenuPreview() {
    LgTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.s24),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LgContextMenuCard(
                menuItems = listOf(
                    LgContextMenuItem("播放", R.drawable.ic_lg_play_filled, onClick = {}),
                    LgContextMenuItem("一起看", R.drawable.ic_lg_rooms_outline, onClick = {}),
                    LgContextMenuItem("标记已看", R.drawable.ic_lg_check, onClick = {}),
                ),
                onDismiss = {},
                modifier = Modifier.widthIn(min = 220.dp, max = 260.dp),
            )
            Spacer(modifier = Modifier.height(LgSpacing.s8))
        }
    }
}
