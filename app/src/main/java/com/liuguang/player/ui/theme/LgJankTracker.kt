package com.liuguang.player.ui.theme

import android.view.Window
import androidx.metrics.performance.JankStats
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class LgJankSnapshot(
    val totalFrames: Long = 0L,
    val jankyFrames: Long = 0L,
) {
    val jankPercent: Float
        get() = if (totalFrames <= 0L) 0f else (jankyFrames.toFloat() * 100f) / totalFrames.toFloat()
}

/**
 * 诊断用 JankStats 统计器（DESIGN.md §10.6）。
 * 默认关闭（零运行时开销），仅在设置页诊断开关打开时启用；后台/停止时自动暂停。
 */
object LgJankTracker {
    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _homeScrollStats = MutableStateFlow(LgJankSnapshot())
    val homeScrollStats: StateFlow<LgJankSnapshot> = _homeScrollStats.asStateFlow()

    private val totalFrames = AtomicLong(0L)
    private val jankyFrames = AtomicLong(0L)

    @Volatile
    private var inHomeScrollSession: Boolean = false

    fun setEnabled(enable: Boolean) {
        _enabled.value = enable
        if (!enable) {
            inHomeScrollSession = false
        }
    }

    fun setHomeScrolling(scrolling: Boolean) {
        inHomeScrollSession = scrolling
    }

    fun reset() {
        totalFrames.set(0L)
        jankyFrames.set(0L)
        _homeScrollStats.value = LgJankSnapshot()
    }

    fun attach(window: Window): JankStats? {
        if (window.peekDecorView() == null) return null
        val jankStats = JankStats.createAndTrack(window) { frameData ->
            if (!_enabled.value) return@createAndTrack
            if (!inHomeScrollSession) return@createAndTrack
            val total = totalFrames.incrementAndGet()
            val janky = if (frameData.isJank) jankyFrames.incrementAndGet() else jankyFrames.get()
            if (total % 10L == 0L || frameData.isJank) {
                _homeScrollStats.value = LgJankSnapshot(totalFrames = total, jankyFrames = janky)
            }
        }
        jankStats.isTrackingEnabled = _enabled.value
        return jankStats
    }
}
