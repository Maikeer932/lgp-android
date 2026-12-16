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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.CategoryListMode
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.HomeCacheStore
import com.liuguang.player.data.LibraryCoverFallbackController
import com.liuguang.player.data.LibraryCoverPolicy
import com.liuguang.player.data.SessionStore
import com.liuguang.player.data.SharedPrefsLibraryCoverCache
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.theme.LgTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

private val ALL_LIB_TONES = listOf(
    LgColors.toneSlate,
    LgColors.toneUmber,
    LgColors.tonePlum,
    LgColors.tonePine,
    LgColors.toneIris,
    LgColors.toneTeal,
)

@Composable
fun AllLibrariesScreen(
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    homeCacheStore: HomeCacheStore,
    onBack: () -> Unit,
    onOpenLibrary: (viewId: String, viewName: String, listMode: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val coverController = remember(context) {
        LibraryCoverFallbackController(SharedPrefsLibraryCoverCache.fromContext(context))
    }
    val activeServer by sessionStore.activeServerFlow.collectAsState()
    val activeServerId = activeServer?.id ?: "default"
    var views by remember(activeServerId) { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var latestByViewId by remember(activeServerId) { mutableStateOf<Map<String, List<EmbyItem>>>(emptyMap()) }
    var fallbackCovers by remember(activeServerId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loading by remember(activeServerId) { mutableStateOf(true) }

    LaunchedEffect(activeServerId) {
        val session = sessionStore.getSession()
        if (session == null) {
            loading = false
            return@LaunchedEffect
        }
        val cached = homeCacheStore.getMemoryCache(session.userId, activeServerId)
        if (cached != null && cached.views.isNotEmpty()) {
            views = cached.views
            latestByViewId = cached.latestByViewId
            loading = false
            return@LaunchedEffect
        }
        runCatching { apiClient.getViews(session.userId) }
            .onSuccess { views = it }
        loading = false
    }

    val cards = remember(views, latestByViewId, fallbackCovers, activeServerId) {
        views.mapIndexed { idx, view ->
            val coverUrl = resolveLibraryCoverUrl(
                apiClient = apiClient,
                view = view,
                loadedItems = latestByViewId[view.id].orEmpty(),
                cachedFallbackUrl = fallbackCovers[view.id]
                    ?: coverController.resolveCachedOrServerCover(activeServerId, view) { null },
            )
            HomeLibraryCardUi(
                id = view.id,
                name = view.name,
                collectionType = view.collectionType,
                coverUrl = coverUrl,
                placeholderColor = ALL_LIB_TONES[idx % ALL_LIB_TONES.size],
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        if (loading && cards.isEmpty()) {
            LoadingView()
        } else {
            AllLibrariesScreenContent(
                libraries = cards,
                onBack = onBack,
                onOpenLibrary = { lib ->
                    onOpenLibrary(lib.id, lib.name, CategoryListMode.fromCollectionType(lib.collectionType))
                },
                onVisibleLibrariesChanged = { visibleIds ->
                    val session = sessionStore.getSession() ?: return@AllLibrariesScreenContent
                    visibleIds.forEach { libId ->
                        val view = views.firstOrNull { it.id == libId } ?: return@forEach
                        if (!coverController.needsNetworkFetch(activeServerId, view)) return@forEach
                        scope.launch {
                            val fetchedUrl = coverController.fetchIfNeeded(activeServerId, view) { id ->
                                val item = apiClient.getLibraryFallbackCoverItem(session.userId, id) ?: return@fetchIfNeeded null
                                LibraryCoverPolicy.pickFallbackCoverUrl(
                                    item = item,
                                    thumbUrlProvider = { apiClient.thumbImageUrl(it, maxWidth = 480, quality = 80) },
                                    backdropUrlProvider = { apiClient.backdropImageUrl(it, maxWidth = 480, quality = 80) },
                                    primaryUrlProvider = { apiClient.primaryImageUrl(it, maxWidth = 360, quality = 80) },
                                )
                            }
                            if (!fetchedUrl.isNullOrBlank()) {
                                fallbackCovers = fallbackCovers + (libId to fetchedUrl)
                            }
                        }
                    }
                },
            )
        }
    }
}

internal fun resolveLibraryCoverUrl(
    apiClient: EmbyApiClient,
    view: EmbyItem,
    loadedItems: List<EmbyItem>,
    cachedFallbackUrl: String? = null,
): String? {
    val primaryTag = view.imageTags["Primary"]?.takeIf { it.isNotBlank() }
    if (primaryTag != null) {
        return apiClient.imageUrl(
            itemId = view.id,
            maxWidth = 360,
            quality = 80,
            imageType = "Primary",
            tag = primaryTag,
        )
    }
    if (!cachedFallbackUrl.isNullOrBlank()) {
        return cachedFallbackUrl
    }
    val firstItem = loadedItems.firstOrNull() ?: return null
    return LibraryCoverPolicy.pickFallbackCoverUrl(
        item = firstItem,
        thumbUrlProvider = { apiClient.thumbImageUrl(it, maxWidth = 480, quality = 80) },
        backdropUrlProvider = { apiClient.backdropImageUrl(it, maxWidth = 480, quality = 80) },
        primaryUrlProvider = { apiClient.primaryImageUrl(it, maxWidth = 360, quality = 80) },
    )
}

/**
 * 0.2.1.3 全部媒体库页：两列玻璃网格，展示所有媒体库（无封面库滚到可见按需兜底）。
 */
@Composable
fun AllLibrariesScreenContent(
    libraries: List<HomeLibraryCardUi>,
    onBack: () -> Unit = {},
    onOpenLibrary: (HomeLibraryCardUi) -> Unit = {},
    onVisibleLibrariesChanged: (List<String>) -> Unit = {},
) {
    val colors = LgTheme.colors
    val gridState = rememberLazyGridState()

    LaunchedEffect(gridState, libraries) {
        snapshotFlow {
            gridState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
                libraries.getOrNull(info.index)?.id
            }
        }
            .distinctUntilChanged()
            .collect { visibleIds ->
                if (visibleIds.isNotEmpty()) {
                    onVisibleLibrariesChanged(visibleIds)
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
                text = "全部媒体库",
                fontSize = LgType.pageTitle.fontSize,
                lineHeight = LgType.pageTitle.lineHeight,
                fontWeight = FontWeight.Bold,
                color = colors.label,
            )
        }

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(libraries, key = { it.id }) { lib ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp)
                        .lgGlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            fillColor = colors.glassFill,
                            borderColor = colors.glassBorderSubtle,
                            topHighlightColor = Color.White.copy(alpha = 0.16f),
                            backdrop = null,
                        )
                        .background(lib.placeholderColor)
                        .clickable { onOpenLibrary(lib) },
                ) {
                    if (!lib.coverUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = lib.coverUrl,
                            contentDescription = lib.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.25f to Color.Transparent,
                                    1.0f to Color.Black.copy(alpha = 0.72f),
                                ),
                            ),
                    )
                    Text(
                        text = lib.name,
                        fontSize = LgType.subhead.fontSize,
                        lineHeight = LgType.subhead.lineHeight,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}
