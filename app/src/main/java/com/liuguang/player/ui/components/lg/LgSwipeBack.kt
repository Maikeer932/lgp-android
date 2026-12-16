package com.liuguang.player.ui.components.lg

import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * 0.4.6 轻量全屏右滑返回修饰符：
 * - 不做任何页面位移/二次动画，右滑达到阈值即直接触发与返回键完全一致的 onBack()；
 * - 在 PointerEventPass.Main 中检查 `!change.isConsumed`，不与横向 LazyRow / HorizontalPager 或纵向滚动冲突；
 * - 单次手势仅触发一次，零停滞、零回跳。
 */
fun Modifier.lgSwipeBack(
    enabled: Boolean,
    routeKey: Any?,
    onBack: () -> Unit,
): Modifier = composed {
    val currentOnBack by rememberUpdatedState(onBack)
    val currentEnabled by rememberUpdatedState(enabled)
    val density = LocalDensity.current
    val touchSlop = LocalViewConfiguration.current.touchSlop
    val triggerDistancePx = with(density) { 56.dp.toPx() }

    this.pointerInput(enabled, routeKey) {
        if (!enabled) return@pointerInput
        awaitPointerEventScope {
            while (true) {
                val downEvent = awaitPointerEvent(PointerEventPass.Main)
                val down = downEvent.changes.firstOrNull { it.pressed && !it.previousPressed }
                    ?: continue
                if (!currentEnabled) continue

                val pointerId = down.id
                var totalDx = 0f
                var totalDy = 0f
                var triggered = false

                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Main)
                    val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                    if (!change.pressed) break

                    if (triggered) {
                        change.consume()
                        continue
                    }

                    // 子组件（如横向列表 / Pager）已消费手势时立即放弃
                    if (change.isConsumed) break

                    val delta = change.positionChange()
                    totalDx += delta.x
                    totalDy += delta.y
                    val absY = abs(totalDy)

                    // 明确为纵向滚动或向左滑时立即放弃
                    if (absY > touchSlop && absY >= abs(totalDx)) break
                    if (totalDx < -touchSlop) break

                    // 全屏右滑超过 56dp 且明显偏水平 → 直接触发正常返回
                    if (totalDx >= triggerDistancePx && totalDx > absY * 1.5f) {
                        triggered = true
                        change.consume()
                        currentOnBack()
                    }
                }
            }
        }
    }
}
