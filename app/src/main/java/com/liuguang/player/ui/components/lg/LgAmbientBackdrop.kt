package com.liuguang.player.ui.components.lg

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.liuguang.player.ui.theme.LgAmbientColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class LgAmbientPreset {
    HOME,
    DETAIL,
    SERIES,
    SETTINGS,
    WELCOME,
}

/**
 * 0.2.1 预模糊氛围底：
 * - 先绘稿中默认径向+线性渐变，不闪黑；
 * - 若传入 imageUrl，用 Coil 拉宽 48px 小图并在 Dispatchers.Default 做一次快速 Stack Blur，
 *   放大铺满后以 300ms 淡入并叠一层深色对比度渐变；仅在 imageUrl 变化时重算，滚动时 0 计算。
 */
@Composable
fun LgAmbientBackdrop(
    preset: LgAmbientPreset,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    accentColor: Color? = null,
    scrollFraction: Float = 0f,
) {
    val context = LocalContext.current
    var blurredBitmap by remember(preset) { mutableStateOf<ImageBitmap?>(null) }
    var sampledTopColor by remember(preset) { mutableStateOf<Color?>(null) }
    var sampledAccentColor by remember(preset) { mutableStateOf<Color?>(null) }

    LaunchedEffect(imageUrl) {
        if (imageUrl.isNullOrBlank()) {
            blurredBitmap = null
            sampledTopColor = null
            sampledAccentColor = null
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .size(48, 48)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .build()
                val res = Coil.imageLoader(context).execute(request) as? SuccessResult ?: return@runCatching null
                val raw = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val scaled = Bitmap.createScaledBitmap(raw, 48, 48, true)
                val topAvg = sampleRegionAverageColor(scaled, 0, 20)
                val botAvg = sampleRegionAverageColor(scaled, 24, 48)
                val soft = stackBlurBitmap(scaled, radius = 8)
                if (scaled !== raw && scaled !== soft) {
                    scaled.recycle()
                }
                Triple(soft.asImageBitmap(), topAvg, botAvg)
            }.getOrNull()
        }
        if (result != null) {
            blurredBitmap = result.first
            sampledTopColor = result.second
            sampledAccentColor = result.third
        }
    }

    val imageAlpha by animateFloatAsState(
        targetValue = if (blurredBitmap != null) 0.28f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "ambientAlpha",
    )
    val animatedTop by animateColorAsState(
        targetValue = sampledTopColor ?: accentColor ?: Color.Transparent,
        animationSpec = tween(durationMillis = 350),
        label = "ambientTop",
    )
    val animatedAccent by animateColorAsState(
        targetValue = sampledAccentColor ?: accentColor ?: Color.Transparent,
        animationSpec = tween(durationMillis = 350),
        label = "ambientAccent",
    )

    val safeScroll = scrollFraction.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawPresetGradient(preset)
            },
    ) {
        val bmp = blurredBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = imageAlpha },
            )
        }
        // 0.3.9 电影级封面动态取色 + 随上下滑动柔滑沉入纯黑曜石底（参考流媒体原生质感，绝不发蓝）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val hasCoverColors = animatedTop.alpha > 0.01f || animatedAccent.alpha > 0.01f
                    val topCol = if (animatedTop.alpha > 0.01f) animatedTop else Color(0xFF1A1C22)
                    val accCol = if (animatedAccent.alpha > 0.01f) animatedAccent else Color(0xFF13151A)

                    // 下滑时顶部封面氛围柔和衰减并顺滑融入深黑底，上滑回顶时自然浮现
                    val scrollAttenuation = (1f - safeScroll * 0.78f).coerceIn(0.18f, 1f)
                    val blendedTop = androidx.compose.ui.graphics.lerp(topCol, accCol, safeScroll * 0.45f)
                    val blendedMid = androidx.compose.ui.graphics.lerp(accCol, LgAmbientColors.overlayBottom, 0.35f + safeScroll * 0.45f)

                    drawRect(
                        Brush.verticalGradient(
                            0.0f to blendedTop.copy(alpha = (if (hasCoverColors) 0.52f else 0.22f) * scrollAttenuation),
                            0.36f to blendedMid.copy(alpha = (if (hasCoverColors) 0.30f else 0.12f) * scrollAttenuation),
                            0.68f to LgAmbientColors.overlayBottom.copy(alpha = 0.92f),
                            1.0f to LgAmbientColors.overlayBottom,
                        ),
                    )

                    // 光池 1：顶部主光随下滑斜向左下方游动
                    val x1 = w * (0.52f - safeScroll * 0.34f)
                    val y1 = h * (0.16f + safeScroll * 0.38f)
                    drawRect(
                        Brush.radialGradient(
                            0f to topCol.copy(alpha = (0.62f - safeScroll * 0.16f).coerceIn(0.28f, 0.62f)),
                            0.55f to topCol.copy(alpha = 0.22f),
                            1f to Color.Transparent,
                            center = Offset(x1, y1),
                            radius = max(w, h) * 0.78f,
                        ),
                    )

                    // 光池 2：辅色光池随下滑从右下升起并提亮，让下半屏滚出惊喜色变
                    val x2 = w * (0.82f - safeScroll * 0.24f)
                    val y2 = h * (0.86f - safeScroll * 0.44f)
                    drawRect(
                        Brush.radialGradient(
                            0f to accCol.copy(alpha = (0.20f + safeScroll * 0.42f).coerceIn(0.20f, 0.62f)),
                            0.58f to accCol.copy(alpha = 0.18f),
                            1f to Color.Transparent,
                            center = Offset(x2, y2),
                            radius = max(w, h) * 0.72f,
                        ),
                    )
                },
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPresetGradient(preset: LgAmbientPreset) {
    val w = size.width
    val h = size.height
    when (preset) {
        LgAmbientPreset.HOME -> {
            drawRect(
                Brush.verticalGradient(
                    0f to LgAmbientColors.homeV0,
                    0.55f to LgAmbientColors.homeV1,
                    1f to LgAmbientColors.homeV2,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.homeR0,
                    0.62f to LgAmbientColors.homeR0.copy(alpha = 0f),
                    center = Offset(w * 0.20f, 0f),
                    radius = max(w, h) * 0.65f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.homeR1,
                    0.70f to LgAmbientColors.homeR1.copy(alpha = 0f),
                    center = Offset(w, h * 0.28f),
                    radius = max(w, h) * 0.50f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.homeR2,
                    0.70f to LgAmbientColors.homeR2.copy(alpha = 0f),
                    center = Offset(w * 0.20f, h * 0.80f),
                    radius = max(w, h) * 0.45f,
                ),
            )
        }
        LgAmbientPreset.DETAIL -> {
            drawRect(
                Brush.verticalGradient(
                    0f to LgAmbientColors.detailV0,
                    0.35f to LgAmbientColors.detailV1,
                    0.70f to LgAmbientColors.detailV2,
                    1f to LgAmbientColors.detailV3,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.detailR0,
                    0.70f to LgAmbientColors.detailR0.copy(alpha = 0f),
                    center = Offset(w, h * 0.45f),
                    radius = max(w, h) * 0.48f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.detailR1,
                    0.70f to LgAmbientColors.detailR1.copy(alpha = 0f),
                    center = Offset(0f, h * 0.75f),
                    radius = max(w, h) * 0.42f,
                ),
            )
        }
        LgAmbientPreset.SERIES -> {
            drawRect(
                Brush.verticalGradient(
                    0f to LgAmbientColors.seriesV0,
                    0.30f to LgAmbientColors.seriesV1,
                    0.70f to LgAmbientColors.seriesV2,
                    1f to LgAmbientColors.seriesV3,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.seriesR0,
                    0.70f to LgAmbientColors.seriesR0.copy(alpha = 0f),
                    center = Offset(w, h * 0.40f),
                    radius = max(w, h) * 0.48f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.seriesR1,
                    0.70f to LgAmbientColors.seriesR1.copy(alpha = 0f),
                    center = Offset(0f, h * 0.78f),
                    radius = max(w, h) * 0.42f,
                ),
            )
        }
        LgAmbientPreset.SETTINGS -> {
            drawRect(
                Brush.verticalGradient(
                    0f to LgAmbientColors.settingsV0,
                    0.55f to LgAmbientColors.settingsV1,
                    1f to LgAmbientColors.settingsV2,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.settingsR0,
                    0.62f to LgAmbientColors.settingsR0.copy(alpha = 0f),
                    center = Offset(w * 0.15f, 0f),
                    radius = max(w, h) * 0.65f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.settingsR1,
                    0.70f to LgAmbientColors.settingsR1.copy(alpha = 0f),
                    center = Offset(w, h * 0.22f),
                    radius = max(w, h) * 0.48f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    0f to LgAmbientColors.settingsR2,
                    0.70f to LgAmbientColors.settingsR2.copy(alpha = 0f),
                    center = Offset(w * 0.30f, h * 0.75f),
                    radius = max(w, h) * 0.45f,
                ),
            )
        }
        LgAmbientPreset.WELCOME -> {
            drawRect(LgAmbientColors.welcomeBase)
        }
    }
}

