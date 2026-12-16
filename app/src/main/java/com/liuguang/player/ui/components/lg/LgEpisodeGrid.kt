package com.liuguang.player.ui.components.lg

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.SeriesEpisodePickerPolicy
import com.liuguang.player.data.TimeTicks
import com.liuguang.player.ui.theme.LgHapticType
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberLgHaptics
import com.liuguang.player.ui.theme.tabularNums

/**
 * 番剧选集数字方块网格（DESIGN.md + 0.2.0 番剧选集规范）。
 * - 多季时顶部显示分段控件切季（1 季不显示）；
 * - 单季超过 30 集时显示“1-30 / 31-60 …”分段；
 * - 每行 6 个数字方块（约 52x40dp，圆角 r.s），已看完变暗（label3），正在看/当前播放高亮（tint 描边 + 底部细进度条）；
 * - 支持点击直接播放、长按回调查看单集详情。
 */
@Composable
fun LgEpisodePickerSection(
    episodes: List<EmbyItem>,
    onSelectEpisode: (EmbyItem) -> Unit,
    modifier: Modifier = Modifier,
    activeEpisodeId: String? = null,
    onLongPressEpisode: ((EmbyItem) -> Unit)? = null,
    columns: Int = 6,
) {
    if (episodes.isEmpty()) return

    val groupedBySeason = remember(episodes) {
        episodes.groupBy { it.parentIndexNumber ?: 1 }.toSortedMap()
    }
    val seasonNumbers = remember(groupedBySeason) { groupedBySeason.keys.toList() }
    val initialSeasonIndex = remember(seasonNumbers, activeEpisodeId, episodes) {
        val activeSeason = activeEpisodeId?.let { id ->
            episodes.firstOrNull { it.id == id }?.parentIndexNumber ?: 1
        }
        val idx = activeSeason?.let { seasonNumbers.indexOf(it) } ?: -1
        if (idx >= 0) idx else 0
    }
    var selectedSeasonIdx by remember(seasonNumbers) { mutableIntStateOf(initialSeasonIndex) }
    val currentSeasonNum = seasonNumbers.getOrElse(selectedSeasonIdx) { seasonNumbers.first() }
    val seasonEpisodes = groupedBySeason[currentSeasonNum].orEmpty()

    val pageRanges = remember(seasonEpisodes.size) {
        SeriesEpisodePickerPolicy.buildPageRanges(seasonEpisodes.size)
    }
    var selectedPageIdx by remember(currentSeasonNum, pageRanges.size) { mutableIntStateOf(0) }
    val visibleEpisodes = remember(seasonEpisodes, pageRanges, selectedPageIdx) {
        if (pageRanges.isEmpty()) {
            seasonEpisodes
        } else {
            val range = pageRanges[selectedPageIdx.coerceIn(0, pageRanges.lastIndex)]
            seasonEpisodes.subList(range.startIndex, range.endExclusive)
        }
    }
    val baseOrdinal = if (pageRanges.isEmpty()) {
        0
    } else {
        pageRanges[selectedPageIdx.coerceIn(0, pageRanges.lastIndex)].startIndex
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LgSpacing.s12),
    ) {
        if (seasonNumbers.size > 1) {
            LgSegmentedControl(
                options = seasonNumbers.map { "第 ${it} 季" },
                selectedIndex = selectedSeasonIdx,
                onSelect = { selectedSeasonIdx = it },
            )
        }

        if (pageRanges.isNotEmpty()) {
            LgSegmentedControl(
                options = pageRanges.map { it.label },
                selectedIndex = selectedPageIdx.coerceIn(0, pageRanges.lastIndex),
                onSelect = { selectedPageIdx = it },
            )
        }

        val rows = remember(visibleEpisodes, columns) {
            visibleEpisodes.chunked(columns.coerceAtLeast(1))
        }
        Column(verticalArrangement = Arrangement.spacedBy(LgSpacing.s8)) {
            rows.forEachIndexed { rowIdx, rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
                ) {
                    rowItems.forEachIndexed { colIdx, ep ->
                        val fallbackNum = baseOrdinal + rowIdx * columns + colIdx + 1
                        LgEpisodeNumberTile(
                            episode = ep,
                            numberText = (ep.indexNumber ?: fallbackNum).toString(),
                            isCurrent = ep.id == activeEpisodeId,
                            onClick = { onSelectEpisode(ep) },
                            onLongClick = onLongPressEpisode?.let { cb -> { cb(ep) } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LgEpisodeNumberTile(
    episode: EmbyItem,
    numberText: String,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val haptics = rememberLgHaptics()
    val interactionSource = remember { MutableInteractionSource() }

    val played = episode.userData?.played == true
    val posTicks = episode.userData?.playbackPositionTicks ?: 0L
    val totalTicks = episode.runTimeTicks ?: 0L
    val inProgress = !played && posTicks >= TimeTicks.TICKS_PER_SECOND
    val progressFrac = if (inProgress && totalTicks > 0L) {
        (posTicks.toFloat() / totalTicks.toFloat()).coerceIn(0.05f, 1f)
    } else {
        0f
    }
    val highlight = isCurrent || inProgress

    val borderMod = if (highlight) {
        Modifier.border(width = 1.5.dp, color = colors.tint, shape = LgTheme.shapes.s)
    } else {
        Modifier
    }
    val textColor = when {
        highlight -> colors.tint
        played -> colors.label3
        else -> colors.label
    }

    Box(
        modifier = modifier
            .height(42.dp)
            .lgPressScale(interactionSource = interactionSource)
            .clip(LgTheme.shapes.s)
            .background(if (isCurrent) colors.tintSoft else colors.bgElevated2)
            .then(borderMod)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick?.let { cb ->
                    {
                        haptics.perform(LgHapticType.LongPress)
                        cb()
                    }
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = numberText,
            style = LgTheme.type.subhead.tabularNums().copy(
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = textColor,
            maxLines = 1,
        )
        if (progressFrac > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(colors.fill),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = progressFrac
                        }
                        .background(colors.tint),
                )
            }
        }
    }
}
