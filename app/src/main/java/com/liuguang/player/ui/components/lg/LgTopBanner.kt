package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class LgBannerTone {
    Info,
    Success,
    Warning,
    Danger,
}

@Immutable
data class LgBannerMessage(
    val id: Long,
    val text: String,
    val tone: LgBannerTone = LgBannerTone.Info,
    val durationMillis: Long = LG_BANNER_DEFAULT_DURATION_MS,
)

const val LG_BANNER_DEFAULT_DURATION_MS: Long = 2_000L

/**
 * 顶部横幅提示状态控制器（纯逻辑可单测自动收回计时）。
 */
@Stable
class LgBannerState(
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
) {
    private var nextId: Long = 1L

    var current by mutableStateOf<LgBannerMessage?>(null)
        private set

    var shownAtMillis: Long = 0L
        private set

    fun show(
        text: String,
        tone: LgBannerTone = LgBannerTone.Info,
        durationMillis: Long = LG_BANNER_DEFAULT_DURATION_MS,
    ): LgBannerMessage {
        val safeDuration = durationMillis.coerceAtLeast(0L)
        val message = LgBannerMessage(
            id = nextId++,
            text = text,
            tone = tone,
            durationMillis = safeDuration,
        )
        shownAtMillis = clockMillis()
        current = message
        return message
    }

    fun dismiss(expectedId: Long? = null) {
        val active = current ?: return
        if (expectedId == null || active.id == expectedId) {
            current = null
        }
    }

    /**
     * 计算距离自动收回还剩多少毫秒；若无消息或已到期则返回 0。
     */
    fun remainingAutoDismissMillis(nowMillis: Long = clockMillis()): Long {
        val active = current ?: return 0L
        val elapsed = (nowMillis - shownAtMillis).coerceAtLeast(0L)
        return (active.durationMillis - elapsed).coerceAtLeast(0L)
    }

    /**
     * 检查当前时间是否已到达自动收回时间点；若到期则自动清空并返回 true。
     */
    fun autoDismissIfExpired(nowMillis: Long = clockMillis()): Boolean {
        val active = current ?: return false
        if (remainingAutoDismissMillis(nowMillis) <= 0L) {
            dismiss(active.id)
            return true
        }
        return false
    }
}

@Composable
fun rememberLgBannerState(): LgBannerState = remember { LgBannerState() }

val LocalLgBannerState = staticCompositionLocalOf<LgBannerState?> { null }

/**
 * 顶部灵动岛风格轻提示横幅（DESIGN.md §6.12 / §8）。
 * 默认 2 秒自动收回，替代 Android 默认 Toast；出入动画仅改 graphicsLayer。
 */
@Composable
fun LgTopBannerHost(
    state: LgBannerState,
    modifier: Modifier = Modifier,
) {
    val active = state.current
    val motionEnabled = rememberDecorativeMotionEnabled()
    val slideOffsetPx = with(LocalDensity.current) { -48.dp.toPx() }
    val translateY = remember { Animatable(slideOffsetPx) }
    val alpha = remember { Animatable(0f) }

    LaunchedEffect(active?.id) {
        if (active == null) return@LaunchedEffect

        if (motionEnabled) {
            translateY.snapTo(slideOffsetPx)
            alpha.snapTo(0f)
            launch { alpha.animateTo(1f, LgMotion.fadeFast()) }
            translateY.animateTo(0f, LgMotion.springStandard())
        } else {
            translateY.snapTo(0f)
            alpha.snapTo(1f)
        }

        if (active.durationMillis > 0L) {
            delay(active.durationMillis)
        }

        if (motionEnabled) {
            launch { translateY.animateTo(slideOffsetPx, LgMotion.fadeFast()) }
            alpha.animateTo(0f, LgMotion.fadeFast())
        }
        state.dismiss(expectedId = active.id)
    }

    if (active != null) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(top = LgSpacing.s8, start = LgSpacing.pageHorizontal, end = LgSpacing.pageHorizontal),
            contentAlignment = Alignment.TopCenter,
        ) {
            LgTopBannerPill(
                message = active,
                modifier = Modifier.graphicsLayer {
                    translationY = translateY.value
                    this.alpha = alpha.value
                },
            )
        }
    }
}

@Composable
private fun LgTopBannerPill(
    message: LgBannerMessage,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val dotColor = when (message.tone) {
        LgBannerTone.Info -> colors.tint
        LgBannerTone.Success -> colors.success
        LgBannerTone.Warning -> colors.warning
        LgBannerTone.Danger -> colors.danger
    }

    Row(
        modifier = modifier
            .lgGlassSurface(
                shape = LgTheme.shapes.full,
                fillColor = colors.glassFillLight,
                borderColor = colors.glassBorderLight,
                topHighlightColor = colors.glassHighlightStrong,
                blurRadius = 24.dp,
                backdrop = LocalLgBackdrop.current,
                fallbackFillColor = LgGlassFallbackCardFill,
                api31BackdropColor = LgGlassApi31NavBackdrop,
            )
            .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s8),
        horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(LgSpacing.s8)
                .clip(LgTheme.shapes.full)
                .background(dotColor),
        )
        Text(
            text = message.text,
            style = LgTheme.type.footnote,
            color = colors.label,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun LgTopBannerPreview() {
    LgTheme {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.s16),
            contentAlignment = Alignment.Center,
        ) {
            LgTopBannerPill(
                message = LgBannerMessage(id = 1L, text = "已切换到主线线路", tone = LgBannerTone.Success),
            )
        }
    }
}
