package com.liuguang.player.ui.theme

import android.content.Context
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/**
 * 流光播放器统一动效参数与降级策略（DESIGN.md §8 / §10）。
 */
object LgMotion {
    const val SPRING_SNAPPY_DAMPING: Float = 0.85f
    const val SPRING_SNAPPY_STIFFNESS: Float = 700f

    const val SPRING_STANDARD_DAMPING: Float = 0.9f
    const val SPRING_STANDARD_STIFFNESS: Float = 380f

    const val SPRING_BOUNCY_DAMPING: Float = 0.6f
    const val SPRING_BOUNCY_STIFFNESS: Float = 500f

    const val FADE_FAST_MS: Int = 150

    /** 按下回弹、开关、分段控件 */
    fun <T> springSnappy(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = SPRING_SNAPPY_DAMPING,
        stiffness = SPRING_SNAPPY_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    /** 页面转场、弹层出入 */
    fun <T> springStandard(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = SPRING_STANDARD_DAMPING,
        stiffness = SPRING_STANDARD_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    /** 仅用于小惊喜（数字跳动、图标弹一下） */
    fun <T> springBouncy(visibilityThreshold: T? = null): SpringSpec<T> = spring(
        dampingRatio = SPRING_BOUNCY_DAMPING,
        stiffness = SPRING_BOUNCY_STIFFNESS,
        visibilityThreshold = visibilityThreshold,
    )

    /** 标签切换、提示淡出 */
    fun <T> fadeFast(): TweenSpec<T> = tween(
        durationMillis = FADE_FAST_MS,
        easing = FastOutSlowInEasing,
    )

    /**
     * 纯函数判断：系统动画缩放为 0、开启省电模式或正在播放视频时，关闭装饰性动画。
     */
    fun isDecorativeMotionEnabled(
        animatorDurationScale: Float,
        isPowerSaveMode: Boolean,
        isPlaybackActive: Boolean = false,
    ): Boolean {
        if (isPowerSaveMode || isPlaybackActive) return false
        if (animatorDurationScale.isNaN() || animatorDurationScale <= 0f) return false
        return true
    }

    internal fun readSystemDecorativeMotionEnabled(
        context: Context,
        isPlaybackActive: Boolean = false,
    ): Boolean {
        val scale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        val powerSave = runCatching {
            (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        }.getOrDefault(false)
        return isDecorativeMotionEnabled(
            animatorDurationScale = scale,
            isPowerSaveMode = powerSave,
            isPlaybackActive = isPlaybackActive,
        )
    }
}

/**
 * 可选的局部覆盖（例如测试或播放页场景强制关闭装饰动画）。null 表示跟随系统设置。
 */
val LocalLgDecorativeMotionEnabled = staticCompositionLocalOf<Boolean?> { null }

/**
 * 返回当前是否允许运行装饰性动画（DESIGN.md §8 / §10）。
 * 当系统动画缩放为 0 或开启省电模式时返回 false，并在页面恢复可见（ON_RESUME）时自动重查。
 */
@Composable
fun rememberDecorativeMotionEnabled(isPlaybackActive: Boolean = false): Boolean {
    val override = LocalLgDecorativeMotionEnabled.current
    if (override != null) {
        return override && !isPlaybackActive
    }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var enabled by remember(context, isPlaybackActive) {
        mutableStateOf(LgMotion.readSystemDecorativeMotionEnabled(context, isPlaybackActive))
    }

    DisposableEffect(lifecycleOwner, context, isPlaybackActive) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                enabled = LgMotion.readSystemDecorativeMotionEnabled(context, isPlaybackActive)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    return enabled
}
