package com.liuguang.player.ui.components.lg

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.liuguang.player.ui.theme.LgColors
import com.liuguang.player.ui.theme.LgTheme

/**
 * 页面级 Kyant Backdrop 背景源；
 * - API 33+（Android 13+）：vibrancy + blur + lens 边缘折射 + 方向光描边；
 * - API 31-32（Android 12）：blur + 方向光描边；
 * - API 30 及以下（一加 6 等）：高不透明度玻璃底 + 方向光描边；
 * 列表分组卡片与视频播放页始终不挂实时 Backdrop（单屏实时玻璃元素 <= 8）。
 */
val LocalLgBackdrop = staticCompositionLocalOf<Backdrop?> { null }

val LgGlassFallbackSheetFill = LgColors.Dark.glassFallbackBase.copy(alpha = 0.98f)
val LgGlassFallbackCardFill = LgColors.Dark.glassFallbackBase.copy(alpha = 0.94f)
val LgGlassFallbackNavFill = LgColors.Dark.glassFallbackBase.copy(alpha = 0.90f)
val LgGlassFallbackPrimaryButtonFill = LgColors.Dark.glassFallbackPrimaryBase.copy(alpha = 0.92f)

/**
 * API 31+ 保底填充（叠在 Backdrop 之上，确保背后文字/海报高对比度可读）。
 */
val LgGlassApi31SheetBackdrop = LgColors.Dark.glassFallbackBase.copy(alpha = 0.52f)
val LgGlassApi31NavBackdrop = Color.Black.copy(alpha = 0.16f)

/**
 * 供单测断言实时玻璃节点已先做圆角裁剪且绘制在内容之前。
 */
val LgGlassBlurClippedKey = SemanticsPropertyKey<Boolean>("LgGlassBlurClipped")
var SemanticsPropertyReceiver.lgGlassBlurClipped by LgGlassBlurClippedKey

/**
 * 0.2.2 液态玻璃 2.0 统一材质修饰符（基于 Kyant Backdrop 1.0.6）：
 * - API 33+：真实背景取样 + vibrancy + blur + lens 折射；
 * - API 31-32：真实背景取样 + blur；
 * - API 30 及以下或 backdrop == null：不挂 Backdrop，走高不透明度保底填充；
 * - 全版本统一使用「上亮下暗」方向光描边与顶沿高光（支持跟手高光偏移），不再画一圈均匀白线。
 */
fun Modifier.lgGlassSurface(
    shape: Shape = RoundedCornerShape(24.dp),
    fillColor: Color = Color.White.copy(alpha = 0.08f),
    borderColor: Color = Color.White.copy(alpha = 0.14f),
    topHighlightColor: Color = Color.White.copy(alpha = 0.22f),
    blurRadius: Dp = 24.dp,
    backdrop: Backdrop? = null,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 24.dp,
    enableLens: Boolean = true,
    pressed: Boolean = false,
    highlightXFraction: Float? = null,
    shadowElevation: Dp = 0.dp,
    fallbackFillColor: Color? = null,
    api31BackdropColor: Color = Color.Transparent,
): Modifier {
    val sdkInt = Build.VERSION.SDK_INT
    val useBackdrop = backdrop != null && sdkInt >= Build.VERSION_CODES.S
    val clipped = this.clip(shape)

    val baseFill = fallbackFillColor ?: fillColor
    // 0.4.3 真正通透的水晶玻璃（非重度磨砂）：轻度 5dp 光学模糊 + 单层高通透微亮底 + 亮白方向光描边
    val effectiveBlur = blurRadius.coerceAtMost(6.dp)

    val blurredOrFilled = if (useBackdrop) {
        clipped
            .semantics { lgGlassBlurClipped = true }
            .drawPlainBackdrop(
                backdrop = backdrop!!,
                shape = { shape },
                effects = {
                    if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                        vibrancy()
                    }
                    blur(effectiveBlur.toPx())
                },
                onDrawSurface = {
                    if (fillColor.alpha > 0f) {
                        drawRect(fillColor)
                    }
                },
            )
    } else {
        clipped.background(baseFill, shape)
    }

    val topBorderAlpha = (borderColor.alpha * 1.65f).coerceIn(0.32f, 0.56f)
    val midBorderAlpha = (borderColor.alpha * 0.45f).coerceIn(0.08f, 0.16f)
    val bottomBorderAlpha = (borderColor.alpha * 0.90f).coerceIn(0.16f, 0.28f)
    val directionalBorderBrush = Brush.verticalGradient(
        0.0f to Color.White.copy(alpha = topBorderAlpha),
        0.45f to Color.White.copy(alpha = midBorderAlpha),
        0.82f to Color.White.copy(alpha = 0.06f),
        1.0f to Color.White.copy(alpha = bottomBorderAlpha),
    )

    return blurredOrFilled
        .border(width = 1.dp, brush = directionalBorderBrush, shape = shape)
}

/**
 * 0.4.3 主水晶透明玻璃按钮（无重磨砂、无叠层）：
 * 极淡 9% 通透底（按下 16%）+ 5dp 轻光学模糊 + 清晰水晶方向光描边。
 */
fun Modifier.lgPrimaryGlassSurface(
    shape: Shape = RoundedCornerShape(26.dp),
    pressed: Boolean = false,
    enabled: Boolean = true,
    backdrop: Backdrop? = null,
    highlightXFraction: Float? = null,
): Modifier {
    val fillAlpha = when {
        !enabled -> 0.05f
        pressed -> 0.17f
        else -> 0.09f
    }
    val borderAlpha = if (enabled) 0.32f else 0.14f
    val fallback = Color.White.copy(alpha = fillAlpha)
    return this.lgGlassSurface(
        shape = shape,
        fillColor = Color.White.copy(alpha = fillAlpha),
        borderColor = Color.White.copy(alpha = borderAlpha),
        topHighlightColor = Color.Transparent,
        blurRadius = 5.dp,
        backdrop = backdrop,
        pressed = pressed,
        highlightXFraction = highlightXFraction,
        api31BackdropColor = Color.Transparent,
        fallbackFillColor = fallback,
    )
}

/**
 * 兼容旧调用名，内部统一为液态玻璃主按钮（无蓝色）。
 */
fun Modifier.lgPrimaryBlueSurface(
    shape: Shape = RoundedCornerShape(14.dp),
    primaryColor: Color = Color.White,
    enabled: Boolean = true,
    backdrop: Backdrop? = null,
): Modifier = lgPrimaryGlassSurface(
    shape = shape,
    pressed = false,
    enabled = enabled,
    backdrop = backdrop,
)

/**
 * 玻璃圆钮（顶栏返回/更多/刷新/搜索等）：0.5.0 起统一为液态玻璃圆钮
 * （参考 liquid_glass_widgets GlassIconButton：120° 方向光边 + 触点辉光 + 1.05 拉伸回弹）。
 */
@Composable
fun LgGlassCircleButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    darkScrim: Boolean = false,
    iconTint: Color = LgTheme.colors.label,
    backdrop: Backdrop? = LocalLgBackdrop.current,
) {
    LgLiquidGlassIconButton(
        iconRes = iconRes,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        size = size,
        iconSize = iconSize,
        iconTint = iconTint,
        fillColor = if (darkScrim) LgLiquidGlassDefaults.DarkFill else LgLiquidGlassDefaults.ClearFill,
        backdrop = backdrop,
        inheritBackdrop = false,
    )
}
