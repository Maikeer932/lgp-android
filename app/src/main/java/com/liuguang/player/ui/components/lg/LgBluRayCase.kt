package com.liuguang.player.ui.components.lg

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.R
import com.liuguang.player.ui.theme.LgColors
import com.liuguang.player.ui.theme.LgHapticType
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.rememberLgHaptics
import com.liuguang.player.ui.theme.tabularNums

/**
 * 0.2.4 实体 3D 蓝光藏品盒：
 * - 手指拖动盒面即时 3D 倾斜（±22°）+ 陀螺仪倾斜 + 实时全息棱镜扫光，松手弹簧回弹；
 * - 轻触盒面触感震动并 180° 翻转看封底，同时右侧滑出金属虹彩蓝光碟片边缘；
 * - cleanFront = true 时正面纯净展示海报与亚克力书脊，不叠重复文字；
 * - 全程纯 GPU graphicsLayer，一加 6（API 29）与 Android 14 均可 60fps 运行，播放页禁用。
 */
@Composable
fun LgBluRayCase(
    title: String,
    posterUrl: String?,
    modifier: Modifier = Modifier,
    code: String? = null,
    ratingText: String? = null,
    subtitle: String? = null,
    uhdBadge: String = "4K ULTRA HD",
    overview: String = "",
    director: String? = null,
    bitrate: String? = null,
    placeholderColor: Color = LgColors.defaultHeroPlaceholder,
    width: Dp = 192.dp,
    height: Dp = 286.dp,
    cleanFront: Boolean = false,
    enableGyroTilt: Boolean = true,
    showBackActions: Boolean = true,
    scrollParallax: Float = 0f,
    onPlayClick: (() -> Unit)? = null,
    onOpenDetailClick: (() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    val motionEnabled = rememberDecorativeMotionEnabled()
    val haptics = rememberLgHaptics()
    var flipped by remember(title, code) { mutableStateOf(false) }

    // 陀螺仪倾斜 + 手指直接拖动倾斜（叠加）
    var gyroTiltX by remember { mutableFloatStateOf(0f) }
    var gyroTiltY by remember { mutableFloatStateOf(0f) }
    var dragTiltX by remember { mutableFloatStateOf(0f) }
    var dragTiltY by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val context = LocalContext.current

    DisposableEffect(context, enableGyroTilt, motionEnabled) {
        if (!enableGyroTilt || !motionEnabled) {
            gyroTiltX = 0f
            gyroTiltY = 0f
            return@DisposableEffect onDispose {}
        }
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        if (sensorManager == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val gx = (event.values.getOrNull(0) ?: 0f).coerceIn(-5f, 5f)
                val gy = ((event.values.getOrNull(1) ?: 0f) - 4.5f).coerceIn(-5f, 5f)
                gyroTiltY += (-gx * 2.4f - gyroTiltY) * 0.16f
                gyroTiltX += (gy * 1.8f - gyroTiltX) * 0.16f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        runCatching {
            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose {
            runCatching { sensorManager.unregisterListener(listener) }
        }
    }

    val smoothDragX by animateFloatAsState(
        targetValue = if (isDragging) dragTiltX else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "bluRayDragX",
    )
    val smoothDragY by animateFloatAsState(
        targetValue = if (isDragging) dragTiltY else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 260f),
        label = "bluRayDragY",
    )

    val flipDegrees by animateFloatAsState(
        targetValue = if (flipped) 180f else 0f,
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.74f, stiffness = 240f) else LgMotion.fadeFast(),
        label = "bluRayFlip",
    )

    // 翻转或拖动时，右侧滑出金属虹彩蓝光碟片边缘
    val discPeekDp by animateDpAsState(
        targetValue = if (flipped || isDragging) 30.dp else 10.dp,
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.70f, stiffness = 260f) else LgMotion.fadeFast(),
        label = "discPeek",
    )
    val discSpinDeg by animateFloatAsState(
        targetValue = if (flipped) 90f else if (isDragging) 35f else 0f,
        animationSpec = if (motionEnabled) spring(dampingRatio = 0.75f, stiffness = 220f) else LgMotion.fadeFast(),
        label = "discSpin",
    )

    val showingBack = flipDegrees > 90f
    val totalTiltY = (if (motionEnabled) gyroTiltY + smoothDragY else 0f).coerceIn(-24f, 24f)
    val totalTiltX = (if (motionEnabled) gyroTiltX + smoothDragX else 0f).coerceIn(-20f, 20f)
    val parallax = scrollParallax.coerceIn(0f, 1f)
    val sheenCenterFrac = (0.48f + (totalTiltY / 34f)).coerceIn(0.10f, 0.90f)
    val frontShape = RoundedCornerShape(topStart = 6.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 6.dp)
    val backShape = RoundedCornerShape(topStart = 14.dp, topEnd = 6.dp, bottomEnd = 6.dp, bottomStart = 14.dp)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .width(width + 44.dp)
                .height(height)
                .graphicsLayer {
                    val s = 1f - parallax * 0.12f
                    scaleX = s
                    scaleY = s
                    alpha = 1f - parallax * 0.35f
                },
            contentAlignment = Alignment.Center,
        ) {
            // 右侧探出的金属虹彩蓝光碟片（翻转或拖动盒面时丝滑滑出并旋转）
            val discSize = (width * 0.74f)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = -(22.dp - discPeekDp))
                    .size(discSize)
                    .graphicsLayer {
                        rotationZ = discSpinDeg
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            listOf(
                                Color.White.copy(alpha = 0.35f),
                                colors.glassPrismCyan.copy(alpha = 0.45f),
                                Color.White.copy(alpha = 0.22f),
                                colors.glassPrismPink.copy(alpha = 0.42f),
                                Color.White.copy(alpha = 0.35f),
                            ),
                        ),
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.40f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(discSize * 0.28f)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                )
            }

            // 实体 3D 蓝光盒主体
            Box(
                modifier = Modifier
                    .size(width = width, height = height)
                    .graphicsLayer {
                        cameraDistance = 13f * density
                        rotationY = flipDegrees + totalTiltY
                        rotationX = totalTiltX + (parallax * 14f)
                    }
                    .pointerInput(motionEnabled) {
                        if (!motionEnabled) return@pointerInput
                        detectDragGestures(
                            onDragStart = { isDragging = true },
                            onDragEnd = { isDragging = false },
                            onDragCancel = { isDragging = false },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                dragTiltY = (dragTiltY + dragAmount.x * 0.16f).coerceIn(-22f, 22f)
                                dragTiltX = (dragTiltX - dragAmount.y * 0.14f).coerceIn(-18f, 18f)
                            },
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            haptics.perform(LgHapticType.Tick)
                            flipped = !flipped
                        },
                    ),
            ) {
                if (!showingBack) {
                    // 正面：实体亚克力蓝光盒
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(frontShape)
                            .background(placeholderColor)
                            .border(1.dp, Color.White.copy(alpha = 0.32f), frontShape)
                            .drawWithContent {
                                drawContent()
                                val cx = size.width * sheenCenterFrac
                                drawRect(
                                    brush = Brush.linearGradient(
                                        0.0f to Color.Transparent,
                                        0.30f to colors.glassPrismCyan.copy(alpha = if (isDragging) 0.28f else 0.15f),
                                        0.50f to Color.White.copy(alpha = if (isDragging) 0.42f else 0.26f),
                                        0.66f to colors.glassPrismPink.copy(alpha = if (isDragging) 0.28f else 0.16f),
                                        1.0f to Color.Transparent,
                                        start = Offset(cx - size.width * 0.52f, 0f),
                                        end = Offset(cx + size.width * 0.52f, size.height),
                                    ),
                                )
                            },
                    ) {
                        if (!posterUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = posterUrl,
                                contentDescription = title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        // 左侧透明亚克力书脊
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(15.dp)
                                .align(Alignment.CenterStart)
                                .background(
                                    Brush.horizontalGradient(
                                        0f to Color.White.copy(alpha = 0.38f),
                                        0.45f to Color.White.copy(alpha = 0.08f),
                                        1f to Color.Black.copy(alpha = 0.48f),
                                    ),
                                ),
                        )

                        // 顶部 4K 透明压纹条
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(18.dp)
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.White.copy(alpha = 0.26f),
                                        1f to Color.Transparent,
                                    ),
                                )
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            Text(
                                text = uhdBadge,
                                style = LgTheme.type.microBadge,
                                color = Color.White.copy(alpha = 0.88f),
                                maxLines = 1,
                            )
                        }

                        // 仅在首页展台模式叠底部的烫金番号与片名；详情页（cleanFront = true）保持海报纯净不重复信息
                        if (!cleanFront) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.BottomCenter)
                                    .background(
                                        Brush.verticalGradient(
                                            0f to Color.Transparent,
                                            0.42f to Color.Black.copy(alpha = 0.62f),
                                            1f to Color.Black.copy(alpha = 0.94f),
                                        ),
                                    )
                                    .padding(start = 20.dp, end = 10.dp, top = 26.dp, bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (!code.isNullOrBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(
                                                            colors.bluRayFoilStart,
                                                            colors.bluRayFoilMid,
                                                            colors.bluRayFoilEnd,
                                                        ),
                                                    ),
                                                )
                                                .padding(horizontal = 5.dp, vertical = 1.dp),
                                        ) {
                                            Text(
                                                text = code,
                                                style = LgTheme.type.microBadge.tabularNums(),
                                                color = colors.detailPlayPillContent,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    if (!ratingText.isNullOrBlank()) {
                                        Text(
                                            text = "★ $ratingText",
                                            style = LgTheme.type.caption2.copy(fontWeight = FontWeight.Bold).tabularNums(),
                                            color = colors.ratingBadgeBg,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                Text(
                                    text = title,
                                    style = LgTheme.type.headline.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!subtitle.isNullOrBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = LgTheme.type.caption2,
                                        color = Color.White.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // 背面：180° 翻转后的实体蓝光封底
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { rotationY = 180f }
                            .clip(backShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(colors.bluRayBackTop, colors.bluRayBackBottom),
                                ),
                            )
                            .border(1.dp, Color.White.copy(alpha = 0.28f), backShape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = code ?: "COLLECTOR",
                                    style = LgTheme.type.caption2.copy(fontWeight = FontWeight.Bold).tabularNums(),
                                    color = colors.ratingBadgeBg,
                                    maxLines = 1,
                                )
                                Text(
                                    text = "BACK COVER",
                                    style = LgTheme.type.microBadge,
                                    color = Color.White.copy(alpha = 0.55f),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(Color.White.copy(alpha = 0.14f)),
                            )
                            Text(
                                text = title,
                                style = LgTheme.type.cardTitle.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (overview.isNotBlank()) {
                                Text(
                                    text = overview,
                                    style = LgTheme.type.caption1,
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!director.isNullOrBlank() || !bitrate.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White.copy(alpha = 0.06f))
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    if (!director.isNullOrBlank()) {
                                        Column {
                                            Text(text = "导演", style = LgTheme.type.microBadge, color = Color.White.copy(alpha = 0.45f))
                                            Text(text = director, style = LgTheme.type.caption2, color = Color.White, maxLines = 1)
                                        }
                                    }
                                    if (!bitrate.isNullOrBlank()) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(text = "码率", style = LgTheme.type.microBadge, color = Color.White.copy(alpha = 0.45f))
                                            Text(text = bitrate, style = LgTheme.type.caption2.tabularNums(), color = colors.ratingBadgeBg, maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (showBackActions && (onPlayClick != null || onOpenDetailClick != null)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (onPlayClick != null) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(30.dp)
                                                .lgLiquidGlassButton(
                                                    onClick = onPlayClick,
                                                    shape = RoundedCornerShape(15.dp),
                                                    fillColor = colors.detailPlayPillBg,
                                                    inheritBackdrop = false,
                                                )
                                                .padding(horizontal = 8.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_lg_play_filled),
                                                contentDescription = null,
                                                tint = colors.detailPlayPillContent,
                                                modifier = Modifier.size(11.dp),
                                            )
                                            Text(
                                                text = "拆封放映",
                                                style = LgTheme.type.caption2.copy(fontWeight = FontWeight.Bold),
                                                color = colors.detailPlayPillContent,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                    if (onOpenDetailClick != null) {
                                        Box(
                                            modifier = Modifier
                                                .height(30.dp)
                                                .lgLiquidGlassButton(
                                                    onClick = onOpenDetailClick,
                                                    shape = RoundedCornerShape(15.dp),
                                                    fillColor = Color.White.copy(alpha = 0.16f),
                                                    inheritBackdrop = false,
                                                )
                                                .padding(horizontal = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "画册",
                                                style = LgTheme.type.caption2,
                                                color = Color.White,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "轻触翻回正面",
                                style = LgTheme.type.microBadge,
                                color = Color.White.copy(alpha = 0.50f),
                                modifier = Modifier.align(Alignment.CenterHorizontally),
                            )
                        }
                    }
                }
            }
        }

        // 拉丝暗钛金属展台线
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .width(width + 32.dp)
                .height(2.dp)
                .background(
                    Brush.horizontalGradient(
                        0.0f to Color.Transparent,
                        0.25f to Color.White.copy(alpha = 0.28f),
                        0.50f to Color.White.copy(alpha = 0.52f),
                        0.75f to Color.White.copy(alpha = 0.28f),
                        1.0f to Color.Transparent,
                    ),
                ),
        )
    }
}
