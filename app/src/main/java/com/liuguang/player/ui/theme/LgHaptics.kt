package com.liuguang.player.ui.theme

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/**
 * 触感反馈类型（DESIGN.md §9）。
 * 仅用于“确认类”时刻：开关切换、倍速档位吸附、长按菜单弹出、下拉刷新触发。
 * 列表滚动与普通点击不触发触感。
 */
enum class LgHapticType {
    Toggle,
    Tick,
    LongPress,
    RefreshTrigger,
}

@Immutable
class LgHaptics internal constructor(
    private val view: View,
) {
    /**
     * 触发系统触感反馈。不传 FLAG_IGNORE_*，确保严格遵循系统“触感反馈”开关。
     */
    fun perform(type: LgHapticType) {
        val constant = when (type) {
            LgHapticType.Toggle -> HapticFeedbackConstants.CLOCK_TICK
            LgHapticType.Tick -> HapticFeedbackConstants.CLOCK_TICK
            LgHapticType.LongPress -> HapticFeedbackConstants.LONG_PRESS
            LgHapticType.RefreshTrigger -> HapticFeedbackConstants.CONTEXT_CLICK
        }
        view.performHapticFeedback(constant)
    }
}

@Composable
fun rememberLgHaptics(): LgHaptics {
    val view = LocalView.current
    return remember(view) { LgHaptics(view) }
}
