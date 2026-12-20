package com.liuguang.player.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

data class SpeedMonitorSample(
    val avsyncSec: Double,
    val audioPtsSec: Double,
    val estimatedVfFps: Double,
    val containerFps: Double,
    val activeSpeed: Double,
    val nowMs: Long,
)

data class SpeedMonitorAction(
    val shouldCatchUpSeek: Boolean = false,
    val catchUpTargetSec: Double = 0.0,
    val downgradedSpeed: Double? = null,
    val downgradeNotice: String? = null,
    val targetFps: Double = 0.0,
    val catchUpCount: Int = 0,
)

/**
 * Monitors A/V sync drift and effective frame rate during speed-up playback (> 1.0x).
 *
 * 0.5.6 起 seek 只兜失控，不再纠小漂移：mpv 的 video-sync=audio 本来就会靠丢帧把
 * 同步收回来，而应用层 seek 本身就是用户感受到的卡顿（关键帧 seek 还会先退回最近的
 * 关键帧，影视源 GOP 常见 4~10 秒）。旧阈值 0.30s/1s 冷却在倍速下几乎每秒都触发，
 * 于是「卡、跳、卡、跳」；松手 0.15s 的 align seek 则是「松手回溯几秒」。
 *
 * 1. Emergency catch-up seek only if |avsync| > 1.5s for 2 consecutive samples,
 *    with a 5s cooldown. Caller must seek exact, not keyframes.
 * 2. Release align seek only if |avsync| > 1.0s; otherwise just restore speed and
 *    let mpv resync on its own.
 * 3. Auto speed downgrade (3x -> 2x -> 1.5x) if estimatedVfFps / min(containerFps * speed, 60) < 0.8
 *    for 2 consecutive seconds; remembers the highest smooth speed for the current playback.
 */
class SpeedSyncGuard {
    var lastCatchUpMs: Long = Long.MIN_VALUE / 2
        private set

    var catchUpCount: Int = 0
        private set

    var maxSmoothSpeedForPlayback: Double = 3.0
        private set

    private var lowFpsStartMs: Long = 0L
    private var severeDriftSamples: Int = 0

    fun onLongPressStart() {
        lowFpsStartMs = 0L
        severeDriftSamples = 0
    }

    fun initialLongPressSpeed(): Double = min(2.0, maxSmoothSpeedForPlayback)

    fun clampRequestedSpeed(requested: Double): Double =
        min(requested, maxSmoothSpeedForPlayback)