/**
 * 纯 Kotlin 快速 Stack Blur，仅针对 48px 缩略图在后台线程运行（< 2ms）。
 */
internal fun stackBlurBitmap(source: Bitmap, radius: Int): Bitmap {
    val r = radius.coerceAtLeast(1)
    val w = source.width
    val h = source.height
    if (w <= 1 || h <= 1) return source

    val pix = IntArray(w * h)
    source.getPixels(pix, 0, w, 0, 0, w, h)

    val wm = w - 1
    val hm = h - 1
    val wh = w * h
    val div = r + r + 1

    val rArr = IntArray(wh)
    val gArr = IntArray(wh)
    val bArr = IntArray(wh)
    val vmin = IntArray(max(w, h))

    var divsum = (div + 1) shr 1
    divsum *= divsum
    val dv = IntArray(256 * divsum)
    for (i in dv.indices) {
        dv[i] = i / divsum
    }

    val stack = Array(div) { IntArray(3) }
    val r1 = r + 1

    var yw = 0
    var yi = 0
    for (y in 0 until h) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0

        for (i in -r..r) {
            val p = pix[yi + min(wm, max(i, 0))]
            val sir = stack[i + r]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff
            val rbs = r1 - abs(i)
            rsum += sir[0] * rbs
            gsum += sir[1] * rbs
            bsum += sir[2] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
        }
        var stackpointer = r
        for (x in 0 until w) {
            rArr[yi] = dv[rsum]
            gArr[yi] = dv[gsum]
            bArr[yi] = dv[bsum]

            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum

            val stackstart = stackpointer - r + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]

            if (y == 0) {
                vmin[x] = min(x + r + 1, wm)
            }
            val p = pix[yw + vmin[x]]
            sir[0] = (p and 0xff0000) shr 16
            sir[1] = (p and 0x00ff00) shr 8
            sir[2] = p and 0x0000ff

            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]

            rsum += rinsum
            gsum += ginsum
            bsum += binsum

            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer % div]

            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]

            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi++
        }
        yw += w
    }

    for (x in 0 until w) {
        var rsum = 0
        var gsum = 0
        var bsum = 0
        var routsum = 0
        var goutsum = 0
        var boutsum = 0
        var rinsum = 0
        var ginsum = 0
        var binsum = 0

        var yp = -r * w
        for (i in -r..r) {
            yi = max(0, yp) + x
            val sir = stack[i + r]
            sir[0] = rArr[yi]
            sir[1] = gArr[yi]
            sir[2] = bArr[yi]
            val rbs = r1 - abs(i)
            rsum += rArr[yi] * rbs
            gsum += gArr[yi] * rbs
            bsum += bArr[yi] * rbs
            if (i > 0) {
                rinsum += sir[0]
                ginsum += sir[1]
                binsum += sir[2]
            } else {
                routsum += sir[0]
                goutsum += sir[1]
                boutsum += sir[2]
            }
            if (i < hm) yp += w
        }
        yi = x
        var stackpointer = r
        for (y in 0 until h) {
            pix[yi] = (0xff shl 24) or (dv[rsum] shl 16) or (dv[gsum] shl 8) or dv[bsum]
            rsum -= routsum
            gsum -= goutsum
            bsum -= boutsum

            val stackstart = stackpointer - r + div
            var sir = stack[stackstart % div]
            routsum -= sir[0]
            goutsum -= sir[1]
            boutsum -= sir[2]

            if (x == 0) {
                vmin[y] = min(y + r1, hm) * w
            }
            val p = x + vmin[y]
            sir[0] = rArr[p]
            sir[1] = gArr[p]
            sir[2] = bArr[p]

            rinsum += sir[0]
            ginsum += sir[1]
            binsum += sir[2]

            rsum += rinsum
            gsum += ginsum
            bsum += binsum

            stackpointer = (stackpointer + 1) % div
            sir = stack[stackpointer]

            routsum += sir[0]
            goutsum += sir[1]
            boutsum += sir[2]

            rinsum -= sir[0]
            ginsum -= sir[1]
            binsum -= sir[2]
            yi += w
        }
    }

    return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
}

