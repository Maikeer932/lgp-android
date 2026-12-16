package com.liuguang.player.ui.detail

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.theme.LgColors
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.tabularNums

data class DetailStillUi(
    val index: Int,
    val thumbUrl: String? = null,
    val fullUrl: String? = null,
    val placeholderColor: Color = LgColors.defaultStillPlaceholder,
)

/**
 * 0.2.1.3 剧照全屏查看器（最多 7 张之间左右滑、双指缩放、下滑关闭，加载 maxWidth=1920）。
 */
@Composable
fun DetailPhotoViewerDialog(
    stills: List<DetailStillUi>,
    initialIndex: Int,
    onDismiss: () -> Unit,
) {
    if (stills.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        DetailPhotoViewerContent(
            stills = stills,
            initialIndex = initialIndex,
            onDismiss = onDismiss,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailPhotoViewerContent(
    stills: List<DetailStillUi>,
    initialIndex: Int = 0,
    onDismiss: () -> Unit = {},
) {
    if (stills.isEmpty()) return
    val clampedInitial = initialIndex.coerceIn(0, stills.lastIndex)
    val pagerState = rememberPagerState(initialPage = clampedInitial, pageCount = { stills.size })
    var currentScale by remember(pagerState.currentPage) { mutableFloatStateOf(1f) }
    var offsetX by remember(pagerState.currentPage) { mutableFloatStateOf(0f) }
    var offsetY by remember(pagerState.currentPage) { mutableFloatStateOf(0f) }
    var dragDismissOffsetY by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = (1f - (dragDismissOffsetY / 600f).coerceIn(0f, 0.6f))))
            .pointerInput(currentScale) {
                if (currentScale <= 1.02f) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (dragDismissOffsetY > 140f) {
                                onDismiss()
                            } else {
                                dragDismissOffsetY = 0f
                            }
                        },
                        onDragCancel = { dragDismissOffsetY = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            dragDismissOffsetY = (dragDismissOffsetY + dragAmount).coerceAtLeast(0f)
                        },
                    )
                }
            },
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentScale <= 1.02f,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dragDismissOffsetY },
        ) { page ->
            val still = stills[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(page) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (currentScale > 1.05f) {
                                    currentScale = 1f
                                    offsetX = 0f
                                    offsetY = 0f
                                } else {
                                    currentScale = 2.2f
                                }
                            },
                        )
                    }
                    // 0.4.5 仅双指捏合缩放或已放大拖拽时消费事件，未放大时单指左右滑动完全交给 HorizontalPager 切换上/下一张
                    .pointerInput(page) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount >= 2 || currentScale > 1.02f) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val newScale = (currentScale * zoom).coerceIn(1f, 3.5f)
                                    currentScale = newScale
                                    if (newScale > 1.02f) {
                                        offsetX += pan.x
                                        offsetY += pan.y
                                        event.changes.forEach { it.consume() }
                                    } else {
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                val url = still.fullUrl ?: still.thumbUrl
                if (!url.isNullOrBlank()) {
                    AsyncImage(
                        model = url,
                        contentDescription = "剧照 ${page + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = currentScale
                                scaleY = currentScale
                                translationX = offsetX
                                translationY = offsetY
                            },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(still.placeholderColor)
                            .padding(vertical = 120.dp),
                    )
                }
            }
        }

        // 顶栏：计数 + 关闭按钮
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.50f))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / ${stills.size}",
                    color = Color.White,
                    style = LgTheme.type.cardTitle.tabularNums(),
                )
            }
            LgGlassCircleButton(
                iconRes = R.drawable.ic_lg_back,
                contentDescription = "关闭",
                onClick = onDismiss,
                size = 36.dp,
                iconSize = 20.dp,
                darkScrim = true,
            )
        }
    }
}
