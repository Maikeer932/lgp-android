package com.liuguang.player.ui.components.lg

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liuguang.player.R
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Immutable
data class LgBottomBarItem(
    val id: String,
    val label: String,
    @DrawableRes val iconOutlineRes: Int,
    @DrawableRes val iconFilledRes: Int,
)

/**
 * 0.2.2 底部导航栏滚动收缩状态控制器：
 * - 向下滚动时收窄为仅图标紧凑形态；
 * - 向上滚动或停止滚动 1 秒后自动恢复完整形态。
 */
@Stable
class LgBottomBarCollapseState {
    var collapsed by mutableStateOf(false)
        private set

    private var restoreJob: Job? = null

    fun onScrollDelta(deltaY: Float, scope: kotlinx.coroutines.CoroutineScope) {
        if (deltaY > 12f) {
            collapsed = true
            restoreJob?.cancel()
            restoreJob = scope.launch {
                delay(1_000L)
                collapsed = false
            }
        } else if (deltaY < -8f) {
            restoreJob?.cancel()
            collapsed = false
        }
    }

    fun expand() {
        restoreJob?.cancel()
        collapsed = false
    }
}

val LocalLgBottomBarCollapseState = staticCompositionLocalOf<LgBottomBarCollapseState?> { null }

/**
 * 0.2.2 液态玻璃悬浮胶囊导航栏：
 * - Kyant Backdrop 1.0.6 真实背景取样（API 33+ vibrancy+blur+lens，API 31-32 blur，API <= 30 保底）；
 * - 选中指示器为独立「液态水滴」：切换标签时弹簧滑动并横向拉伸形变、到位回弹；
 * - 支持在导航栏上按住水平拖动，水滴略微放大并跟手滑动，松手落入最近标签；
 * - 支持向下滚动收窄为紧凑图标胶囊，上滑或停滚 1 秒恢复（全部仅用 graphicsLayer，不触发重排）。
 */
