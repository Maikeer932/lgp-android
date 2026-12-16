package com.liuguang.player.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 流光播放器间距与基础尺寸常量（DESIGN.md §3 / §5 / §6）。
 */
object LgSpacing {
    val s4: Dp = 4.dp
    val s8: Dp = 8.dp
    val s12: Dp = 12.dp
    val s16: Dp = 16.dp
    val s20: Dp = 20.dp
    val s24: Dp = 24.dp
    val s32: Dp = 32.dp
    val s44: Dp = 44.dp

    // 语义间距
    val pageHorizontal: Dp = s16
    val sectionGap: Dp = s24
    val cardGap: Dp = s12

    // 交互与控件标准尺寸
    val minTouchTarget: Dp = s44
    val listRowMinHeight: Dp = s44
    val bottomBarHeight: Dp = 49.dp
    val primaryButtonHeight: Dp = 50.dp
    val sheetHandleWidth: Dp = 36.dp
    val sheetHandleHeight: Dp = 5.dp

    // 图标尺寸（DESIGN.md §5）
    val iconBottomBar: Dp = 26.dp
    val iconTopBar: Dp = 22.dp
    val iconListRow: Dp = 20.dp

    /**
     * Android 上的 1px 细分割线（DESIGN.md §1）。
     */
    @Composable
    @ReadOnlyComposable
    fun hairline(): Dp = with(LocalDensity.current) { 1f.toDp() }
}