/**
 * 0.2.4：从 48px 缩略封面图指定垂直区域提取「高饱和鲜明主色」（按色度加权，避免暗图均值发灰），
 * 再适度提纯饱和度与明度以适配暗房流动渐变背景。
 */
private fun sampleRegionAverageColor(bitmap: Bitmap, yStart: Int, yEnd: Int): Color? {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) return null
    val sy = yStart.coerceIn(0, h - 1)
    val ey = yEnd.coerceIn(sy + 1, h)
    val count = w * (ey - sy)
    if (count <= 0) return null
    val pixels = IntArray(count)
    bitmap.getPixels(pixels, 0, w, 0, sy, w, ey - sy)
    var rSum = 0.0
    var gSum = 0.0
    var bSum = 0.0
    var wSum = 0.0
    val hsv = FloatArray(3)
    for (p in pixels) {
        val r = (p shr 16) and 0xFF
        val g = (p shr 8) and 0xFF
        val b = p and 0xFF
        android.graphics.Color.RGBToHSV(r, g, b, hsv)
        val sat = hsv[1]
        val valLum = hsv[2]
        // 饱和度越高权重越大，避免大面积黑背景把封面色彩稀释成灰
        val weight = 0.15 + (sat * sat * 4.5) * (if (valLum in 0.12f..0.95f) 1.0 else 0.3)
        rSum += r * weight
        gSum += g * weight
        bSum += b * weight
        wSum += weight
    }
    if (wSum <= 0.0) return null
    val avgR = (rSum / wSum).toInt().coerceIn(0, 255)
    val avgG = (gSum / wSum).toInt().coerceIn(0, 255)
    val avgB = (bSum / wSum).toInt().coerceIn(0, 255)
    android.graphics.Color.RGBToHSV(avgR, avgG, avgB, hsv)
    hsv[1] = (hsv[1] * 1.35f).coerceIn(0.32f, 0.88f)
    hsv[2] = hsv[2].coerceIn(0.34f, 0.72f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}