    fun evaluateTick(sample: SpeedMonitorSample): SpeedMonitorAction {
        var doCatchUp = false
        var catchUpTarget = 0.0

        // 1. 失控检测：漂移超 1.5s 且连续两次采样（约 1s）都没自己收回来。
        //    0.5.7：如果当前倍速还高于 1.5x（例如 4K 60fps 片源，targetFps 被 60Hz 封顶导致帧率比看不出过载），
        //    优先自动降档让解码器喘口气；已降到最低倍速仍失控才做一次兜底 seek。
        var severeDriftTriggered = false
        if (sample.activeSpeed > 1.0 && abs(sample.avsyncSec) > CATCHUP_AVSYNC_THRESHOLD_SEC) {
            severeDriftSamples++
        } else {
            severeDriftSamples = 0
        }
        if (severeDriftSamples >= CATCHUP_CONSECUTIVE_SAMPLES) {
            severeDriftTriggered = true
            severeDriftSamples = 0
        }

        // 2. Auto speed downgrade if actual vf fps stays < 80% of target for 2 consecutive seconds,
        //    or if sustained severe A/V drift proves the decoder cannot keep up with current speed.
        val targetFps = if (sample.containerFps > 1.0 && sample.activeSpeed > 1.0) {
            min(sample.containerFps * sample.activeSpeed, DISPLAY_FPS_CAP)
        } else {
            0.0
        }

        var downgradedSpeed: Double? = null
        var notice: String? = null

        if (severeDriftTriggered && sample.activeSpeed > MIN_AUTO_SPEED) {
            val nextSpeed = nextLowerSpeed(sample.activeSpeed)
            if (nextSpeed < sample.activeSpeed) {
                downgradedSpeed = nextSpeed
                maxSmoothSpeedForPlayback = min(maxSmoothSpeedForPlayback, nextSpeed)
                notice = "已降到 ${formatSpeedShort(nextSpeed)}（此片手机跟不上 ${formatSpeedShort(sample.activeSpeed)}）"
                lowFpsStartMs = 0L
            }
        } else if (targetFps > 0.0 && sample.activeSpeed > MIN_AUTO_SPEED) {
            val ratio = sample.estimatedVfFps / targetFps
            if (ratio < FPS_RATIO_THRESHOLD) {
                if (lowFpsStartMs == 0L) {
                    lowFpsStartMs = sample.nowMs
                } else if (sample.nowMs - lowFpsStartMs >= FPS_LOW_DURATION_MS) {
                    val nextSpeed = nextLowerSpeed(sample.activeSpeed)
                    if (nextSpeed < sample.activeSpeed) {
                        downgradedSpeed = nextSpeed
                        maxSmoothSpeedForPlayback = min(maxSmoothSpeedForPlayback, nextSpeed)
                        notice = "已降到 ${formatSpeedShort(nextSpeed)}（此片手机跟不上 ${formatSpeedShort(sample.activeSpeed)}）"
                        lowFpsStartMs = 0L
                    }
                }
            } else {
                lowFpsStartMs = 0L
            }
        } else {
            lowFpsStartMs = 0L
        }

        if (
            severeDriftTriggered &&
            downgradedSpeed == null &&
            sample.audioPtsSec > 0.0 &&
            (sample.nowMs - lastCatchUpMs) >= CATCHUP_COOLDOWN_MS
        ) {
            doCatchUp = true
            catchUpTarget = sample.audioPtsSec
            lastCatchUpMs = sample.nowMs
            catchUpCount++
        }

        return SpeedMonitorAction(
            shouldCatchUpSeek = doCatchUp,
            catchUpTargetSec = catchUpTarget,
            downgradedSpeed = downgradedSpeed,
            downgradeNotice = notice,
            targetFps = targetFps,
            catchUpCount = catchUpCount,
        )
    }

    /**
     * Called right when the user releases long-press speed.
     * 正常情况返回 null：只恢复速度，让 mpv 自己把同步收回来，seek 只会制造回溯感。
     * 只有漂移大到超过 1.0s（mpv 短时间收不回来）才返回音频 PTS 做一次 exact seek。
     */
    fun evaluateReleaseAlign(
        avsyncSec: Double,
        audioPtsSec: Double,
        fallbackPosSec: Double,
    ): Double? {
        lowFpsStartMs = 0L
        severeDriftSamples = 0
        if (abs(avsyncSec) <= RELEASE_ALIGN_AVSYNC_THRESHOLD_SEC) return null
        return if (audioPtsSec > 0.0) audioPtsSec else fallbackPosSec.coerceAtLeast(0.0)
    }

    private fun nextLowerSpeed(current: Double): Double = when {
        current > 2.01 -> 2.0
        current > 1.51 -> 1.5
        else -> 1.5
    }

    companion object {
        const val CATCHUP_AVSYNC_THRESHOLD_SEC = 1.5
        const val CATCHUP_CONSECUTIVE_SAMPLES = 2
        const val CATCHUP_COOLDOWN_MS = 5_000L
        const val RELEASE_ALIGN_AVSYNC_THRESHOLD_SEC = 1.0
        const val FPS_RATIO_THRESHOLD = 0.80
        const val FPS_LOW_DURATION_MS = 2_000L
        const val DISPLAY_FPS_CAP = 60.0
        const val MIN_AUTO_SPEED = 1.5

        fun formatSpeedShort(speed: Double): String =
            if (speed == speed.toInt().toDouble()) {
                "${speed.toInt()}x"
            } else {
                String.format(Locale.US, "%.1fx", speed)
            }
    }
}
