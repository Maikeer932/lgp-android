package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.tabularNums

private const val PROGRESS_GROW_DURATION_MS = 400

/**
 * 2:3 竖图海报卡片（DESIGN.md §6.9 / §9 / §10）。
 * - 图片加载前固定尺寸 bgElevated 占位块，加载完不改变布局；
 * - 下方片名 subhead 最多 2 行；
 * - 支持按下回弹（仅 graphicsLayer）与长按回调。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LgPosterCard(
    title: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    cardWidth: Dp? = 120.dp,
    badgeText: String? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val widthModifier = if (cardWidth != null) modifier.width(cardWidth) else modifier.fillMaxWidth()

    Column(
        modifier = widthModifier
            .lgPressScale(interactionSource = interactionSource)
            .clip(LgTheme.shapes.s)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(LgTheme.shapes.s)
                .background(colors.bgElevated),
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (!badgeText.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(LgSpacing.s8)
                        .clip(LgTheme.shapes.xs)
                        .background(colors.playerScrim)
                        .padding(horizontal = LgSpacing.s8, vertical = LgSpacing.s4 / 2),
                ) {
                    Text(
                        text = badgeText,
                        style = LgTheme.type.caption1.tabularNums(),
                        color = colors.label,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(LgSpacing.s8))
        Text(
            text = title,
            style = LgTheme.type.subhead,
            color = colors.label,
            maxLines = 2,
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(LgSpacing.s4 / 2))
            Text(
                text = subtitle,
                style = LgTheme.type.footnote.tabularNums(),
                color = colors.label2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 16:9 横图进度卡片，用于“继续观看”（DESIGN.md §6.9 / §9 / §10）。
 * - 固定尺寸 bgElevated 占位块，底部 3dp 进度条（tint 在 fill 上）；
 * - 首次出现时进度条在 400ms 内从 0 生长到目标进度，仅播放一次且只改 graphicsLayer.scaleX。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LgContinueWatchingCard(
    cardKey: String,
    title: String,
    imageUrl: String?,
    progressFraction: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    cardWidth: Dp? = 220.dp,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val interactionSource = remember { MutableInteractionSource() }
    val clampedProgress = progressFraction.coerceIn(0f, 1f)

    var hasPlayedIntro by remember(cardKey) { mutableStateOf(false) }
    val animatedProgress = remember(cardKey) {
        Animatable(if (motionEnabled && !hasPlayedIntro) 0f else clampedProgress)
    }

    LaunchedEffect(cardKey, clampedProgress, motionEnabled) {
        if (motionEnabled && !hasPlayedIntro) {
            hasPlayedIntro = true
            animatedProgress.snapTo(0f)
            animatedProgress.animateTo(
                targetValue = clampedProgress,
                animationSpec = tween(
                    durationMillis = PROGRESS_GROW_DURATION_MS,
                    easing = FastOutSlowInEasing,
                ),
            )
        } else {
            animatedProgress.snapTo(clampedProgress)
        }
    }

    val widthModifier = if (cardWidth != null) modifier.width(cardWidth) else modifier.fillMaxWidth()

    Column(
        modifier = widthModifier
            .lgPressScale(interactionSource = interactionSource)
            .clip(LgTheme.shapes.s)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(LgTheme.shapes.s)
                .background(colors.bgElevated),
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // 底部 3dp 进度条（fill 轨道 + tint 进度，仅改 scaleX）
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
                            scaleX = animatedProgress.value
                        }
                        .background(colors.tint),
                )
            }
        }

        Spacer(modifier = Modifier.height(LgSpacing.s8))
        Text(
            text = title,
            style = LgTheme.type.subhead,
            color = colors.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(LgSpacing.s4 / 2))
            Text(
                text = subtitle,
                style = LgTheme.type.footnote.tabularNums(),
                color = colors.label2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun LgMediaCardsPreview() {
    LgTheme {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.pageHorizontal),
            horizontalArrangement = Arrangement.spacedBy(LgSpacing.cardGap),
        ) {
            LgPosterCard(
                title = "流光之夜",
                subtitle = "2026",
                imageUrl = null,
                badgeText = "4K",
                onClick = {},
            )
            LgContinueWatchingCard(
                cardKey = "preview-1",
                title = "星际穿越",
                subtitle = "剩余 35分钟",
                imageUrl = null,
                progressFraction = 0.62f,
                onClick = {},
            )
        }
    }
}
