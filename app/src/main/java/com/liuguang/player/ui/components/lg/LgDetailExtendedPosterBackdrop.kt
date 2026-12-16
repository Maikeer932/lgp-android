package com.liuguang.player.ui.components.lg

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.drawable.BitmapDrawable
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Precision
import com.liuguang.player.ui.theme.LgTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * 0.4.12 详情页（电影 & 剧集）整页封面动态取色氛围底：
 * - 异步从封面 48x48 小图提取主色相，将饱和度收敛到 0.28..0.46、明度收敛到深色影院级范围（0.08..0.22）；
 * - 顶部柔和衔接单层满宽封面，下半部自然透出与封面同色系的深邃氛围光晕，彻底告别纯死黑底，且保证白字与透明按钮高对比清晰。
 */
@Composable
fun LgDetailDynamicAmbientBackground(
    posterUrl: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val fallback = LgTheme.colors.detailDarkMatteBg

    var targetTop by remember(posterUrl) { mutableStateOf(fallback) }
    var targetMid by remember(posterUrl) { mutableStateOf(fallback) }
    var targetBottom by remember(posterUrl) { mutableStateOf(fallback) }
    var targetGlow by remember(posterUrl) { mutableStateOf(Color.Transparent) }

    LaunchedEffect(posterUrl) {
        if (posterUrl.isNullOrBlank()) {
            targetTop = fallback
            targetMid = fallback
            targetBottom = fallback
            targetGlow = Color.Transparent
            return@LaunchedEffect
        }
        val palette = withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context)
                    .data(posterUrl)
                    .size(48, 48)
                    .precision(Precision.INEXACT)
                    .allowHardware(false)
                    .build()
                val res = Coil.imageLoader(context).execute(request) as? SuccessResult ?: return@runCatching null
                val raw = (res.drawable as? BitmapDrawable)?.bitmap ?: return@runCatching null
                val scaled = Bitmap.createScaledBitmap(raw, 32, 32, true)
                val colors = extractCinemaPaletteFromBitmap(scaled)
                if (scaled !== raw) scaled.recycle()
                colors
            }.getOrNull()
        }
        if (palette != null) {
            targetTop = palette.top
            targetMid = palette.mid
            targetBottom = palette.bottom
            targetGlow = palette.glow
        }
    }

    val topColor by animateColorAsState(targetValue = targetTop, animationSpec = tween(380), label = "detailAmbTop")
    val midColor by animateColorAsState(targetValue = targetMid, animationSpec = tween(380), label = "detailAmbMid")
    val bottomColor by animateColorAsState(targetValue = targetBottom, animationSpec = tween(380), label = "detailAmbBot")
    val glowColor by animateColorAsState(targetValue = targetGlow, animationSpec = tween(380), label = "detailAmbGlow")

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        0.00f to topColor,
                        0.55f to midColor,
                        1.00f to bottomColor,
                    ),
                )
                if (glowColor.alpha > 0.01f) {
                    val radius = max(size.width, size.height) * 0.72f
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                glowColor.copy(alpha = 0.42f),
                                glowColor.copy(alpha = 0.16f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.50f, size.height * 0.42f),
                            radius = radius,
                        ),
                    )
                }
            },
    )
}

private data class CinemaAmbientPalette(
    val top: Color,
    val mid: Color,
    val bottom: Color,
    val glow: Color,
)

private fun extractCinemaPaletteFromBitmap(bitmap: Bitmap): CinemaAmbientPalette {
    val w = bitmap.width
    val h = bitmap.height
    if (w <= 0 || h <= 0) {
        val base = Color(0xFF111215)
        return CinemaAmbientPalette(base, base, base, Color.Transparent)
    }
    var rSum = 0.0
    var gSum = 0.0
    var bSum = 0.0
    var weightSum = 0.0
    val hsv = FloatArray(3)

    // 偏重采样中下区域与彩色像素，避开纯黑白边，确保取出的氛围色贴合封面主色调
    val yStart = (h * 0.15f).toInt().coerceIn(0, h - 1)
    for (y in yStart until h) {
        for (x in 0 until w) {
            val px = bitmap.getPixel(x, y)
            val r = AndroidColor.red(px)
            val g = AndroidColor.green(px)
            val b = AndroidColor.blue(px)
            AndroidColor.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val v = hsv[2]
            if (v < 0.08f || (v > 0.96f && sat < 0.08f)) continue
            val weight = 0.25 + sat.toDouble() * 1.6 + (if (y > h / 2) 0.35 else 0.0)
            rSum += r * weight
            gSum += g * weight
            bSum += b * weight
            weightSum += weight
        }
    }
    if (weightSum <= 0.0) {
        val base = Color(0xFF111215)
        return CinemaAmbientPalette(base, base, base, Color.Transparent)
    }

    val avgR = (rSum / weightSum).toInt().coerceIn(0, 255)
    val avgG = (gSum / weightSum).toInt().coerceIn(0, 255)
    val avgB = (bSum / weightSum).toInt().coerceIn(0, 255)
    AndroidColor.RGBToHSV(avgR, avgG, avgB, hsv)

    val hue = hsv[0]
    val baseSat = hsv[1].coerceIn(0.24f, 0.48f)
    val glowSat = hsv[1].coerceIn(0.32f, 0.56f)

    fun hsvColor(hVal: Float, sVal: Float, vVal: Float): Color =
        Color(AndroidColor.HSVToColor(floatArrayOf(hVal, sVal, vVal)))

    return CinemaAmbientPalette(
        top = hsvColor(hue, baseSat, 0.19f),
        mid = hsvColor(hue, baseSat * 0.88f, 0.13f),
        bottom = hsvColor(hue, baseSat * 0.72f, 0.09f),
        glow = hsvColor(hue, glowSat, 0.58f),
    )
}

