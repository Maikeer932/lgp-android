package com.liuguang.player.ui.player

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.liuguang.player.R
import com.liuguang.player.data.TimeTicks
import com.liuguang.player.ui.components.lg.LgGlassFallbackSheetFill
import com.liuguang.player.ui.components.lg.LgGroupedRow
import com.liuguang.player.ui.components.lg.LgGroupedSection
import com.liuguang.player.ui.components.lg.LgRowTrailing
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.components.lg.lgPressScale
import com.liuguang.player.ui.theme.LgColors
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.components.lg.LgLiquidGlassIconButton
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.theme.tabularNums
import kotlin.math.roundToInt

/**
 * 播放页液态玻璃圆钮（0.5.0：参考 liquid_glass_widgets GlassIconButton；绝不开启实时模糊，
 * 只用半透明填充 + 120° 方向光边 + 触点辉光 + 1.05 拉伸回弹）。
 */
@Composable
fun PlayerGlassCircleButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    iconTint: Color = Color.White,
    darkBacking: Boolean = false,
) {
    LgLiquidGlassIconButton(
        iconRes = iconRes,
        contentDescription = contentDescription,
        onClick = onClick,
        modifier = modifier,
        size = size,
        iconSize = iconSize,
        iconTint = iconTint,
        fillColor = if (darkBacking) Color.Black.copy(alpha = 0.50f) else Color.White.copy(alpha = 0.14f),
        inheritBackdrop = false,
    )
}

/**
 * 播放页液态玻璃胶囊按钮（如「选集」/「切换线路」等轻操作）。
 */
@Composable
fun PlayerGlassPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    val colors = LgTheme.colors
    Box(
        modifier = modifier
            .height(36.dp)
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = RoundedCornerShape(18.dp),
                fillColor = if (highlighted) colors.tintSoft else Color.White.copy(alpha = 0.14f),
                inheritBackdrop = false,
            )
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = LgTheme.type.footnote.copy(fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium),
            color = if (highlighted) colors.tint else Color.White,
            maxLines = 1,
        )
    }
}

/**
 * 0.2.1.4 画面比例切换中心提示小胶囊（淡入淡出 1 秒）。
 */
@Composable
fun PlayerAspectToastPill(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color.Black.copy(alpha = 0.56f))
            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = LgTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold),
            color = Color.White,
            maxLines = 1,
        )
    }
}

/**
 * 0.2.1.4 播放页底部液态玻璃进度条托盘（无实时模糊）：
 * - 离底 16dp、左右 24dp，黑 35% 填 + 白 10% 描边；
 * - 轨道高 6dp（白 18%）、已缓冲段白 32%、已播放段白 92%；
 * - 拖动圆点 16dp 白色轻投影，拖动时放大至 22dp 并在上方显示时间气泡；
 * - 左右时间 13sp 等宽数字。
 */