@Composable
fun LgBottomBar(
    items: List<LgBottomBarItem>,
    selectedId: String,
    onSelect: (LgBottomBarItem) -> Unit,
    modifier: Modifier = Modifier,
    warmTint: Boolean = false,
    collapsed: Boolean = false,
    onSearchClick: (() -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val colors = LgTheme.colors
    val backdrop = LocalLgBackdrop.current
    val motionEnabled = rememberDecorativeMotionEnabled()
    val scrimBase = if (warmTint) colors.navScrimWarm else colors.navScrimCool
    val scope = rememberCoroutineScope()

    val selectedIndex = items.indexOfFirst { it.id == selectedId }.coerceAtLeast(0)
    var innerWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val tabWidthPx = if (items.isNotEmpty() && innerWidthPx > 0) {
        innerWidthPx.toFloat() / items.size.toFloat()
    } else {
        0f
    }
    val tabWidthDp = with(density) { tabWidthPx.toDp() }

    val dropletPos = remember { Animatable(selectedIndex.toFloat()) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, motionEnabled) {
        if (!isDragging) {
            if (motionEnabled) {
                dropletPos.animateTo(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = LgMotion.springBouncy(),
                )
            } else {
                dropletPos.snapTo(selectedIndex.toFloat())
            }
        }
    }

    val collapseProgress by animateFloatAsState(
        targetValue = if (collapsed) 1f else 0f,
        animationSpec = if (motionEnabled) LgMotion.springStandard() else LgMotion.fadeFast(),
        label = "lgBottomBarCollapse",
    )

    val effectivePos = if (isDragging) dragFraction else dropletPos.value
    val targetDelta = abs(selectedIndex.toFloat() - effectivePos).coerceAtMost(1f)
    val dropletScaleX = if (motionEnabled) {
        when {
            isDragging -> 1.08f
            targetDelta > 0.02f -> 1f + (targetDelta * 0.24f)
            else -> 1f
        }
    } else {
        1f
    }
    val dropletScaleY = if (motionEnabled) {
        when {
            isDragging -> 1.06f
            targetDelta > 0.02f -> 1f - (targetDelta * 0.12f)
            else -> 1f
        }
    } else {
        1f
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        // 底部 130dp 渐暗
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(130.dp)
                .background(
                    Brush.verticalGradient(
                        0f to scrimBase.copy(alpha = 0f),
                        0.72f to scrimBase.copy(alpha = 0.85f),
                        1f to scrimBase.copy(alpha = 0.94f),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    start = if (onSearchClick != null) 18.dp else 32.dp,
                    end = if (onSearchClick != null) 18.dp else 32.dp,
                    bottom = 24.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(60.dp)
                    .lgGlassSurface(
                        shape = RoundedCornerShape(30.dp),
                        fillColor = Color.White.copy(alpha = 0.13f),
                        borderColor = Color.White.copy(alpha = 0.24f),
                        topHighlightColor = Color.White.copy(alpha = 0.36f),
                        blurRadius = 26.dp,
                        backdrop = backdrop,
                        refractionHeight = 20.dp,
                        refractionAmount = 34.dp,
                        pressed = isDragging,
                        highlightXFraction = if (items.size > 1) {
                            ((effectivePos + 0.5f) / items.size.toFloat()).coerceIn(0.15f, 0.85f)
                        } else {
                            0.5f
                        },
                        shadowElevation = 14.dp,
                        fallbackFillColor = LgGlassFallbackNavFill,
                        api31BackdropColor = LgGlassApi31NavBackdrop,
                    )
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .onSizeChanged { innerWidthPx = it.width }
                    .pointerInput(items) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                if (tabWidthPx > 0f) {
                                    isDragging = true
                                    dragFraction = ((offset.x / tabWidthPx) - 0.5f)
                                        .coerceIn(0f, (items.size - 1).toFloat())
                                }
                            },
                            onHorizontalDrag = { change, _ ->
                                if (tabWidthPx > 0f) {
                                    change.consume()
                                    dragFraction = ((change.position.x / tabWidthPx) - 0.5f)
                                        .coerceIn(0f, (items.size - 1).toFloat())
                                }
                            },
                            onDragEnd = {
                                val target = dragFraction.roundToInt().coerceIn(0, items.lastIndex)
                                isDragging = false
                                scope.launch {
                                    if (motionEnabled) {
                                        dropletPos.snapTo(dragFraction)
                                        dropletPos.animateTo(target.toFloat(), LgMotion.springBouncy())
                                    } else {
                                        dropletPos.snapTo(target.toFloat())
                                    }
                                }
                                if (target != selectedIndex) {
                                    onSelect(items[target])
                                }
                            },
                            onDragCancel = {
                                isDragging = false
                                scope.launch {
                                    if (motionEnabled) {
                                        dropletPos.animateTo(selectedIndex.toFloat(), LgMotion.springBouncy())
                                    } else {
                                        dropletPos.snapTo(selectedIndex.toFloat())
                                    }
                                }
                            },
                        )
                    },
            ) {
                // 液态水滴选中指示器（仅 graphicsLayer 平移与拉伸）
                if (innerWidthPx > 0) {
                    val pillShape = RoundedCornerShape(25.dp)
                    Box(
                        modifier = Modifier
                            .width(tabWidthDp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationX = effectivePos * tabWidthPx
                                scaleX = dropletScaleX
                                scaleY = dropletScaleY
                            }
                            .clip(pillShape)
                            .background(colors.glassFillActive)
                            .drawWithContent {
                                drawContent()
                                val strokePx = 1.dp.toPx()
                                val inset = 14.dp.toPx().coerceAtMost(size.width * 0.25f)
                                drawLine(
                                    color = Color.White.copy(alpha = 0.26f),
                                    start = Offset(inset, strokePx * 0.5f),
                                    end = Offset(size.width - inset, strokePx * 0.5f),
                                    strokeWidth = strokePx,
                                )
                            },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items.forEach { item ->
                        val selected = item.id == selectedId
                        LgFloatingNavTab(
                            item = item,
                            selected = selected,
                            warmTint = warmTint,
                            labelAlpha = (1f - collapseProgress * 1.4f).coerceIn(0f, 1f),
                            onClick = { onSelect(item) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
            if (onSearchClick != null) {
                val searchInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .lgLiquidGlassButton(
                            onClick = onSearchClick,
                            shape = CircleShape,
                            fillColor = Color.White.copy(alpha = 0.13f),
                            fallbackFillColor = LgGlassFallbackNavFill,
                            blurRadius = 26.dp,
                            backdrop = backdrop,
                            inheritBackdrop = false,
                            rimIntensity = 1.1f,
                            interactionSource = searchInteraction,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lg_search),
                        contentDescription = "搜索",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun LgFloatingNavTab(
    item: LgBottomBarItem,
    selected: Boolean,
    warmTint: Boolean,
    labelAlpha: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val iconScale = remember { Animatable(1f) }
    val interactionSource = remember { MutableInteractionSource() }

    LaunchedEffect(selected, motionEnabled) {
        if (selected && motionEnabled) {
            iconScale.snapTo(0.86f)
            iconScale.animateTo(1f, animationSpec = LgMotion.springBouncy())
        } else {
            iconScale.snapTo(1f)
        }
    }

    val iconTint = when {
        selected -> Color.White
        warmTint -> colors.warmLabel.copy(alpha = 0.70f)
        else -> colors.label3
    }
    val textColor = when {
        selected -> Color.White
        warmTint -> colors.warmLabel.copy(alpha = 0.70f)
        else -> colors.label2
    }
    val iconRes = if (selected) item.iconFilledRes else item.iconOutlineRes

    Column(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = item.label,
            tint = iconTint,
            modifier = Modifier
                .size(24.dp)
                .graphicsLayer {
                    scaleX = iconScale.value
                    scaleY = iconScale.value
                    translationY = (1f - labelAlpha) * 6.dp.toPx()
                },
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = item.label,
            style = LgTheme.type.caption2.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = textColor,
            maxLines = 1,
            modifier = Modifier.graphicsLayer {
                alpha = labelAlpha
            },
        )
    }
}

@Composable
internal fun LgBottomBarPreview() {
    LgTheme {
        val items = listOf(
            LgBottomBarItem("home", "首页", R.drawable.ic_lg_home_outline, R.drawable.ic_lg_home_filled),
            LgBottomBarItem("rooms", "房间", R.drawable.ic_lg_rooms_outline, R.drawable.ic_lg_rooms_filled),
            LgBottomBarItem("settings", "设置", R.drawable.ic_lg_settings_outline, R.drawable.ic_lg_settings_filled),
        )
        LgBottomBar(items = items, selectedId = "home", onSelect = {})
    }
}
