package com.liuguang.player.ui.welcome
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.ui.theme.LgColors

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.PosterWallCache
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgPrimaryButton
import com.liuguang.player.ui.components.lg.LgSecondaryButton
import com.liuguang.player.ui.theme.LgTheme
import okhttp3.OkHttpClient

private val WELCOME_TILE_TONES = listOf(
    LgColors.toneSlate,
    LgColors.toneUmber,
    LgColors.tonePine,
    LgColors.toneIris,
    LgColors.toneNavy,
    LgColors.toneBronze,
    LgColors.toneCharcoal,
    LgColors.toneTeal,
    LgColors.tonePlum,
    LgColors.toneSteel,
)

@Composable
fun WelcomeScreen(
    onGalleryLogin: () -> Unit,
    onAddOtherServer: () -> Unit = onGalleryLogin,
    onEnterHome: () -> Unit,
    okHttpClient: OkHttpClient? = null,
    cachedPosterUrls: List<String> = emptyList(),
) {
    val context = LocalContext.current
    val wallCache = remember(context) { PosterWallCache.fromContext(context) }
    var posterUrls by remember {
        mutableStateOf(cachedPosterUrls.ifEmpty { wallCache.loadUrls() })
    }

    LaunchedEffect(okHttpClient) {
        val needsTmdbRefresh = posterUrls.isEmpty() || posterUrls.none { it.contains("image.tmdb.org") }
        if (needsTmdbRefresh && okHttpClient != null) {
            val fetched = PosterWallCache.fetchPublicWallUrls(okHttpClient)
            if (fetched.isNotEmpty()) {
                wallCache.saveUrls(fetched)
                posterUrls = fetched
            }
        }
    }

    WelcomeScreenContent(
        cachedPosterUrls = posterUrls,
        onGalleryLogin = onGalleryLogin,
        onAddOtherServer = onAddOtherServer,
        onEnterHome = onEnterHome,
    )
}

/**
 * 0.2.1 欢迎页（Main.dc.html）：
 * 斜铺海报墙 + 渐暗；方案 C 图标（64dp）+ LGplayer（无副标题）；
 * 主按钮“登录流光画廊”、玻璃按钮“添加其他 Emby 服务器”、文字链“先不登录，进入首页”。
 */
@Composable
fun WelcomeScreenContent(
    cachedPosterUrls: List<String> = emptyList(),
    onGalleryLogin: () -> Unit,
    onAddOtherServer: () -> Unit,
    onEnterHome: () -> Unit,
) {
    val colors = LgTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.detailDarkMatteBg),
    ) {
        // 0.3.0 动态斜铺 TMDB 热门竖版海报墙（-9° 错位缓慢流动）
        AnimatedTmdbPosterWall(
            posterUrls = cachedPosterUrls,
            modifier = Modifier.fillMaxSize(),
        )

        // 顶部到中部渐暗遮罩
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to colors.detailDarkMatteBg.copy(alpha = 0.28f),
                        0.38f to colors.detailDarkMatteBg.copy(alpha = 0.72f),
                        0.64f to colors.detailDarkMatteBg,
                        1.0f to colors.detailDarkMatteBg,
                    ),
                ),
        )

        // 底部品牌与操作区
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 24.dp, end = 24.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_lg_brand_icon),
                    contentDescription = "LGplayer 图标",
                    modifier = Modifier
                        .size(64.dp)
                        .shadow(
                            elevation = 14.dp,
                            shape = RoundedCornerShape(15.dp),
                            ambientColor = Color.Black.copy(alpha = 0.50f),
                            spotColor = Color.Black.copy(alpha = 0.50f),
                        ),
                )
                Text(
                    text = "LGplayer",
                    fontSize = LgType.largeTitle.fontSize,
                    lineHeight = LgType.largeTitle.lineHeight,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.6).sp,
                    color = colors.label,
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LgPrimaryButton(
                    text = "登录流光画廊",
                    onClick = onGalleryLogin,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                LgSecondaryButton(
                    text = "添加其他 Emby 服务器",
                    onClick = onAddOtherServer,
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "先不登录，进入首页",
                    fontSize = LgType.subhead.fontSize,
                    lineHeight = LgType.subhead.lineHeight,
                    color = colors.label2,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .lgLiquidGlassButton(
                            onClick = onEnterHome,
                            shape = androidx.compose.foundation.shape.CircleShape,
                            inheritBackdrop = false,
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/**
 * 0.3.0 动态斜铺 TMDB 热门竖版海报墙：
 * 5 行 -9° 斜铺竖版海报，奇偶行反向错位缓慢漂移（仅 graphicsLayer 平移，零重排）。
 */
@Composable
fun AnimatedTmdbPosterWall(
    posterUrls: List<String>,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
) {
    val motionEnabled = com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled()
    val infiniteTransition = rememberInfiniteTransition(label = "tmdbPosterWall")
    val driftProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 26_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "tmdbPosterDrift",
    )
    val effectiveDrift = if (motionEnabled) driftProgress else 0.5f

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .width(720.dp)
                .offset(x = (-140).dp, y = (-65).dp)
                .graphicsLayer {
                    rotationZ = -9f
                    this.alpha = alpha
                },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (rowIdx in 0 until 5) {
                val direction = if (rowIdx % 2 == 0) 1f else -1f
                val rowSpeedFactor = 0.85f + (rowIdx % 3) * 0.15f
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            translationX = direction * (effectiveDrift - 0.5f) * 180.dp.toPx() * rowSpeedFactor
                        },
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (colIdx in 0 until 6) {
                        val idx = rowIdx * 6 + colIdx
                        val tone = WELCOME_TILE_TONES[(idx * 7) % WELCOME_TILE_TONES.size]
                        val url = if (posterUrls.isNotEmpty()) {
                            posterUrls[idx % posterUrls.size]
                        } else {
                            null
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(2f / 3f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(tone),
                        ) {
                            if (!url.isNullOrBlank()) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
