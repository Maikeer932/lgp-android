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
    const val MIN_FLOATING_WIDTH_FRACTION = 0.42f
    const val DEFAULT_FLOATING_WIDTH_FRACTION = 0.82f
    const val MAX_FLOATING_WIDTH_FRACTION = 0.98f
    val FLOATING_WIDTH_PRESETS = listOf(0.65f, 0.82f, 0.96f)

    /**
     * Computes floating overlay window pixel size from screen bounds and video aspect ratio.
     * Defaults to 82% of screen short edge (much larger than system PiP) while preventing overflow.
     */
    fun computeFloatingWindowSize(
        screenWidthPx: Int,
        screenHeightPx: Int,
        videoWidth: Int,
        videoHeight: Int,
        videoAspect: Double,
        widthFraction: Float = DEFAULT_FLOATING_WIDTH_FRACTION,
    ): Pair<Int, Int> {
        val safeScreenW = screenWidthPx.coerceAtLeast(320)
        val safeScreenH = screenHeightPx.coerceAtLeast(320)
        val shortEdge = minOf(safeScreenW, safeScreenH)
        val frac = widthFraction.coerceIn(MIN_FLOATING_WIDTH_FRACTION, MAX_FLOATING_WIDTH_FRACTION)
        val (num, den) = computeAspectRatio(videoWidth, videoHeight, videoAspect)
        val ratio = (num.toDouble() / den.toDouble()).coerceIn(MIN_ASPECT_RATIO, MAX_ASPECT_RATIO)

        var width = (shortEdge * frac).roundToInt()
        var height = (width / ratio).roundToInt()

        val maxW = (safeScreenW * MAX_FLOATING_WIDTH_FRACTION).roundToInt()
        val maxH = (safeScreenH * 0.78f).roundToInt()
        if (width > maxW) {
            width = maxW
            height = (width / ratio).roundToInt()
        }
        if (height > maxH) {
            height = maxH
            width = (height * ratio).roundToInt()
        }
        val minW = (shortEdge * MIN_FLOATING_WIDTH_FRACTION).roundToInt()
        if (width < minW && (minW / ratio).roundToInt() <= maxH) {
            width = minW
            height = (width / ratio).roundToInt()
        }
        return width.coerceAtLeast(160) to height.coerceAtLeast(90)
    }

    fun nextFloatingWidthFraction(currentFraction: Float): Float {
        val next = FLOATING_WIDTH_PRESETS.firstOrNull { it > currentFraction + 0.04f }
        return next ?: FLOATING_WIDTH_PRESETS.first()
    }

    fun clampFloatingPosition(
        x: Int,
        y: Int,
        windowWidth: Int,
        windowHeight: Int,
        screenWidth: Int,
        screenHeight: Int,
        marginPx: Int = 0,
    ): Pair<Int, Int> {
        val maxX = (screenWidth - windowWidth - marginPx).coerceAtLeast(marginPx)
        val maxY = (screenHeight - windowHeight - marginPx).coerceAtLeast(marginPx)
        return x.coerceIn(marginPx, maxX) to y.coerceIn(marginPx, maxY)
    }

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

    /**
     * Preserves user-chosen aspect mode (e.g. FILL / STRETCH / 16:9 / 4:3) inside PiP & floating window;
     * only ORIGINAL (1:1 video pixels) falls back to FIT so 4K video doesn't overflow a small window.
     */
    fun effectiveMiniWindowAspectMode(mode: VideoAspectMode): VideoAspectMode =
        if (mode == VideoAspectMode.ORIGINAL) VideoAspectMode.FIT else mode

    /**
     * Computes target container aspect ratio for PiP / floating window so FILL mode reproduces
     * the exact same edge crop (e.g. 20:9 screen cropping 16:9 top/bottom watermarks) as fullscreen.
     */
    fun computeMiniWindowAspectRatio(
        aspectMode: VideoAspectMode,
        videoWidth: Int,
        videoHeight: Int,
        videoAspect: Double,
        fullscreenAspect: Double,
    ): Pair<Int, Int> {
        val effectiveMode = effectiveMiniWindowAspectMode(aspectMode)
        val targetAspect = when (effectiveMode) {
            VideoAspectMode.FILL -> if (fullscreenAspect.isFinite() && fullscreenAspect > 0.5) fullscreenAspect else videoAspect
            VideoAspectMode.RATIO_16_9 -> 16.0 / 9.0
            VideoAspectMode.RATIO_4_3 -> 4.0 / 3.0
            else -> videoAspect
        }
        return computeAspectRatio(videoWidth, videoHeight, targetAspect)
    }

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
