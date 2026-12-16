package com.liuguang.player.ui.components.lg

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme

/**
 * 根据 LazyListState 的滚动距离计算大标题收起进度（0f 展开 -> 1f 完全收起）。
 * 随滚动距离直接插值，不使用动画时长（DESIGN.md §6.1）。
 */
@Composable
fun rememberLgLargeTitleCollapseFraction(
    listState: LazyListState,
    collapseDistance: Dp = 56.dp,
): State<Float> {
    val collapsePx = with(LocalDensity.current) { collapseDistance.toPx().coerceAtLeast(1f) }
    return remember(listState, collapsePx) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / collapsePx).coerceIn(0f, 1f)
            }
        }
    }
}

/**
 * 顶部大标题导航栏的固定吸顶栏部分（DESIGN.md §4 / §6.1）。
 * - 顶部大标题配合列表首项 [LgLargeTitleHeader] 使用；
 * - 随 [collapseFraction]（0f..1f）平滑显现磨砂底、1px 分割线与居中 17sp 小标题；
 * - 全程仅改 graphicsLayer.alpha，不改变布局尺寸。
 */
@Composable
fun LgLargeTitleTopBar(
    title: String,
    collapseFraction: Float,
    modifier: Modifier = Modifier,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    val fraction = collapseFraction.coerceIn(0f, 1f)
    val hairline = LgSpacing.hairline()

    Box(modifier = modifier.fillMaxWidth()) {
        // 磨砂背景层（仅 alpha 随滚动插值）
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer { alpha = fraction }
                .background(colors.chromeSurface),
        )

        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(LgSpacing.s44)
                    .padding(horizontal = LgSpacing.s8),
            ) {
                if (navigationIcon != null) {
                    Box(
                        modifier = Modifier.align(Alignment.CenterStart),
                        contentAlignment = Alignment.Center,
                    ) {
                        navigationIcon()
                    }
                }

                Text(
                    text = title,
                    style = LgTheme.type.headline,
                    color = colors.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = LgSpacing.s44)
                        .graphicsLayer { alpha = fraction },
                )

                if (actions != null) {
                    Row(
                        modifier = Modifier.align(Alignment.CenterEnd),
                        verticalAlignment = Alignment.CenterVertically,
                        content = actions,
                    )
                }
            }

            // 底部 1px 分割线
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(hairline)
                    .graphicsLayer { alpha = fraction }
                    .background(colors.separator),
            )
        }
    }
}

/**
 * 放在列表最顶部的大标题头（DESIGN.md §6.1）。
 * 随 [collapseFraction] 淡出，与吸顶小标题衔接。
 */
@Composable
fun LgLargeTitleHeader(
    title: String,
    collapseFraction: Float,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val colors = LgTheme.colors
    val expandedAlpha = (1f - collapseFraction.coerceIn(0f, 1f) * 1.35f).coerceIn(0f, 1f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = LgSpacing.pageHorizontal,
                end = LgSpacing.pageHorizontal,
                top = LgSpacing.s4,
                bottom = LgSpacing.s12,
            )
            .graphicsLayer { alpha = expandedAlpha },
    ) {
        Text(
            text = title,
            style = LgTheme.type.largeTitle,
            color = colors.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(LgSpacing.s4))
            Text(
                text = subtitle,
                style = LgTheme.type.footnote,
                color = colors.label2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun LgLargeTitleBarPreview() {
    LgTheme {
        Column(modifier = Modifier.fillMaxWidth().background(LgTheme.colors.bg)) {
            LgLargeTitleTopBar(title = "晚上好", collapseFraction = 0f)
            LgLargeTitleHeader(title = "晚上好", collapseFraction = 0f, subtitle = "继续上次看到的地方")
            Spacer(modifier = Modifier.height(LgSpacing.s16))
            LgLargeTitleTopBar(title = "晚上好", collapseFraction = 1f)
        }
    }
}
