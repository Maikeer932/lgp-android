package com.liuguang.player.ui.components.lg

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.vibrancy
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max

/**
 * 0.5.0 全局液态玻璃按钮（参考 liquid_glass_widgets 的 GlassButton / GlassIconButton，Apple Liquid Glass）。
 *
 * - **玻璃面**：API 31+ 真实背景取样 + 轻 5dp 光学模糊（API 33+ 加 vibrancy），API ≤ 30 或无 Backdrop 走填充保底；
 * - **方向光边缘（rim）**：光源角 120°（左上）主高光 + 右下反向弱高光（kick）+ 环境暗边，仿玻璃厚度折光；
 * - **菲涅尔内辉**：边缘向内渐淡的白辉，中间保持通透；
 * - **GlassGlow**：按下时触点处径向白辉（white24）跟手移动，按下 50ms 亮起、松手淡出，同时玻璃底轻微增亮；
 * - **LiquidStretch**：按下整体放大到 1.05，按住拖动时沿拖动方向拉伸、反向轴轻微收窄并带阻尼跟手，松手弹簧回弹；
 * - **禁用**：整体 50% 透明，无交互。
 *
 * 性能：所有动效只改 `graphicsLayer` 与绘制阶段（不触发重组/重排）；玻璃面仍遵守单屏实时 Backdrop ≤ 8 的红线，
 * 播放页调用方传 `inheritBackdrop = false` 不挂实时模糊；系统“移除动画”/省电时关闭拉伸回弹。
 */
enum class LgLiquidGlassStyle {
    /** 玻璃面 + 方向光边 + 触点辉光 + 拉伸（默认）。 */
    Glass,

    /** 无玻璃面，只保留触点辉光 + 拉伸（对应参考库 GlassButtonStyle.transparent）。 */
    Transparent,
}

object LgLiquidGlassDefaults {
    const val InteractionScale = 1.05f
    const val Stretch = 0.5f
    const val Resistance = 0.08f
    val GlowColor: Color = Color.White.copy(alpha = 0.24f)
    val ClearFill: Color = Color.White.copy(alpha = 0.08f)
    val ProminentFill: Color = Color.White.copy(alpha = 0.16f)
    val DarkFill: Color = Color.Black.copy(alpha = 0.26f)
}

/**
 * 液态玻璃按钮修饰符：替代「`lgGlassSurface(...)` + `clickable(...)`」组合；调用方后续的 padding 等写在它后面即可。
 *
 * @param fillColor 玻璃底色（白 8% 为通透玻璃，白 16% 为主按钮，黑 26% 用于海报/视频上方）。
 * @param inheritBackdrop `backdrop` 为空时是否读取页面级 [LocalLgBackdrop]；播放页等禁止实时模糊处传 false。
 * @param rimIntensity 方向光边缘亮度系数（0 关闭）。
 */