@Composable
fun PlayerGlassSeekTray(
    positionSec: Float,
    durationSec: Float,
    bufferedSec: Float = 0f,
    isSeeking: Boolean = false,
    enabled: Boolean = true,
    onSeekPreview: (Float) -> Unit = {},
    onSeekCommit: (Float) -> Unit = {},
    modifier: Modifier = Modifier,
    showTransportControls: Boolean = false,
    isPlaying: Boolean = false,
    transportTint: Color = Color.White,
    onSeekBack: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onSeekForward: () -> Unit = {},
    onRotate: () -> Unit,
) {
    val config = LocalConfiguration.current
    val compact = config.screenWidthDp < 540
    val rotate: @Composable () -> Unit = {
        PlayerGlassCircleButton(
            iconRes = R.drawable.ic_lg_rotate,
            contentDescription = if (config.orientation == Configuration.ORIENTATION_LANDSCAPE) "切换竖屏" else "切换横屏",
            onClick = onRotate,
        )
    }
    val transport: @Composable () -> Unit = {
        if (showTransportControls) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PlayerGlassCircleButton(
                    iconRes = R.drawable.ic_replay_10,
                    contentDescription = "后退",
                    onClick = onSeekBack,
                    size = 34.dp,
                    iconSize = 18.dp,
                    iconTint = transportTint,
                )
                PlayerGlassCircleButton(
                    iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_lg_play_filled,
                    contentDescription = if (isPlaying) "暂停" else "播放",
                    onClick = onTogglePlayPause,
                    size = 38.dp,
                    iconSize = 20.dp,
                    iconTint = transportTint,
                )
                PlayerGlassCircleButton(
                    iconRes = R.drawable.ic_forward_10,
                    contentDescription = "前进",
                    onClick = onSeekForward,
                    size = 34.dp,
                    iconSize = 18.dp,
                    iconTint = transportTint,
                )
            }
        }
    }
    val safeDuration = durationSec.coerceAtLeast(0f)
    val clampedPos = if (safeDuration > 0f) positionSec.coerceIn(0f, safeDuration) else 0f
    val playedFraction = if (safeDuration > 0f) (clampedPos / safeDuration).coerceIn(0f, 1f) else 0f
    val bufferedFraction = if (safeDuration > 0f) {
        bufferedSec.coerceIn(clampedPos, safeDuration) / safeDuration
    } else 0f

    var trackWidthPx by remember { mutableIntStateOf(0) }
    var dragPosSec by remember(clampedPos, isSeeking) { mutableFloatStateOf(clampedPos) }
    val trackHeight = if (isSeeking) 8.dp else 6.dp
    val trackCorner = if (isSeeking) 4.dp else 3.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (compact) {
            Box(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Box(Modifier.align(Alignment.Center)) { transport() }
                Box(Modifier.align(Alignment.CenterEnd)) { rotate() }
            }
        }
        // 拖动时上方显示时间气泡
        if (isSeeking && safeDuration > 0f) {
            Box(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Text(
                    text = TimeTicks.formatSeconds(clampedPos.toLong()),
                    style = LgTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                    color = Color.White,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.Black.copy(alpha = 0.42f))
                .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!compact) transport()
            Text(
                text = TimeTicks.formatSeconds(clampedPos.toLong()),
                color = Color.White,
                style = LgTheme.type.footnote.tabularNums(),
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
                    .onSizeChanged { trackWidthPx = it.width }
                    .pointerInput(enabled, safeDuration) {
                        if (!enabled || safeDuration <= 0f) return@pointerInput
                        detectTapGestures { offset ->
                            val w = trackWidthPx.coerceAtLeast(1).toFloat()
                            val target = ((offset.x / w).coerceIn(0f, 1f)) * safeDuration
                            onSeekPreview(target)
                            onSeekCommit(target)
                        }
                    }
                    .pointerInput(enabled, safeDuration) {
                        if (!enabled || safeDuration <= 0f) return@pointerInput
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val w = trackWidthPx.coerceAtLeast(1).toFloat()
                                dragPosSec = ((offset.x / w).coerceIn(0f, 1f)) * safeDuration
                                onSeekPreview(dragPosSec)
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val w = trackWidthPx.coerceAtLeast(1).toFloat()
                                dragPosSec = ((change.position.x / w).coerceIn(0f, 1f)) * safeDuration
                                onSeekPreview(dragPosSec)
                            },
                            onDragEnd = {
                                onSeekCommit(dragPosSec)
                            },
                            onDragCancel = {
                                onSeekCommit(dragPosSec)
                            },
                        )
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                // 0.4.17 极简无圆点纯白高对比灰三段轨道：未缓冲 15% / 已缓冲 48% / 已播放 96%
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(trackHeight)
                        .clip(RoundedCornerShape(trackCorner))
                        .background(Color.White.copy(alpha = 0.15f)),
                ) {
                    // 已缓冲段 白 48%
                    if (bufferedFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(bufferedFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(trackCorner))
                                .background(Color.White.copy(alpha = 0.48f)),
                        )
                    }
                    // 已播放段 白 96%
                    if (playedFraction > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(playedFraction)
                                .fillMaxHeight()
                                .clip(RoundedCornerShape(trackCorner))
                                .background(Color.White.copy(alpha = 0.96f)),
                        )
                    }
                }
            }

            Text(
                text = TimeTicks.formatSeconds(safeDuration.toLong()),
                color = Color.White.copy(alpha = 0.85f),
                style = LgTheme.type.footnote.tabularNums(),
            )
            if (!compact) rotate()
        }
    }
}

/**
 * 0.2.1.4 播放页主控件覆盖层（纯 UI，供 PlayerActivity 与 18_player_controls 截图复用）。
 */
