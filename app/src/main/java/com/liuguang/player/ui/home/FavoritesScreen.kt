package com.liuguang.player.ui.home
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.CardImageResult
import com.liuguang.player.data.CardLayoutPolicy
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.FavoritesRefreshBus
import com.liuguang.player.data.SessionStore
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LgSegmentedControl
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.tabularNums

data class FavoriteCardUi(
    val id: String,
    val title: String,
    val year: String = "",
    val imageUrl: String? = null,
    val isPersonOrBoxSet: Boolean = false,
    val placeholderColor: Color = LgColors.toneCharcoal,
    val rawItem: EmbyItem? = null,
)

@Composable
fun FavoritesScreen(
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    onBack: () -> Unit,
    onOpenItem: (EmbyItem) -> Unit,
    onOpenPerson: (personId: String, personName: String, imageTag: String?) -> Unit,
) {
    val activeServer by sessionStore.activeServerFlow.collectAsState()
    val favVersion by FavoritesRefreshBus.version.collectAsState()
    var items by remember(activeServer?.id) { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var favoritePersons by remember(activeServer?.id) { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var loading by remember(activeServer?.id) { mutableStateOf(true) }
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(activeServer?.id, favVersion) {
        val session = sessionStore.getSession()
        if (session == null) {
            loading = false
            return@LaunchedEffect
        }
        loading = items.isEmpty() && favoritePersons.isEmpty()
        coroutineScope {
            val itemsDef = async {
                runCatching { apiClient.getFavoriteItems(session.userId, limit = 100) }.getOrNull()
            }
            val personsDef = async {
                runCatching { apiClient.getFavoritePersons(session.userId, limit = 100) }.getOrNull()
            }
            itemsDef.await()?.let { items = it }
            personsDef.await()?.let { favoritePersons = it }
        }
        loading = false
    }

    val mediaItems = remember(items, activeServer?.id) {
        items.filter { !it.type.equals("Person", true) && !it.type.equals("BoxSet", true) }
    }
    val actressItems = remember(items, favoritePersons, activeServer?.id) {
        val boxSets = items.filter { it.type.equals("BoxSet", true) || it.type.equals("Person", true) }
        (favoritePersons + boxSets).distinctBy { it.id }
    }
    val useLandscape = remember(mediaItems) { CardLayoutPolicy.shouldUseLandscape(mediaItems) }

    val mediaUi = remember(mediaItems, activeServer?.id) {
        mediaItems.map { item ->
            val url = (apiClient.resolveCardImage(item, maxWidth = 360) as? CardImageResult.Url)?.url
            FavoriteCardUi(
                id = item.id,
                title = item.name,
                year = item.productionYear?.toString().orEmpty(),
                imageUrl = url,
                isPersonOrBoxSet = false,
                rawItem = item,
            )
        }
    }
    val actressUi = remember(actressItems, activeServer?.id) {
        actressItems.map { item ->
            val url = (apiClient.resolveCardImage(item, maxWidth = 300) as? CardImageResult.Url)?.url
                ?: item.imageTags["Primary"]?.takeIf { it.isNotBlank() }?.let { tag ->
                    apiClient.imageUrl(item.id, maxWidth = 300, quality = 85, imageType = "Primary", tag = tag)
                }
            FavoriteCardUi(
                id = item.id,
                title = item.name,
                imageUrl = url,
                isPersonOrBoxSet = true,
                rawItem = item,
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        if (loading && items.isEmpty() && favoritePersons.isEmpty()) {
            LoadingView()
        } else {
            FavoritesScreenContent(
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                mediaItems = mediaUi,
                actressItems = actressUi,
                useLandscapeForMedia = useLandscape,
                onBack = onBack,
                onClickMedia = { it.rawItem?.let(onOpenItem) },
                onClickActress = { card ->
                    val raw = card.rawItem
                    if (raw != null && raw.type.equals("Person", true)) {
                        onOpenPerson(raw.id, raw.name, raw.imageTags["Primary"])
                    } else if (raw != null) {
                        onOpenItem(raw)
                    }
                },
            )
        }
    }
}

/**
 * 0.2.1.1 我的收藏页：顶部分段「影片 / 女优」。
 */
@Composable
fun FavoritesScreenContent(
    selectedTab: Int = 0,
    onSelectTab: (Int) -> Unit = {},
    mediaItems: List<FavoriteCardUi> = emptyList(),
    actressItems: List<FavoriteCardUi> = emptyList(),
    useLandscapeForMedia: Boolean = false,
    onBack: () -> Unit = {},
    onClickMedia: (FavoriteCardUi) -> Unit = {},
    onClickActress: (FavoriteCardUi) -> Unit = {},
) {
    val colors = LgTheme.colors
    val scope = rememberCoroutineScope()
    val clampedTab = selectedTab.coerceIn(0, 1)
    val pagerState = rememberPagerState(initialPage = clampedTab, pageCount = { 2 })

    LaunchedEffect(clampedTab) {
        if (pagerState.currentPage != clampedTab) {
            pagerState.animateScrollToPage(clampedTab)
        }
    }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage }.collect { page ->
            if (page != clampedTab) {
                onSelectTab(page)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LgGlassCircleButton(
                iconRes = R.drawable.ic_lg_back,
                contentDescription = "返回",
                onClick = onBack,
                size = 36.dp,
                iconSize = 20.dp,
            )
            Text(
                text = "我的收藏",
                fontSize = LgType.pageTitle.fontSize,
                lineHeight = LgType.pageTitle.lineHeight,
                fontWeight = FontWeight.Bold,
                color = colors.label,
            )
        }

        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            LgSegmentedControl(
                options = listOf("影片", "女优"),
                selectedIndex = pagerState.currentPage.coerceIn(0, 1),
                onSelect = { idx ->
                    onSelectTab(idx)
                    scope.launch { pagerState.animateScrollToPage(idx) }
                },
            )
        }

        // 支持页面任意位置左右滑动无缝切换「影片 / 女优」
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) { page ->
            if (page == 0) {
                if (mediaItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LgEmptyState(title = "暂无收藏影片", description = "")
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (useLandscapeForMedia) 2 else 3),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(mediaItems, key = { it.id }) { card ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onClickMedia(card) },
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(if (useLandscapeForMedia) 16f / 9f else 2f / 3f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(card.placeholderColor),
                                ) {
                                    if (!card.imageUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = card.imageUrl,
                                            contentDescription = card.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Text(
                                    text = card.title,
                                    fontSize = LgType.footnote.fontSize,
                                    lineHeight = LgType.footnote.lineHeight,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (card.year.isNotBlank()) {
                                    Text(
                                        text = card.year,
                                        fontSize = LgType.caption1.fontSize,
                                        lineHeight = LgType.caption1.lineHeight,
                                        color = colors.label3,
                                        style = LgTheme.type.caption1.tabularNums(),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                if (actressItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        LgEmptyState(title = "暂无收藏女优", description = "")
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(actressItems, key = { it.id }) { card ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onClickActress(card) },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(84.dp)
                                        .clip(CircleShape)
                                        .background(card.placeholderColor),
                                ) {
                                    if (!card.imageUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = card.imageUrl,
                                            contentDescription = card.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Text(
                                    text = card.title,
                                    fontSize = LgType.footnote.fontSize,
                                    lineHeight = LgType.footnote.lineHeight,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.label,
                                    textAlign = TextAlign.Center,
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
}
