package com.liuguang.player.ui.theme

import androidx.compose.runtime.Composable

/**
 * 兼容入口：0.2.0 起统一委托给 [LgTheme]。
 */
@Composable
fun LiuguangTheme(content: @Composable () -> Unit) {
    LgTheme(content = content)
}