fun Modifier.lgLiquidGlassButton(
    onClick: () -> Unit,
    shape: Shape = CircleShape,
    enabled: Boolean = true,
    style: LgLiquidGlassStyle = LgLiquidGlassStyle.Glass,
    fillColor: Color = LgLiquidGlassDefaults.ClearFill,
    fallbackFillColor: Color? = null,
    blurRadius: Dp = 5.dp,
    backdrop: Backdrop? = null,
    inheritBackdrop: Boolean = true,
    rimIntensity: Float = 1f,
    interactionScale: Float = LgLiquidGlassDefaults.InteractionScale,
    stretch: Float = LgLiquidGlassDefaults.Stretch,
    resistance: Float = LgLiquidGlassDefaults.Resistance,
    glowColor: Color = LgLiquidGlassDefaults.GlowColor,
    glowRadius: Float = 1f,
    role: Role? = Role.Button,
    onClickLabel: String? = null,
    interactionSource: MutableInteractionSource? = null,
): Modifier = composed {
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val motionEnabled = rememberDecorativeMotionEnabled()
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val effectiveBackdrop = backdrop ?: if (inheritBackdrop) LocalLgBackdrop.current else null

    val press = remember { Animatable(0f) }
    val glow = remember { Animatable(0f) }
    val drag = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val touch = remember { mutableStateOf(Offset.Unspecified) }

    fun rubber(v: Float): Float {
        // 阻尼跟手：位移越大阻力越大，渐近上限 = stretch * 4dp / resistance
        val vDp = v / density
        val t = stretch * vDp / (1f + resistance * abs(vDp) / 4f)
        return t * density
    }

    fun release() {
        scope.launch {
            press.animateTo(
                0f,
                if (motionEnabled) spring(dampingRatio = 0.55f, stiffness = 420f) else tween(120),
            )
        }
        scope.launch { glow.animateTo(0f, tween(durationMillis = 260, easing = FastOutSlowInEasing)) }
        scope.launch {
            drag.animateTo(
                Offset.Zero,
                if (motionEnabled) spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow) else tween(120),
            )
        }
    }

    val stretched = this.graphicsLayer {
        alpha = if (enabled) 1f else 0.5f
        if (!enabled) return@graphicsLayer
        val p = press.value
        val base = if (motionEnabled) 1f + (interactionScale - 1f) * p else 1f
        val d = if (motionEnabled) drag.value else Offset.Zero
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val ax = abs(d.x) / w
        val ay = abs(d.y) / h
        scaleX = (base * (1f + ax * 0.9f - ay * 0.35f)).coerceIn(0.85f, 1.3f)
        scaleY = (base * (1f + ay * 0.9f - ax * 0.35f)).coerceIn(0.85f, 1.3f)
        translationX = d.x * 0.6f
        translationY = d.y * 0.6f
    }

    val clipped = stretched.clip(shape)
    val sdkInt = Build.VERSION.SDK_INT
    val surface = when {
        style == LgLiquidGlassStyle.Transparent -> clipped
        effectiveBackdrop != null && sdkInt >= Build.VERSION_CODES.S -> {
            val blurDp = blurRadius.coerceAtMost(26.dp)
            clipped
                .semantics { lgGlassBlurClipped = true }
                .drawPlainBackdrop(
                    backdrop = effectiveBackdrop,
                    shape = { shape },
                    effects = {
                        if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
                            vibrancy()
                        }
                        blur(blurDp.toPx())
                    },
                    onDrawSurface = {
                        if (fillColor.alpha > 0f) {
                            drawRect(fillColor)
                        }
                    },
                )
        }
        else -> clipped.background(fallbackFillColor ?: fillColor)
    }

    val drawGlass = style == LgLiquidGlassStyle.Glass
    val decorated = surface.drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val rim = rimIntensity.coerceIn(0f, 2f)
        val amb = Color.White.copy(alpha = (0.16f * rim).coerceAtMost(1f))
        val kick = Color.White.copy(alpha = (0.42f * rim).coerceAtMost(1f))
        val key = Color.White.copy(alpha = (0.95f * rim).coerceAtMost(1f))
        // sweepGradient 0° = 3 点钟方向、顺时针；光源 120°（左上）≈ 240°，反向 kick ≈ 60°（右下）
        val rimBrush = Brush.sweepGradient(
            0.00f to amb,
            0.08f to amb,
            0.167f to kick,
            0.25f to amb,
            0.53f to amb,
            0.667f to key,
            0.80f to amb,
            1.00f to amb,
            center = Offset(size.width / 2f, size.height / 2f),
        )
        val rimStroke = Stroke(width = 1.2.dp.toPx())
        val fresnelOuter = Stroke(width = 7.dp.toPx())
        val fresnelInner = Stroke(width = 3.dp.toPx())
        val fresnelOuterColor = Color.White.copy(alpha = 0.035f * rim)
        val fresnelInnerColor = Color.White.copy(alpha = 0.05f * rim)
        val glowBase = max(size.width, size.height) * 0.75f * glowRadius
        onDrawWithContent {
            val g = glow.value
            if (drawGlass) {
                if (g > 0f) {
                    drawOutline(outline, Color.White.copy(alpha = 0.07f * g))
                }
                if (rim > 0f) {
                    drawOutline(outline, fresnelOuterColor, style = fresnelOuter)
                    drawOutline(outline, fresnelInnerColor, style = fresnelInner)
                }
            }
            if (g > 0f && enabled) {
                val t = touch.value
                val c = if (t.isSpecified) t else center
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(glowColor.copy(alpha = glowColor.alpha * g), Color.Transparent),
                        center = c,
                        radius = glowBase.coerceAtLeast(1f),
                    ),
                    radius = glowBase,
                    center = c,
                )
            }
            drawContent()
            if (drawGlass && rim > 0f) {
                drawOutline(outline, rimBrush, style = rimStroke)
            }
        }
    }

    decorated
        .pointerInput(enabled, motionEnabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Final)
                touch.value = down.position
                val origin = down.position
                scope.launch { glow.animateTo(1f, tween(durationMillis = 50)) }
                scope.launch {
                    press.animateTo(
                        1f,
                        if (motionEnabled) spring(dampingRatio = 0.6f, stiffness = 700f) else tween(80),
                    )
                }
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) break
                    // 父级滚动吃掉了移动 → 视为取消，立即回弹
                    if (change.isConsumed && change.positionChange() != Offset.Zero) break
                    touch.value = change.position
                    if (motionEnabled) {
                        val delta = change.position - origin
                        val target = Offset(rubber(delta.x), rubber(delta.y))
                        scope.launch { drag.snapTo(target) }
                    }
                }
                release()
            }
        }
        .clickable(
            interactionSource = source,
            indication = null,
            enabled = enabled,
            role = role,
            onClickLabel = onClickLabel,
            onClick = onClick,
        )
}

/**
 * 液态玻璃图标圆钮（对应参考库 GlassIconButton），可传任意图标内容。
 */
@Composable
fun LgLiquidGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    shape: Shape = CircleShape,
    fillColor: Color = LgLiquidGlassDefaults.ClearFill,
    style: LgLiquidGlassStyle = LgLiquidGlassStyle.Glass,
    backdrop: Backdrop? = null,
    inheritBackdrop: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(size)
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = shape,
                enabled = enabled,
                style = style,
                fillColor = fillColor,
                backdrop = backdrop,
                inheritBackdrop = inheritBackdrop,
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

/**
 * 便捷重载：drawable 图标的液态玻璃圆钮。
 */
@Composable
fun LgLiquidGlassIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    iconTint: Color = Color.White,
    enabled: Boolean = true,
    fillColor: Color = LgLiquidGlassDefaults.ClearFill,
    style: LgLiquidGlassStyle = LgLiquidGlassStyle.Glass,
    backdrop: Backdrop? = null,
    inheritBackdrop: Boolean = true,
) {
    LgLiquidGlassIconButton(
        onClick = onClick,
        modifier = modifier,
        size = size,
        enabled = enabled,
        fillColor = fillColor,
        style = style,
        backdrop = backdrop,
        inheritBackdrop = inheritBackdrop,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize),
        )
    }
}
