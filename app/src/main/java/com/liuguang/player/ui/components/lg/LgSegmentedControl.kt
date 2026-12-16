package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liuguang.player.ui.theme.LgHapticType
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.rememberLgHaptics

/**
 * 分段控件纯选中逻辑（便于单元测试验证边界与去重）。
 */
object LgSegmentedLogic {
    fun clampIndex(index: Int, count: Int): Int {
        if (count <= 0) return -1
        return index.coerceIn(0, count - 1)
    }

    /**
     * 计算点击 [targetIndex] 后的新选中索引；如果无效或与当前索引相同，返回 null 表示不触发变更。
     */
    fun resolveSelectionChange(currentIndex: Int, targetIndex: Int, count: Int): Int? {
        if (count <= 0) return null
        val clampedCurrent = clampIndex(currentIndex, count)
        val clampedTarget = clampIndex(targetIndex, count)
        return if (clampedTarget != clampedCurrent) clampedTarget else null
    }
}

/**
 * 分段控件（DESIGN.md §6.6 / §8 / §10）。
 * - fill 底胶囊，选中块为 bgElevated2，通过 graphicsLayer.translationX 弹簧滑动；
 * - 不对 padding/size 做动画。
 */
@Composable
fun LgSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return

    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val haptics = rememberLgHaptics()
    val safeSelected = LgSegmentedLogic.clampIndex(selectedIndex, options.size)

    var innerWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val segmentWidthPx = if (options.isNotEmpty()) innerWidthPx.toFloat() / options.size else 0f
    val segmentWidthDp = with(density) { segmentWidthPx.toDp() }

    val animatedIndexState = animateFloatAsState(
        targetValue = safeSelected.toFloat(),
        animationSpec = LgMotion.springSnappy(),
        label = "lgSegmentedIndex",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = LgSpacing.minTouchTarget)
            .clip(LgTheme.shapes.full)
            .background(colors.fill)
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .onSizeChanged { innerWidthPx = it.width },
        ) {
            if (innerWidthPx > 0) {
                Box(
                    modifier = Modifier
                        .width(segmentWidthDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            val effectiveIndex = if (motionEnabled) animatedIndexState.value else safeSelected.toFloat()
                            translationX = effectiveIndex * segmentWidthPx
                            val delta = kotlin.math.abs(safeSelected.toFloat() - effectiveIndex).coerceAtMost(1f)
                            scaleX = if (motionEnabled && delta > 0.02f) 1f + delta * 0.14f else 1f
                            scaleY = if (motionEnabled && delta > 0.02f) 1f - delta * 0.08f else 1f
                        }
                        .clip(LgTheme.shapes.full)
                        .background(colors.bgElevated2),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                options.forEachIndexed { index, label ->
                    val isSelected = index == safeSelected
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = interactionSource,
                                indication = null,
                                role = Role.Tab,
                                onClick = {
                                    val next = LgSegmentedLogic.resolveSelectionChange(
                                        currentIndex = safeSelected,
                                        targetIndex = index,
                                        count = options.size,
                                    )
                                    if (next != null) {
                                        haptics.perform(LgHapticType.Tick)
                                        onSelect(next)
                                    }
                                },
                            )
                            .padding(horizontal = LgSpacing.s8),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = LgTheme.type.footnote.copy(
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (isSelected) colors.label else colors.label2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun LgSegmentedControlPreview() {
    LgTheme {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.pageHorizontal),
        ) {
            LgSegmentedControl(
                options = listOf("适应", "铺满", "拉伸"),
                selectedIndex = 0,
                onSelect = {},
            )
        }
    }
}
