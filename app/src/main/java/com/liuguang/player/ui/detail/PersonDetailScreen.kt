package com.liuguang.player.ui.detail
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.ui.theme.LgColors

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.CardImageResult
import com.liuguang.player.data.CardLayoutPolicy
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.FavoriteTogglePolicy
import com.liuguang.player.data.SessionStore
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgBannerTone
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LocalLgBannerState
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.tabularNums
import kotlinx.coroutines.launch

@Composable
fun PersonDetailScreen(
    personId: String,
    personName: String,
    imageTag: String?,
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    onBack: () -> Unit,
    onOpenItem: (EmbyItem) -> Unit,
) {
    val colors = LgTheme.colors
    val scope = rememberCoroutineScope()
    val bannerState = LocalLgBannerState.current
    val activeServer by sessionStore.activeServerFlow.collectAsState()

    var items by remember(personId) { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var isFavorite by remember(personId) { mutableStateOf(false) }
    var loading by remember(personId) { mutableStateOf(true) }

    val avatarUrl = remember(personId, imageTag, activeServer?.id) {
        if (!imageTag.isNullOrBlank()) {
            apiClient.imageUrl(personId, maxWidth = 300, quality = 85, imageType = "Primary", tag = imageTag)
        } else null
    }
    val ambientUrl = remember(personId, imageTag, activeServer?.id) {
        if (!imageTag.isNullOrBlank()) {
            apiClient.imageUrl(personId, maxWidth = 96, quality = 70, imageType = "Primary", tag = imageTag)
        } else null
    }

    LaunchedEffect(personId, activeServer?.id) {
        val session = sessionStore.getSession()
        if (session == null) {
            loading = false
            return@LaunchedEffect
        }
        runCatching { apiClient.getItemDetail(session.userId, personId) }
            .onSuccess { isFavorite = it.userData?.isFavorite == true }
        runCatching { apiClient.getItemsByPerson(session.userId, personId) }
            .onSuccess { items = it }
        loading = false
    }

    val useLandscape = remember(items) { CardLayoutPolicy.shouldUseLandscape(items) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                LgGlassCircleButton(
                    iconRes = R.drawable.ic_lg_back,
                    contentDescription = "返回",
                    onClick = onBack,
                    size = 36.dp,
                    iconSize = 20.dp,
                )
                LgGlassCircleButton(
                    iconRes = if (isFavorite) R.drawable.ic_lg_heart_filled else R.drawable.ic_lg_heart_outline,
                    contentDescription = if (isFavorite) "取消收藏" else "收藏",
                    iconTint = if (isFavorite) LgColors.Dark.favoritePink else colors.label,
                    onClick = {
                        val session = sessionStore.getSession() ?: return@LgGlassCircleButton
                        scope.launch {
                            FavoriteTogglePolicy.toggleOptimistically(
                                currentFavorite = isFavorite,
                                applyLocal = { isFavorite = it },
                                remoteCall = { target -> apiClient.setFavorite(session.userId, personId, target) },
                                onError = { bannerState?.show("收藏操作失败，请重试", LgBannerTone.Danger) },
                            )
                        }
                    },
                    size = 36.dp,
                    iconSize = 20.dp,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(LgColors.toneIris),
                ) {
                    if (!avatarUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = avatarUrl,
                            contentDescription = personName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = personName,
                        fontSize = LgType.title2.fontSize,
                        lineHeight = LgType.title2.lineHeight,
                        fontWeight = FontWeight.Bold,
                        color = colors.label,
                    )
                    if (items.isNotEmpty()) {
                        Text(
                            text = "${items.size} 部作品",
                            fontSize = LgType.footnote.fontSize,
                            lineHeight = LgType.footnote.lineHeight,
                            color = colors.label2,
                            style = LgTheme.type.footnote.tabularNums(),
                        )
                    }
                }
            }

            when {
                loading && items.isEmpty() -> LoadingView()
                items.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LgEmptyState(title = "暂无作品", description = "")
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (useLandscape) 2 else 3),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(items, key = { it.id }) { item ->
                        val url = (apiClient.resolveCardImage(item, maxWidth = 360) as? CardImageResult.Url)?.url
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenItem(item) },
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(if (useLandscape) 16f / 9f else 2f / 3f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(LgColors.toneCharcoal),
                            ) {
                                if (!url.isNullOrBlank()) {
                                    AsyncImage(
                                        model = url,
                                        contentDescription = item.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                            Text(
                                text = item.name,
                                fontSize = LgType.footnote.fontSize,
                                lineHeight = LgType.footnote.lineHeight,
                                fontWeight = FontWeight.Medium,
                                color = colors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
