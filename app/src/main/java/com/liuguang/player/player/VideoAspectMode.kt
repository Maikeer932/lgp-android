package com.liuguang.player.player

import kotlin.math.roundToInt

enum class VideoAspectMode(
    val id: String,
    val label: String,
) {
    FIT("fit", "适应屏幕"),
    FILL("fill", "填满屏幕"),
    STRETCH("stretch", "拉伸铺满"),
    RATIO_16_9("16_9", "16:9"),
    RATIO_4_3("4_3", "4:3"),
    ORIGINAL("original", "原始大小");

    fun next(): VideoAspectMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromId(id: String?): VideoAspectMode =
            entries.firstOrNull { it.id == id } ?: FIT
    }
}

data class SurfaceLayoutSize(
    val widthPx: Int,
    val heightPx: Int,
)

object VideoAspectCalculator {
    /**
     * Computes target SurfaceView size in pixels for any of the 6 [VideoAspectMode] options.
     * Works identically across all 3 decode modes (mediacodec_embed / mediacodec-copy / sw)
     * without relying on mpv's video-aspect-override or panscan.
     */
    fun computeSurfaceSize(
        mode: VideoAspectMode,
        containerWidthPx: Int,
        containerHeightPx: Int,
        videoWidth: Int,
        videoHeight: Int,
        videoAspect: Double = 0.0,
    ): SurfaceLayoutSize {
        if (containerWidthPx <= 0 || containerHeightPx <= 0) {
            return SurfaceLayoutSize(
                widthPx = containerWidthPx.coerceAtLeast(1),
                heightPx = containerHeightPx.coerceAtLeast(1),
            )
        }
        val containerAspect = containerWidthPx.toDouble() / containerHeightPx.toDouble()
        val effectiveVideoAspect = when {
            videoAspect > 0.01 && videoAspect.isFinite() -> videoAspect
            videoWidth > 0 && videoHeight > 0 -> videoWidth.toDouble() / videoHeight.toDouble()
            else -> containerAspect
        }

        return when (mode) {
            VideoAspectMode.FIT -> fitInside(containerWidthPx, containerHeightPx, effectiveVideoAspect)
            VideoAspectMode.FILL -> fillCover(containerWidthPx, containerHeightPx, effectiveVideoAspect)
            VideoAspectMode.STRETCH -> SurfaceLayoutSize(containerWidthPx, containerHeightPx)
            VideoAspectMode.RATIO_16_9 -> fitInside(containerWidthPx, containerHeightPx, 16.0 / 9.0)
            VideoAspectMode.RATIO_4_3 -> fitInside(containerWidthPx, containerHeightPx, 4.0 / 3.0)
            VideoAspectMode.ORIGINAL -> {
                if (videoWidth > 0 && videoHeight > 0) {
                    val displayW = if (videoAspect > 0.01 && videoAspect.isFinite()) {
                        (videoHeight.toDouble() * videoAspect).roundToInt().coerceAtLeast(1)
                    } else {
                        videoWidth
                    }
                    SurfaceLayoutSize(displayW, videoHeight)
                } else {
                    SurfaceLayoutSize(containerWidthPx, containerHeightPx)
                }
            }
        }
    }

    private fun fitInside(containerW: Int, containerH: Int, targetAspect: Double): SurfaceLayoutSize {
        val containerAspect = containerW.toDouble() / containerH.toDouble()
        return if (containerAspect > targetAspect) {
            val w = (containerH.toDouble() * targetAspect).roundToInt().coerceAtLeast(1)
            SurfaceLayoutSize(w, containerH)
        } else {
            val h = (containerW.toDouble() / targetAspect).roundToInt().coerceAtLeast(1)
            SurfaceLayoutSize(containerW, h)
        }
    }

    private fun fillCover(containerW: Int, containerH: Int, targetAspect: Double): SurfaceLayoutSize {
        val containerAspect = containerW.toDouble() / containerH.toDouble()
        return if (containerAspect > targetAspect) {
            val h = (containerW.toDouble() / targetAspect).roundToInt().coerceAtLeast(1)
            SurfaceLayoutSize(containerW, h)
        } else {
            val w = (containerH.toDouble() * targetAspect).roundToInt().coerceAtLeast(1)
            SurfaceLayoutSize(w, containerH)
        }
    }
}