@Composable
fun PlayerGlassControlsOverlay(
    title: String,
    isPlaying: Boolean,
    positionSec: Float,
    durationSec: Float,
    bufferedSec: Float = 0f,
    isSeeking: Boolean = false,
    isRestrictedMember: Boolean = false,
    showEpisodesButton: Boolean = false,
    speedLabel: String = "倍速",
    speedHighlighted: Boolean = false,
    showPipButton: Boolean = true,
    aspectToastLabel: String? = null,
    onBack: () -> Unit = {},
    onOpenEpisodes: () -> Unit = {},
    onOpenSpeed: () -> Unit = {},
    onOpenSubtitles: () -> Unit = {},
    onOpenAudio: () -> Unit = {},
    onRotate: () -> Unit = {},
    onCycleAspect: () -> Unit = {},
    onEnterPip: () -> Unit = {},
    onLock: () -> Unit = {},
    onSeekBack10: () -> Unit = {},
    onTogglePlayPause: () -> Unit = {},
    onSeekForward10: () -> Unit = {},
    onSeekPreview: (Float) -> Unit = {},
    onSeekCommit: (Float) -> Unit = {},
) {
    val colors = LgTheme.colors
    val transportTint = if (isRestrictedMember) colors.label3 else Color.White

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.playerScrim)
            .displayCutoutPadding(),
    ) {
        val compact = LocalConfiguration.current.screenWidthDp < 540
        val titleBar: @Composable RowScope.() -> Unit = {
            PlayerGlassCircleButton(
                iconRes = R.drawable.ic_lg_back,
                contentDescription = "返回",
                onClick = onBack,
                size = 44.dp,
                iconSize = 22.dp,
            )
            Text(
                text = title,
                color = Color.White,
                style = LgTheme.type.headline,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
        val tools: @Composable () -> Unit = {
            if (showEpisodesButton) {
                PlayerGlassPillButton(text = "选集", onClick = onOpenEpisodes)
            }
            PlayerGlassPillButton(
                text = speedLabel,
                onClick = onOpenSpeed,
                highlighted = speedHighlighted,
            )
            PlayerGlassCircleButton(
                iconRes = R.drawable.ic_subtitles,
                contentDescription = "字幕",
                onClick = onOpenSubtitles,
                size = 44.dp,
                iconSize = 21.dp,
            )
            PlayerGlassCircleButton(
                iconRes = R.drawable.ic_audiotrack,
                contentDescription = "音轨",
                onClick = onOpenAudio,
                size = 44.dp,
                iconSize = 21.dp,
            )
            PlayerGlassCircleButton(
                iconRes = R.drawable.ic_lg_aspect_ratio,
                contentDescription = "画面比例",
                onClick = onCycleAspect,
                size = 44.dp,
                iconSize = 21.dp,
            )
            if (showPipButton) {
                PlayerGlassCircleButton(
                    iconRes = R.drawable.ic_lg_pip,
                    contentDescription = "画中画",
                    onClick = onEnterPip,
                    size = 44.dp,
                    iconSize = 21.dp,
                )
            }
        }

        Column(
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                titleBar()
                if (!compact) tools()
            }
            if (compact) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) { tools() }
            }
        }

        // 左侧锁屏玻璃圆钮
        PlayerGlassCircleButton(
            iconRes = R.drawable.ic_lock_open,
            contentDescription = "锁定屏幕",
            onClick = onLock,
            size = 44.dp,
            iconSize = 21.dp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp),
        )

        // 画面比例 / 双击快进快退中心轻提示胶囊
        if (!aspectToastLabel.isNullOrBlank()) {
            PlayerAspectToastPill(
                label = aspectToastLabel,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 84.dp),
            )
        }

        // 底部液态玻璃进度条托盘（左侧集成后退 / 播放暂停 / 前进按钮）
        PlayerGlassSeekTray(
            positionSec = positionSec,
            durationSec = durationSec,
            bufferedSec = bufferedSec,
            isSeeking = isSeeking,
            enabled = durationSec > 0f,
            onSeekPreview = onSeekPreview,
            onSeekCommit = onSeekCommit,
            showTransportControls = true,
            isPlaying = isPlaying,
            transportTint = transportTint,
            onSeekBack = onSeekBack10,
            onTogglePlayPause = onTogglePlayPause,
            onSeekForward = onSeekForward10,
            onRotate = onRotate,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

data class PlayerTrackOptionUi(
    val id: Int,
    val title: String,
    val subtitle: String? = null,
    val selected: Boolean = false,
)

/**
 * 0.2.1.4 播放页字幕/音轨玻璃底部弹层内容（不做实时模糊，供真实弹层与 19_player_subtitle_sheet 截图复用）。
 */
@Composable
fun PlayerTrackGlassSheetContent(
    title: String,
    options: List<PlayerTrackOptionUi>,
    onSelect: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .lgGlassSurface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                fillColor = LgGlassFallbackSheetFill,
                borderColor = Color.White.copy(alpha = 0.18f),
                topHighlightColor = Color.White.copy(alpha = 0.14f),
                backdrop = null,
                fallbackFillColor = LgGlassFallbackSheetFill,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(width = 36.dp, height = 5.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(LgColors.sheetHandleColor),
            )
        }
        Text(
            text = title,
            style = LgTheme.type.title3,
            color = LgTheme.colors.label,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
        Spacer(modifier = Modifier.height(8.dp))
        LgGroupedSection(cornerRadius = 18.dp) {
            options.forEachIndexed { idx, opt ->
                LgGroupedRow(
                    title = opt.title,
                    subtitle = opt.subtitle,
                    trailing = LgRowTrailing.Value(if (opt.selected) "✓" else ""),
                    showDivider = idx < options.lastIndex,
                    onClick = { onSelect(opt.id) },
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}
