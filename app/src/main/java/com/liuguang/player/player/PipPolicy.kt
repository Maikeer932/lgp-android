package com.liuguang.player.player

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Picture-in-Picture (PiP) & fixed playback speed display policy (pure Kotlin, JVM-testable).
 */
object PipPolicy {
    // Android enforces aspect ratio within [1 / 2.39, 2.39]. Keep a tiny safety margin.
    const val MIN_ASPECT_RATIO = 0.42
    const val MAX_ASPECT_RATIO = 2.38
    const val DEFAULT_ASPECT_NUM = 16
    const val DEFAULT_ASPECT_DEN = 9

    /**
     * Computes a safe (numerator, denominator) pair for Android's `Rational` in `PictureInPictureParams`.
     * Never returns zero/negative dimensions or a ratio outside Android's [1/2.39, 2.39] bounds.
     */
    fun computeAspectRatio(
        videoWidth: Int,
        videoHeight: Int,
        videoAspect: Double,
    ): Pair<Int, Int> {
        val rawRatio = when {
            videoAspect.isFinite() && videoAspect > 0.0 -> videoAspect
            videoWidth > 0 && videoHeight > 0 -> videoWidth.toDouble() / videoHeight.toDouble()
            else -> return DEFAULT_ASPECT_NUM to DEFAULT_ASPECT_DEN
        }
        val clamped = rawRatio.coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)
        val den = 1000
        val num = (clamped * den).roundToInt().coerceIn(420, 2380)
        return num to den
    }

    fun shouldAutoEnterPip(
        isPlaying: Boolean,
        hasError: Boolean,
        isFinishing: Boolean,
        pipSupported: Boolean,
    ): Boolean = pipSupported && isPlaying && !hasError && !isFinishing

    fun shouldPauseOnActivityPause(isInPipMode: Boolean): Boolean = !isInPipMode

    fun shouldPauseOnActivityStop(isInPipMode: Boolean, isFinishing: Boolean): Boolean =
        isInPipMode || isFinishing

    fun isCustomFixedSpeed(baseSpeed: Double): Boolean =
        baseSpeed.isFinite() && abs(baseSpeed - 1.0) >= 0.01

    fun formatSpeedValue(speed: Double): String =
        if (abs(speed - speed.toInt().toDouble()) < 0.001) {
            String.format(Locale.US, "%.1fx", speed)
        } else {
            val twoDecimals = String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
            "${twoDecimals}x"
        }

    fun formatFixedSpeedButtonLabel(baseSpeed: Double): String =
        if (!isCustomFixedSpeed(baseSpeed)) "倍速" else formatSpeedValue(baseSpeed)
}
