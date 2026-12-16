package com.liuguang.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.lgPressScale
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme

@Composable
fun LoadingView(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(color = LgTheme.colors.tint)
    }
}

@Composable
fun NetworkErrorView(
    message: String = "连不上服务器，检查一下地址或换条线路",
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        LgEmptyState(
            title = message,
            actionLabel = "重试",
            onAction = onRetry,
        )
    }
}

@Composable
fun MediaPosterCard(
    title: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp? = 128.dp,
    imageAspectRatio: Float = 0.72f,
    itemIsLandscape: Boolean = false,
    progressFraction: Float? = null,
    isFolder: Boolean = false,
) {
    val colors = LgTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val baseMod = if (cardWidth != null) modifier.width(cardWidth) else modifier.fillMaxWidth()
    val cardIsPortrait = imageAspectRatio < 1.0f
    // 0.4.14 竖版卡片中若混入横版封面，采用 Fit 完整居中显示避免左右被硬裁切 60%
    val useFitForLandscapeInPortrait = cardIsPortrait && itemIsLandscape
    Column(
        modifier = baseMod
            .lgPressScale(interactionSource = interactionSource)
            .clip(LgTheme.shapes.s)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(imageAspectRatio)
                .clip(LgTheme.shapes.s)
                .background(if (useFitForLandscapeInPortrait) Color(0xFF14151A) else colors.bgElevated),
            contentAlignment = Alignment.Center,
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = null,
                    contentScale = if (useFitForLandscapeInPortrait) ContentScale.Fit else ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // No image tags on server: render local placeholder without firing any image request
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(LgSpacing.s12),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = if (isFolder) Icons.AutoMirrored.Filled.List else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = colors.label2,
                        modifier = Modifier.size(30.dp),
                    )
                    Spacer(modifier = Modifier.height(LgSpacing.s8))
                    Text(
                        text = title,
                        style = LgTheme.type.footnote,
                        color = colors.label2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            if (progressFraction != null && progressFraction > 0f) {
                val clamped = progressFraction.coerceIn(0f, 1f)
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
                                scaleX = clamped
                            }
                            .background(colors.tint),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(LgSpacing.s8))
        Text(
            text = title,
            style = LgTheme.type.subhead,
            color = colors.label,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
