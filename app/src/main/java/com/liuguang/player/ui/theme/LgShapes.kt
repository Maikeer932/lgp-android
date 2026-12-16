package com.liuguang.player.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 流光播放器五档圆角规范（DESIGN.md §3）。
 * 统一使用 RoundedCornerShape / CircleShape，不引入自定义 Path 以避免每帧重算路径。
 */
@Immutable
data class LgShapeTokens(
    val xs: CornerBasedShape = RoundedCornerShape(6.dp),
    val s: CornerBasedShape = RoundedCornerShape(10.dp),
    val m: CornerBasedShape = RoundedCornerShape(14.dp),
    val l: CornerBasedShape = RoundedCornerShape(22.dp),
    val full: CornerBasedShape = CircleShape,
    val sheetTop: CornerBasedShape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
)

object LgShapes {
    val xsDp: Dp = 6.dp
    val sDp: Dp = 10.dp
    val mDp: Dp = 14.dp
    val lDp: Dp = 22.dp

    val Default = LgShapeTokens()
    val r: LgShapeTokens = Default

    val xs: CornerBasedShape get() = Default.xs
    val s: CornerBasedShape get() = Default.s
    val m: CornerBasedShape get() = Default.m
    val l: CornerBasedShape get() = Default.l
    val full: CornerBasedShape get() = Default.full
    val sheetTop: CornerBasedShape get() = Default.sheetTop
}

val LocalLgShapes = staticCompositionLocalOf { LgShapes.Default }
