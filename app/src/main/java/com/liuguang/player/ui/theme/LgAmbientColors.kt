package com.liuguang.player.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 预模糊氛围底预设色表（统一收口在 ui/theme/，页面组件不硬编码色值）。
 */
object LgAmbientColors {
    val overlayTop = Color(0xFF0A0B0E)
    val overlayMid = Color(0xFF0C0D11)
    val overlayBottom = Color(0xFF08090B)
    val welcomeBase = Color(0xFF090A0D)

    // 0.3.9 全局统一黑曜石深哑光基色（零发蓝），有封面时由封面主色动态取色并随上下滑动柔滑过渡
    val homeV0 = Color(0xFF121318)
    val homeV1 = Color(0xFF0B0C10)
    val homeV2 = Color(0xFF08090B)
    val homeR0 = Color(0xFF1A1C22)
    val homeR1 = Color(0xFF14151A)
    val homeR2 = Color(0xFF101116)

    val detailV0 = Color(0xFF131419)
    val detailV1 = Color(0xFF0D0E12)
    val detailV2 = Color(0xFF0A0B0E)
    val detailV3 = Color(0xFF08090B)
    val detailR0 = Color(0xFF1B1D24)
    val detailR1 = Color(0xFF13151B)

    val seriesV0 = Color(0xFF14141A)
    val seriesV1 = Color(0xFF0E0F14)
    val seriesV2 = Color(0xFF0A0B0E)
    val seriesV3 = Color(0xFF08090B)
    val seriesR0 = Color(0xFF1C1D24)
    val seriesR1 = Color(0xFF14151B)

    val settingsV0 = Color(0xFF131418)
    val settingsV1 = Color(0xFF0C0D11)
    val settingsV2 = Color(0xFF08090B)
    val settingsR0 = Color(0xFF1B1C22)
    val settingsR1 = Color(0xFF131419)
    val settingsR2 = Color(0xFF0F1014)
}