/**
 * 0.4.12 详情页（电影 & 剧集）单层完整满宽封面自然向下淡出背景：
 * - 只绘制单层原比例满宽封面（ContentScale.FillWidth + Alignment.TopCenter），彻底零重影、零变形；
 * - 背景保持透明，封面自身下半段通过 DstIn 平滑羽化直接融入后方 LgDetailDynamicAmbientBackground 封面动态取色氛围底。
 */
@Composable
fun LgDetailExtendedPosterBackdrop(
    posterUrl: String?,
    contentDescription: String,
    heroHeightDp: Dp,
    listState: LazyListState,
    isLandscapeCover: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val extendedHeightDp = if (isLandscapeCover) heroHeightDp + 40.dp else heroHeightDp + 300.dp
    val density = LocalDensity.current
    val heroHeightPx = with(density) { heroHeightDp.toPx() }
    val extendedHeightPx = with(density) { extendedHeightDp.toPx() }

    val scrollTranslationY by remember(listState, heroHeightPx, extendedHeightPx) {
        derivedStateOf {
            when (listState.firstVisibleItemIndex) {
                0 -> -listState.firstVisibleItemScrollOffset.toFloat()
                1 -> -(heroHeightPx + listState.firstVisibleItemScrollOffset.toFloat()).coerceAtMost(extendedHeightPx)
                else -> -extendedHeightPx
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(extendedHeightDp)
            .graphicsLayer {
                translationY = scrollTranslationY
            }
            .clipToBounds(),
    ) {
        if (!posterUrl.isNullOrBlank()) {
            AsyncImage(
                model = posterUrl,
                contentDescription = contentDescription,
                contentScale = ContentScale.FillWidth,
                alignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = extendedHeightDp)
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        val fadeBrush = if (isLandscapeCover) {
                            Brush.verticalGradient(
                                0.00f to Color.Black,
                                0.66f to Color.Black,
                                0.86f to Color.Black.copy(alpha = 0.42f),
                                1.00f to Color.Transparent,
                            )
                        } else {
                            Brush.verticalGradient(
                                0.00f to Color.Black,
                                0.48f to Color.Black,
                                0.72f to Color.Black.copy(alpha = 0.50f),
                                0.88f to Color.Black.copy(alpha = 0.14f),
                                1.00f to Color.Transparent,
                            )
                        }
                        drawRect(
                            brush = fadeBrush,
                            blendMode = BlendMode.DstIn,
                        )
                    },
            )
        }

        // 顶部状态栏轻暗角保护
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Black.copy(alpha = 0.30f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )
    }
}

/**
 * 0.4.13 方案 B：详情页可点击类型透明水晶全圆角微胶囊（CircleShape）。
 */
@Composable
fun LgDetailGenreChip(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = CircleShape
    Box(
        modifier = modifier
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = shape,
                fillColor = Color.White.copy(alpha = 0.11f),
                inheritBackdrop = false,
                rimIntensity = 0.85f,
            )
            .padding(horizontal = 11.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
            color = Color.White.copy(alpha = 0.94f),
            maxLines = 1,
        )
    }
}

/**
 * 0.4.13 方案 B：详情页播放按钮下方等宽对齐全圆角图文水晶胶囊（一起看 / 已看 / 收藏 / 下一集）。
 */
@Composable
fun LgDetailActionPill(
    @DrawableRes iconRes: Int,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    activeAccent: Color = Color.White,
) {
    val shape = CircleShape
    val bgColor = if (active) activeAccent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.10f)
    val borderColor = if (active) activeAccent.copy(alpha = 0.56f) else Color.White.copy(alpha = 0.26f)
    val contentColor = if (active) activeAccent else Color.White.copy(alpha = 0.92f)

    Row(
        modifier = modifier
            .height(34.dp)
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = shape,
                fillColor = bgColor,
                inheritBackdrop = false,
                glowColor = if (active) activeAccent.copy(alpha = 0.30f) else LgLiquidGlassDefaults.GlowColor,
            )
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
            maxLines = 1,
        )
    }
}
