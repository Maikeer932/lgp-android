package com.liuguang.player.ui.home
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.ui.theme.LgColors

import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgBluRayCase
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LgGlassDialog
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.theme.tabularNums
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.liuguang.player.R
import com.liuguang.player.data.ApiException
import com.liuguang.player.data.CardImageResult
import com.liuguang.player.data.CardLayoutPolicy
import com.liuguang.player.data.CategoryListMode
import com.liuguang.player.data.CategorySortOption
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.FavoritesRefreshBus
import com.liuguang.player.data.HomeCacheData
import com.liuguang.player.data.HomeCacheStore
import com.liuguang.player.data.LibraryCoverFallbackController
import com.liuguang.player.data.LibraryCoverPolicy
import com.liuguang.player.data.SharedPrefsLibraryCoverCache
import coil.Coil
import coil.request.ImageRequest
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import com.liuguang.player.data.HomeLoader
import com.liuguang.player.data.HomeRefreshPolicy
import com.liuguang.player.data.PosterImageResolver
import com.liuguang.player.data.ServerRouteSelector
import com.liuguang.player.data.SessionStore
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.MediaPosterCard
import com.liuguang.player.ui.components.NetworkErrorView
import com.liuguang.player.ui.components.lg.LgContinueWatchingCard
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgLargeTitleHeader
import com.liuguang.player.ui.components.lg.LgLargeTitleTopBar
import com.liuguang.player.ui.components.lg.LgLiuguangRefreshIndicator
import com.liuguang.player.ui.components.lg.LgPrimaryButton
import com.liuguang.player.ui.components.lg.LgSecondaryButton
import com.liuguang.player.ui.components.lg.rememberLgLargeTitleCollapseFraction
import com.liuguang.player.ui.server.ServerSwitcherSheet
import com.liuguang.player.ui.theme.LgJankTracker
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean

private fun timeOfDayGreeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when (hour) {
        in 5..11 -> "早上好"
        in 12..17 -> "下午好"
        in 18..22 -> "晚上好"
        else -> "夜深了"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    homeCacheStore: HomeCacheStore,
    pendingResumeRefreshAfterPlayback: AtomicBoolean,
    onOpenSearch: () -> Unit,
    onOpenCategory: (viewId: String, viewName: String, listMode: String) -> Unit,
    onOpenAllLibraries: () -> Unit = {},
    onOpenFavorites: () -> Unit = {},
    onOpenItem: (EmbyItem) -> Unit,
    onLoginGallery: () -> Unit,
    onAddOtherServer: () -> Unit,
    onManageServers: () -> Unit,
    onAuthExpired: () -> Unit,
    scrollToTopTrigger: Int = 0,
) {
    val servers by sessionStore.serversFlow.collectAsState()
    val activeServer by sessionStore.activeServerFlow.collectAsState()
    val currentCategorySort by sessionStore.categorySortFlow.collectAsState()
    val activeServerId = activeServer?.id.orEmpty()
    val activeUid = activeServer?.userId.orEmpty()

    val initialCache = remember(activeServerId, activeUid) {
        if (activeServerId.isNotBlank() && activeUid.isNotBlank()) {
            homeCacheStore.loadSync(activeUid, activeServerId)
        } else {
            null
        }
    }

    var resumeItems by remember(activeServerId) { mutableStateOf(initialCache?.resumeItems.orEmpty()) }
    var views by remember(activeServerId) { mutableStateOf(initialCache?.views.orEmpty()) }
    var latestByViewId by remember(activeServerId) { mutableStateOf(initialCache?.latestByViewId.orEmpty()) }
    var rawShowcaseItems by remember(activeServerId) { mutableStateOf(initialCache?.showcaseItems.orEmpty()) }
    var rawShowcaseBadges by remember(activeServerId) { mutableStateOf(initialCache?.showcaseBadges.orEmpty()) }
    var cachedMovieCount by remember(activeServerId) { mutableIntStateOf(initialCache?.movieCount ?: 0) }
    var cachedSeriesCount by remember(activeServerId) { mutableIntStateOf(initialCache?.seriesCount ?: 0) }
    var cachedLibraryFingerprint by remember(activeServerId) { mutableStateOf(initialCache?.libraryFingerprint.orEmpty()) }
    val currentSortKey = "${currentCategorySort.first.name}:${currentCategorySort.second}:v2"
    val cacheMatchesSort = initialCache != null && initialCache.sortKey == currentSortKey
    var requestedViewIds by remember(activeServerId) {
        mutableStateOf(if (cacheMatchesSort) initialCache!!.latestByViewId.keys else emptySet())
    }
    var loadingViewIds by remember(activeServerId) { mutableStateOf<Set<String>>(emptySet()) }
    var failedViewIds by remember(activeServerId) { mutableStateOf<Set<String>>(emptySet()) }
    var initialLoading by remember(activeServerId) { mutableStateOf(activeServer != null && initialCache == null) }
    var isPullRefreshing by remember(activeServerId) { mutableStateOf(false) }
    var pageErrorMsg by remember(activeServerId) { mutableStateOf<String?>(null) }
    var forceReloadKey by remember(activeServerId) { mutableIntStateOf(0) }
    var silentRefreshKey by remember(activeServerId) { mutableIntStateOf(0) }
    var resumeTrigger by remember(activeServerId) { mutableIntStateOf(0) }
    var probeTrigger by remember(activeServerId) { mutableIntStateOf(0) }
    var showServerSheet by remember { mutableStateOf(false) }
    var pendingDeleteResumeItem by remember(activeServerId) { mutableStateOf<HomeResumeCardUi?>(null) }

    val listState = rememberLazyListState()
    var lastHandledTopTick by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledTopTick) {
            lastHandledTopTick = scrollToTopTrigger
            listState.animateScrollToItem(0)
        }
    }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val libraryCoverController = remember(context) {
        LibraryCoverFallbackController(SharedPrefsLibraryCoverCache.fromContext(context))
    }
    var fallbackLibraryCovers by remember(activeServerId) { mutableStateOf<Map<String, String>>(emptyMap()) }
    val homeLoader = remember(apiClient) {
        HomeLoader(apiClient, maxConcurrency = 4, serverIdProvider = { apiClient.activeServerId() })
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var resumedOnce = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (resumedOnce) {
                    val t0 = SystemClock.elapsedRealtime()
                    val hasContent = views.isNotEmpty()
                    Log.i("LgNav", "home_resume hasCachedContent=$hasContent views=${views.size} renderMs=${SystemClock.elapsedRealtime() - t0}")
                    if (pendingResumeRefreshAfterPlayback.getAndSet(false)) {
                        resumeTrigger++
                    } else if (hasContent) {
                        probeTrigger++
                    }
                }
                resumedOnce = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun saveHomeCache(markRefreshSuccess: Boolean = false) {
        if (activeServerId.isBlank() || activeUid.isBlank()) return
        val snapshot = HomeCacheData(
            userId = activeUid,
            serverId = activeServerId,
            resumeItems = resumeItems,
            views = views,
            latestByViewId = latestByViewId,
            showcaseItems = rawShowcaseItems,
            showcaseBadges = rawShowcaseBadges,
            movieCount = cachedMovieCount,
            seriesCount = cachedSeriesCount,
            libraryFingerprint = cachedLibraryFingerprint,
            sortKey = currentSortKey,
        )
        // Update in-memory cache synchronously so navigating away and returning immediately
        // restores every loaded category row with 0 requests and 0 spinners.
        homeCacheStore.updateMemory(snapshot, markRefreshSuccess = markRefreshSuccess)
        scope.launch {
            homeCacheStore.save(snapshot, markRefreshSuccess = markRefreshSuccess)
        }
    }

    fun loadCategoryIfNeeded(view: EmbyItem, force: Boolean = false) {
        if (activeUid.isBlank()) return
        if (!force && (view.id in requestedViewIds || view.id in loadingViewIds)) return
        requestedViewIds = requestedViewIds + view.id
        failedViewIds = failedViewIds - view.id
        loadingViewIds = loadingViewIds + view.id
        val (sortOption, sortDesc) = currentCategorySort
        scope.launch {
            try {
                // 0.4.11 女优馆(boxsets)在首页始终走作品数量倒序，不受电影分类全局排序影响
                val isBoxSets = view.collectionType.equals("boxsets", ignoreCase = true)
                val items = if (isBoxSets || (sortOption == CategorySortOption.DATE_CREATED && sortDesc)) {
                    homeLoader.loadCategoryRow(activeUid, view, limit = 16)
                } else {
                    val mode = CategoryListMode.fromCollectionType(view.collectionType)
                    apiClient.getCategoryItems(
                        userId = activeUid,
                        parentId = view.id,
                        startIndex = 0,
                        limit = 16,
                        listMode = mode,
                        sortBy = sortOption.sortBy,
                        sortOrder = sortOption.sortOrderParam(sortDesc),
                    ).items
                }
                latestByViewId = latestByViewId + (view.id to items)
                saveHomeCache(markRefreshSuccess = false)
            } catch (e: ApiException) {
                if (e.statusCode == 401) {
                    homeCacheStore.clearForServer(activeServerId)
                    sessionStore.removeServer(activeServerId)
                    onAuthExpired()
                    return@launch
                }
                failedViewIds = failedViewIds + view.id
            } catch (_: Exception) {
                failedViewIds = failedViewIds + view.id
            } finally {
                loadingViewIds = loadingViewIds - view.id
            }
        }
    }

    // Refresh ONLY Resume (1 request) when returning from playback within the 30-min cache window
    LaunchedEffect(resumeTrigger, activeServerId) {
        if (resumeTrigger <= 0 || activeUid.isBlank()) return@LaunchedEffect
        homeLoader.refreshResumeForCacheHit(userId = activeUid, limit = 20) { loaded ->
            resumeItems = loaded
            saveHomeCache(markRefreshSuccess = false)
        }
    }

    // 0.3.5 切回前台 / 返回首页时的分层智能变动检测：
    // - 超过 30 分钟：静默全刷一次；
    // - 超过 5 分钟：发 ~300B 轻量探针检测电影/剧集数量与最新入库 ID，有新片变动才无感刷新。
    LaunchedEffect(probeTrigger, activeServerId) {
        if (probeTrigger <= 0 || activeUid.isBlank()) return@LaunchedEffect
        val lastSuccessMs = homeCacheStore.getLastRefreshSuccessMs(activeUid, activeServerId)
        if (HomeRefreshPolicy.shouldAutoRefresh(hasInMemoryData = views.isNotEmpty(), lastRefreshSuccessMs = lastSuccessMs)) {
            silentRefreshKey++
            return@LaunchedEffect
        }
        val lastProbeMs = homeCacheStore.getLastProbeMs(activeServerId)
        if (!HomeRefreshPolicy.shouldProbeForChanges(lastProbeMs)) return@LaunchedEffect
        homeCacheStore.markProbeNow(activeServerId)
        val snap = runCatching { apiClient.probeLibrarySnapshot(activeUid) }.getOrNull() ?: return@LaunchedEffect
        val countsChanged = snap.movieCount != cachedMovieCount || snap.seriesCount != cachedSeriesCount
        if (snap.movieCount > 0 || snap.seriesCount > 0) {
            cachedMovieCount = snap.movieCount
            cachedSeriesCount = snap.seriesCount
        }
        val fpChanged = cachedLibraryFingerprint.isNotBlank() &&
            snap.fingerprint.isNotBlank() &&
            snap.fingerprint != cachedLibraryFingerprint
        cachedLibraryFingerprint = snap.fingerprint
        if (fpChanged) {
            Log.i("LgNav", "home_probe_detected_change server=$activeServerId fp=${snap.fingerprint}")
            silentRefreshKey++
        } else if (countsChanged) {
            saveHomeCache(markRefreshSuccess = false)
        }
    }

    // Initial load / pull-to-refresh / silent auto-refresh / multi-route 30-min latency probe
    LaunchedEffect(activeServerId, forceReloadKey, silentRefreshKey) {
        val server = activeServer
        if (server == null || !server.hasValidSession) {
            initialLoading = false
            return@LaunchedEffect
        }
        val uid = server.userId
        val isForced = forceReloadKey > 0
        val isSilent = silentRefreshKey > 0 && !isForced

        // Multi-route fastest selection (at most once per 30 min, unlocked only)
        if (ServerRouteSelector.shouldProbeRoutes(server)) {
            val updated = ServerRouteSelector.probeAndSelectFastest(server) { routeUrl ->
                apiClient.probeRouteLatencyMs(routeUrl)
            }
            sessionStore.updateServer(server.id) { current -> if (current == server) updated else current }
        }

        if (!isForced && !isSilent) {
            val mem = homeCacheStore.getMemoryCache(uid, server.id)
            val lastSuccessMs = homeCacheStore.getLastRefreshSuccessMs(uid, server.id)
            val shouldRefresh = HomeRefreshPolicy.shouldAutoRefresh(
                hasInMemoryData = mem != null && mem.views.isNotEmpty(),
                lastRefreshSuccessMs = lastSuccessMs,
            )
            if (!shouldRefresh) {
                initialLoading = false
                if (cachedMovieCount == 0 && cachedSeriesCount == 0) {
                    scope.launch {
                        val snap = runCatching { apiClient.probeLibrarySnapshot(uid) }.getOrNull() ?: return@launch
                        homeCacheStore.markProbeNow(server.id)
                        cachedMovieCount = snap.movieCount
                        cachedSeriesCount = snap.seriesCount
                        cachedLibraryFingerprint = snap.fingerprint
                        saveHomeCache(markRefreshSuccess = false)
                    }
                }
                if (pendingResumeRefreshAfterPlayback.getAndSet(false)) {
                    homeLoader.refreshResumeForCacheHit(userId = uid, limit = 20) { loaded ->
                        resumeItems = loaded
                        saveHomeCache(markRefreshSuccess = false)
                    }
                }
                return@LaunchedEffect
            }
        }

        if (views.isEmpty()) {
            initialLoading = true
        }
        if (isForced) {
            isPullRefreshing = true
            // Clear loaded flags so visible rows refresh cleanly
            requestedViewIds = emptySet()
            latestByViewId = emptyMap()
        } else if (isSilent) {
            // Silent refresh: keep existing cards visible (0 flicker) while re-fetching visible rows
            requestedViewIds = emptySet()
        }
        pageErrorMsg = null
        failedViewIds = emptySet()

        try {
            // Only load Resume + Views (2 requests). Visible category rows load lazily below.
            val loadedViews = homeLoader.loadInitialHeader(
                userId = uid,
                onResumeLoaded = { loaded -> resumeItems = loaded },
                onViewsLoaded = { v ->
                    views = v
                    initialLoading = false
                },
            )
            // 并行更新片库电影/剧集总数与指纹（不阻塞首屏）
            scope.launch {
                val snap = runCatching { apiClient.probeLibrarySnapshot(uid) }.getOrNull() ?: return@launch
                homeCacheStore.markProbeNow(server.id)
                cachedMovieCount = snap.movieCount
                cachedSeriesCount = snap.seriesCount
                cachedLibraryFingerprint = snap.fingerprint
                saveHomeCache(markRefreshSuccess = false)
            }
            homeCacheStore.save(
                HomeCacheData(
                    userId = uid,
                    serverId = server.id,
                    resumeItems = resumeItems,
                    views = loadedViews,
                    latestByViewId = latestByViewId,
                    showcaseItems = rawShowcaseItems,
                    showcaseBadges = rawShowcaseBadges,
                    movieCount = cachedMovieCount,
                    seriesCount = cachedSeriesCount,
                    libraryFingerprint = cachedLibraryFingerprint,
                    sortKey = currentSortKey,
                ),
                markRefreshSuccess = true,
            )
        } catch (e: ApiException) {
            if (e.statusCode == 401) {
                homeCacheStore.clearForServer(server.id)
                sessionStore.removeServer(server.id)
                onAuthExpired()
                return@LaunchedEffect
            }
            if (views.isEmpty()) {
                pageErrorMsg = "连不上服务器，检查一下地址或换条线路"
            }
        } catch (_: Exception) {
            if (views.isEmpty()) {
                pageErrorMsg = "连不上服务器，检查一下地址或换条线路"
            }
        } finally {
            initialLoading = false
            isPullRefreshing = false
        }
    }

    // Lazy-load ONLY visible category rows (plus 1 row ahead) as user scrolls
    val visibleViewIdsToLoad by remember(views, resumeItems.isNotEmpty()) {
        derivedStateOf {
            if (views.isEmpty()) return@derivedStateOf emptyList<EmbyItem>()
            val visibleKeys = listState.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
            val visibleViewIndices = visibleKeys
                .filter { it.startsWith("view_") }
                .mapNotNull { key ->
                    val id = key.removePrefix("view_")
                    views.indexOfFirst { it.id == id }.takeIf { it >= 0 }
                }
            if (visibleViewIndices.isEmpty()) {
                // Before first layout pass completes, load only first 2 categories (cold start <= 8)
                views.take(2)
            } else {
                val minIdx = visibleViewIndices.min()
                val maxIdx = (visibleViewIndices.max() + 1).coerceAtMost(views.lastIndex)
                views.subList(minIdx, maxIdx + 1)
            }
        }
    }

    // 0.3.7 分类页修改排序规则后回到首页，立即刷新首页各分类栏，保持内外排序一致
    var appliedHomeSort by remember(activeServerId) { mutableStateOf(currentCategorySort) }
    LaunchedEffect(currentCategorySort, activeServerId) {
        if (currentCategorySort != appliedHomeSort) {
            appliedHomeSort = currentCategorySort
            requestedViewIds = emptySet()
            failedViewIds = emptySet()
        }
    }

    LaunchedEffect(visibleViewIdsToLoad, activeServerId, forceReloadKey, silentRefreshKey, appliedHomeSort) {
        if (activeServer == null || views.isEmpty()) return@LaunchedEffect
        visibleViewIdsToLoad.forEach { view ->
            loadCategoryIfNeeded(view, force = false)
        }
    }

    val colors = LgTheme.colors
    val wallCache = remember(context) { com.liuguang.player.data.PosterWallCache.fromContext(context) }
    val pullState = rememberPullToRefreshState()
    val favVersion by FavoritesRefreshBus.version.collectAsState()
    var favoriteItems by remember(activeServerId) { mutableStateOf<List<EmbyItem>>(emptyList()) }
    val isGalleryServer = activeServer?.isGallery == true
    val showcaseItems = remember(rawShowcaseItems, rawShowcaseBadges, activeServerId, isGalleryServer) {
        val defaultBadge = if (isGalleryServer) "女优精选" else "精选推荐"
        rawShowcaseItems.mapNotNull { item ->
            val hdUrl = apiClient.primaryHdImageUrl(item, maxWidth = 1080, quality = 90) ?: return@mapNotNull null
            val ratingStr = item.communityRating?.takeIf { it > 0.0 }
                ?.let { String.format(java.util.Locale.US, "★ %.1f", it) }
            val yearStr = item.productionYear?.toString()
            HomeShowcaseItemUi(
                id = item.id,
                title = item.name,
                subtitle = listOfNotNull(yearStr, ratingStr).joinToString(" · "),
                badgeText = rawShowcaseBadges[item.id]?.takeIf { it.isNotBlank() } ?: defaultBadge,
                imageUrl = hdUrl,
                placeholderColor = homePlaceholderTone(item.id),
                rawItem = item,
            )
        }
    }

    // 预加载前 2 张轮播封面进 Coil，确保首张海报秒出
    LaunchedEffect(showcaseItems) {
        if (showcaseItems.isEmpty()) return@LaunchedEffect
        val loader = Coil.imageLoader(context)
        showcaseItems.take(2).forEach { entry ->
            val url = entry.imageUrl ?: return@forEach
            loader.enqueue(
                ImageRequest.Builder(context)
                    .data(url)
                    .build(),
            )
        }
    }

    var activeResumeIndex by remember(activeServerId) { mutableIntStateOf(0) }
    var settledResumeIndex by remember(activeServerId) { mutableIntStateOf(0) }

    // 0.3.3 首页精选展台：
    // 1. 接入 HomeCacheStore 内存/磁盘缓存（二次进入 0ms 秒出，与其他行同帧）；
    // 2. 全并行拉取（coroutineScope + async/awaitAll），冷启动由 3~9 次串行降为 1 次 RTT；
    // 3. 兼容流光画廊（优先老婆作品 + 剧情/LTX）与所有第三方 Emby 服（自动取电影/剧集库）。
    LaunchedEffect(activeServerId, activeUid, views, forceReloadKey, silentRefreshKey) {
        if (activeUid.isBlank() || views.isEmpty()) {
            if (activeUid.isBlank()) {
                rawShowcaseItems = emptyList()
                rawShowcaseBadges = emptyMap()
            }
            return@LaunchedEffect
        }
        // 已有缓存且非手动下拉/静默刷新时直接复用，不重复打网也不闪烁
        if (rawShowcaseItems.isNotEmpty() && forceReloadKey == 0 && silentRefreshKey == 0) {
            return@LaunchedEffect
        }
        val targetViews = pickShowcaseTargetViews(views, isGallery = isGalleryServer)
        if (targetViews.isEmpty()) {
            rawShowcaseItems = emptyList()
            rawShowcaseBadges = emptyMap()
            return@LaunchedEffect
        }

        fun hasPrimaryTag(item: EmbyItem): Boolean =
            item.imageTags.entries.any { it.key.equals("Primary", ignoreCase = true) && it.value.isNotBlank() }

        fun isStrictPortraitCover(item: EmbyItem): Boolean {
            if (!hasPrimaryTag(item)) return false
            val ratio = item.primaryImageAspectRatio ?: return false
            return ratio in 0.45..0.88
        }

        val collected = LinkedHashMap<String, Pair<EmbyItem, String?>>()
        val looseFallback = LinkedHashMap<String, Pair<EmbyItem, String?>>()

        coroutineScope {
            val wivesDeferred = async<List<String>> {
                if (isGalleryServer) {
                    runCatching { apiClient.getGalleryWives(force = forceReloadKey > 0) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
            }
            // 同时并行预拉通用库候选，流光无老婆或非流光服可直接零等待复用
            val generalDeferred = targetViews.map { view ->
                async<List<EmbyItem>> {
                    runCatching {
                        apiClient.getShowcaseItems(
                            userId = activeUid,
                            parentId = view.id,
                            personName = null,
                            limit = 14,
                        )
                    }.getOrDefault(emptyList())
                }
            }

            val wives: List<String> = wivesDeferred.await()
            if (wives.isNotEmpty()) {
                val activeWives = wives.take(3)
                val wifeResults: List<Pair<String, List<EmbyItem>>> = activeWives.flatMap { wife ->
                    targetViews.map { view ->
                        async<Pair<String, List<EmbyItem>>> {
                            wife to runCatching {
                                apiClient.getShowcaseItems(
                                    userId = activeUid,
                                    parentId = view.id,
                                    personName = wife,
                                    limit = 12,
                                )
                            }.getOrDefault(emptyList())
                        }
                    }
                }.awaitAll()

                for ((wife, items) in wifeResults) {
                    for (it in items) {
                        if (isStrictPortraitCover(it) && !collected.containsKey(it.id)) {
                            collected[it.id] = it to wife
                        }
                    }
                }
            }

            if (collected.isEmpty()) {
                val generalBatches = generalDeferred.awaitAll()
                for (items in generalBatches) {
                    for (it in items) {
                        if (isStrictPortraitCover(it) && !collected.containsKey(it.id)) {
                            collected[it.id] = it to null
                        } else if (!isGalleryServer && hasPrimaryTag(it) && !looseFallback.containsKey(it.id)) {
                            looseFallback[it.id] = it to null
                        }
                    }
                }
            }
        }

        val finalPool = if (collected.isNotEmpty()) collected else looseFallback
        val picked = finalPool.values.toList().shuffled().take(12)
        val defaultBadge = if (isGalleryServer) "女优精选" else "精选推荐"
        rawShowcaseItems = picked.map { it.first }
        rawShowcaseBadges = picked.associate { (item, wifeName) ->
            item.id to (if (!wifeName.isNullOrBlank()) "♥ $wifeName" else defaultBadge)
        }
        saveHomeCache()
    }

    // 0.3.0 保留欢迎页/登录页的 TMDB 热门竖版海报墙缓存，不再用首页 Emby 缩略图覆盖

    LaunchedEffect(activeServerId, favVersion, forceReloadKey) {
        val session = sessionStore.getSession()
        if (session == null || activeServer == null) {
            favoriteItems = emptyList()
            return@LaunchedEffect
        }
        runCatching { apiClient.getFavoriteItems(session.userId, limit = 16) }
            .onSuccess { favoriteItems = it }
    }

    LaunchedEffect(activeResumeIndex) {
        delay(300L)
        settledResumeIndex = activeResumeIndex
    }

    LaunchedEffect(listState.isScrollInProgress) {
        LgJankTracker.setHomeScrolling(listState.isScrollInProgress)
    }
    DisposableEffect(Unit) {
        onDispose { LgJankTracker.setHomeScrolling(false) }
    }

    // 氛围底小图：跟随“继续观看”当前最靠左完整显示那一张（停下 300ms 后切换），没有则取首个分类第一张
    val ambientImageUrl = remember(resumeItems, settledResumeIndex, views.firstOrNull()?.id, latestByViewId) {
        val currentResume = resumeItems.getOrNull(settledResumeIndex) ?: resumeItems.firstOrNull()
        val fromResume = if (currentResume != null) {
            (apiClient.resolveCardImage(currentResume, maxWidth = 96, quality = 70, preferThumb = true) as? CardImageResult.Url)?.url
        } else null
        if (!fromResume.isNullOrBlank()) {
            fromResume
        } else {
            val firstViewId = views.firstOrNull()?.id
            val firstPoster = firstViewId?.let { latestByViewId[it]?.firstOrNull() }
            if (firstPoster != null) {
                (apiClient.resolveCardImage(firstPoster, maxWidth = 96, quality = 70) as? CardImageResult.Url)?.url
            } else null
        }
    }

    val homeResumeUi = remember(resumeItems, activeServerId) {
        resumeItems.map { item ->
            val pos = item.userData?.playbackPositionTicks ?: 0L
            val total = item.runTimeTicks ?: 0L
            val frac = if (total > 0L && pos > 0L) (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
            val leftMin = if (total > pos) (((total - pos) / 10_000_000L) / 60L).coerceAtLeast(1L) else 0L
            val imgRes = apiClient.resolveCardImage(item = item, maxWidth = 480, quality = 85, preferThumb = true)
            HomeResumeCardUi(
                id = item.id,
                title = item.name,
                subtitle = item.seriesName ?: item.productionYear?.toString().orEmpty(),
                remainingLabel = if (leftMin > 0L) "剩余 $leftMin 分钟" else "",
                progressFraction = frac,
                imageUrl = (imgRes as? CardImageResult.Url)?.url,
                placeholderColor = homePlaceholderTone(item.id),
                rawItem = item,
            )
        }
    }

    val homeFavoritesUi = remember(favoriteItems, activeServerId) {
        favoriteItems.map { item ->
            val imgRes = apiClient.resolveCardImage(item, maxWidth = 300)
            HomePosterCardUi(
                id = item.id,
                title = item.name,
                year = item.productionYear?.toString().orEmpty(),
                imageUrl = (imgRes as? CardImageResult.Url)?.url,
                placeholderColor = homePlaceholderTone(item.id),
                rawItem = item,
            )
        }
    }
    val favoritesLandscape = remember(favoriteItems) { CardLayoutPolicy.shouldUseLandscape(favoriteItems) }

    val homeLibrariesUi = remember(views, latestByViewId, fallbackLibraryCovers, activeServerId) {
        views.mapIndexed { idx, view ->
            HomeLibraryCardUi(
                id = view.id,
                name = view.name,
                collectionType = view.collectionType,
                coverUrl = resolveLibraryCoverUrl(
                    apiClient = apiClient,
                    view = view,
                    loadedItems = latestByViewId[view.id].orEmpty(),
                    cachedFallbackUrl = fallbackLibraryCovers[view.id]
                        ?: libraryCoverController.resolveCachedOrServerCover(activeServerId, view) { null },
                ),
                placeholderColor = HOME_LIB_TONES[idx % HOME_LIB_TONES.size],
            )
        }
    }

    val homeRowsUi = remember(views, latestByViewId, loadingViewIds, requestedViewIds, failedViewIds, activeServerId) {
        views.map { view ->
            val rawRowItems = latestByViewId[view.id].orEmpty()
            val rowIsLandscape = CardLayoutPolicy.shouldUseLandscape(rawRowItems)
            val rowItems = rawRowItems.map { item ->
                val imgRes = apiClient.resolveCardImage(item, maxWidth = if (rowIsLandscape) 440 else 300)
                val isGenericFolder = PosterImageResolver.isGenericFolderCard(item)
                val imgUrl = if (isGenericFolder) null else (imgRes as? CardImageResult.Url)?.url
                val badge = when {
                    item.name.contains("4K", ignoreCase = true) -> "4K"
                    item.name.contains("中字") -> "中字"
                    else -> null
                }
                HomePosterCardUi(
                    id = item.id,
                    title = item.name,
                    year = item.productionYear?.toString().orEmpty(),
                    badge = badge,
                    imageUrl = imgUrl,
                    placeholderColor = homePlaceholderTone(item.id),
                    rawItem = item,
                )
            }
            HomeCategoryRowUi(
                viewId = view.id,
                viewName = view.name,
                collectionType = view.collectionType,
                items = rowItems,
                isLandscape = rowIsLandscape,
                isLoading = rowItems.isEmpty() && (view.id in loadingViewIds || view.id !in requestedViewIds),
                isFailed = rowItems.isEmpty() && view.id in failedViewIds,
            )
        }
    }

    val homeScrollFraction by remember(listState) {
        derivedStateOf {
            val idx = listState.firstVisibleItemIndex
            val off = listState.firstVisibleItemScrollOffset
            ((idx * 260f + off) / 900f).coerceIn(0f, 1f)
        }
    }
    var activeShowcaseIdx by remember(activeServerId) { mutableIntStateOf(0) }
    val activeShowcaseAmbientUrl = remember(rawShowcaseItems, activeShowcaseIdx, resumeItems, activeServerId) {
        val showcaseItem = rawShowcaseItems.getOrNull(activeShowcaseIdx) ?: rawShowcaseItems.firstOrNull()
        val sampleItem = showcaseItem ?: resumeItems.firstOrNull()
        sampleItem?.let { item ->
            if (!item.imageTags["Primary"].isNullOrBlank()) {
                apiClient.primaryImageUrl(item, maxWidth = 64, quality = 65)
            } else {
                apiClient.thumbImageUrl(item, maxWidth = 64, quality = 65)
            }
        }
    }
    val homeAmbientBackdrop = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        rememberLayerBackdrop()
    } else null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.detailDarkMatteBg),
    ) {
        com.liuguang.player.ui.components.lg.LgAmbientBackdrop(
            preset = com.liuguang.player.ui.components.lg.LgAmbientPreset.HOME,
            imageUrl = activeShowcaseAmbientUrl,
            scrollFraction = homeScrollFraction,
            modifier = Modifier
                .fillMaxSize()
                .then(if (homeAmbientBackdrop != null) Modifier.layerBackdrop(homeAmbientBackdrop) else Modifier),
        )

        androidx.compose.runtime.CompositionLocalProvider(LocalLgBackdrop provides homeAmbientBackdrop) {
        when {
            activeServer == null -> {
                EmptyNoServerState(
                    onLoginGallery = onLoginGallery,
                    onAddOtherServer = onAddOtherServer,
                )
            }
            initialLoading && views.isEmpty() -> LoadingView()
            pageErrorMsg != null && views.isEmpty() -> NetworkErrorView(
                message = pageErrorMsg!!,
                onRetry = { forceReloadKey++ },
            )
            else -> {
                PullToRefreshBox(
                    isRefreshing = isPullRefreshing,
                    onRefresh = { forceReloadKey++ },
                    state = pullState,
                    indicator = {
                        LgLiuguangRefreshIndicator(
                            pullProgress = pullState.distanceFraction.coerceIn(0f, 1f),
                            isRefreshing = isPullRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val homeLibraryCountLine = remember(cachedMovieCount, cachedSeriesCount) {
                        if (cachedMovieCount <= 0 && cachedSeriesCount <= 0) {
                            ""
                        } else {
                            buildList {
                                if (cachedMovieCount > 0) {
                                    add("电影 ${String.format(java.util.Locale.US, "%,d", cachedMovieCount)}")
                                }
                                if (cachedSeriesCount > 0) {
                                    add("剧集 ${String.format(java.util.Locale.US, "%,d", cachedSeriesCount)}")
                                }
                            }.joinToString("  ·  ")
                        }
                    }
                    HomeScreenContent(
                        serverName = activeServer?.displayName ?: "LGplayer",
                        serverInitial = activeServer?.displayName?.trim()?.firstOrNull()?.uppercase() ?: "流",
                        serverAvatarColor = if (activeServer?.isGallery != false) colors.primaryBlue else LgColors.Dark.otherServerAvatar,
                        serverIconUrl = activeServer?.iconUrl,
                        libraryCountLine = homeLibraryCountLine,
                        resumeItems = homeResumeUi,
                        favoriteItems = homeFavoritesUi,
                        favoritesLandscape = favoritesLandscape,
                        showcaseItems = showcaseItems,
                        libraries = homeLibrariesUi,
                        categoryRows = homeRowsUi,
                        listState = listState,
                        onOpenServerSheet = { showServerSheet = true },
                        onRefresh = { forceReloadKey++ },
                        onOpenSearch = onOpenSearch,
                        onOpenShowcaseItem = { it.rawItem?.let(onOpenItem) },
                        onShowcaseIndexChanged = { activeShowcaseIdx = it },
                        onOpenResumeItem = { it.rawItem?.let(onOpenItem) },
                        onLongClickResumeItem = { pendingDeleteResumeItem = it },
                        onResumeFirstVisibleChanged = { idx -> activeResumeIndex = idx },
                        onOpenAllFavorites = onOpenFavorites,
                        onOpenFavoriteItem = { it.rawItem?.let(onOpenItem) },
                        onOpenAllLibraries = onOpenAllLibraries,
                        onOpenLibrary = { lib ->
                            onOpenCategory(
                                lib.id,
                                lib.name,
                                CategoryListMode.fromCollectionType(lib.collectionType),
                            )
                        },
                        onVisibleLibrariesChanged = { visibleIds ->
                            if (activeUid.isBlank()) return@HomeScreenContent
                            visibleIds.forEach { libId ->
                                val view = views.firstOrNull { it.id == libId } ?: return@forEach
                                if (!libraryCoverController.needsNetworkFetch(activeServerId, view)) return@forEach
                                scope.launch {
                                    val fetchedUrl = libraryCoverController.fetchIfNeeded(activeServerId, view) { id ->
                                        val item = apiClient.getLibraryFallbackCoverItem(activeUid, id)
                                            ?: return@fetchIfNeeded null
                                        LibraryCoverPolicy.pickFallbackCoverUrl(
                                            item = item,
                                            thumbUrlProvider = { apiClient.thumbImageUrl(it, maxWidth = 480, quality = 80) },
                                            backdropUrlProvider = { apiClient.backdropImageUrl(it, maxWidth = 480, quality = 80) },
                                            primaryUrlProvider = { apiClient.primaryImageUrl(it, maxWidth = 360, quality = 80) },
                                        )
                                    }
                                    if (!fetchedUrl.isNullOrBlank()) {
                                        fallbackLibraryCovers = fallbackLibraryCovers + (libId to fetchedUrl)
                                    }
                                }
                            }
                        },
                        onOpenCategory = { row ->
                            onOpenCategory(
                                row.viewId,
                                row.viewName,
                                CategoryListMode.fromCollectionType(row.collectionType),
                            )
                        },
                        onOpenPosterItem = { it.rawItem?.let(onOpenItem) },
                        onRetryRow = { row ->
                            views.firstOrNull { it.id == row.viewId }?.let { loadCategoryIfNeeded(it, force = true) }
                        },
                    )
                }
            }
        }
        }
    }

    if (showServerSheet) {
        ServerSwitcherSheet(
            servers = servers,
            activeServerId = activeServer?.id,
            onDismiss = { showServerSheet = false },
            onSelectServer = { id -> sessionStore.setActiveServer(id) },
            onLoginGallery = onLoginGallery,
            onAddOtherServer = onAddOtherServer,
            onManageServers = onManageServers,
        )
    }

    pendingDeleteResumeItem?.let { target ->
        LgGlassDialog(
            title = "删除观看记录",
            onDismissRequest = { pendingDeleteResumeItem = null },
            confirmText = "删除",
            dismissText = "取消",
            destructive = true,
            onConfirm = {
                pendingDeleteResumeItem = null
                val uid = activeUid
                if (uid.isBlank()) return@LgGlassDialog
                val prevList = resumeItems
                resumeItems = prevList.filterNot { it.id == target.id }
                saveHomeCache()
                scope.launch {
                    try {
                        apiClient.removeFromResume(uid, target.id)
                        Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        resumeItems = prevList
                        saveHomeCache()
                        Toast.makeText(
                            context,
                            e.message?.takeIf { it.isNotBlank() } ?: "删除失败",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            },
        ) {
            Text(
                text = "将从继续观看中移除",
                style = LgTheme.type.footnote,
                color = colors.label2,
            )
        }
    }
}

private val HOME_LIB_TONES = listOf(
    LgColors.toneSlate,
    LgColors.toneUmber,
    LgColors.tonePlum,
    LgColors.tonePine,
    LgColors.toneIris,
    LgColors.toneTeal,
)

private fun homePlaceholderTone(seed: String): Color {
    val idx = (seed.hashCode() and 0x7fffffff) % HOME_LIB_TONES.size
    return HOME_LIB_TONES[idx]
}

data class HomeShowcaseItemUi(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val badgeText: String? = null,
    val imageUrl: String? = null,
    val placeholderColor: Color = LgColors.toneCharcoal,
    val rawItem: EmbyItem? = null,
)

internal fun pickShowcaseTargetViews(
    views: List<EmbyItem>,
    isGallery: Boolean = true,
): List<EmbyItem> {
    if (views.isEmpty()) return emptyList()
    if (isGallery) {
        val allMatching = views.filter { view ->
            val name = view.name.trim()
            name.contains("剧情") || name.contains("LTX", ignoreCase = true)
        }
        if (allMatching.isNotEmpty()) {
            val non115 = allMatching.filterNot { it.name.trim().startsWith("115") }
            return non115.ifEmpty { allMatching }
        }
    }
    // 兼容所有第三方 Emby 服务器（及无「剧情/LTX」命名库的场景）：优先电影/剧集/混合视频库，排除音乐/相册/电子书
    val excludedTypes = setOf("music", "audiobooks", "books", "photos", "playlists", "boxsets", "musicvideos", "livetv")
    val preferredTypes = setOf("movies", "tvshows", "mixed", "homevideos")
    val preferred = views.filter { view ->
        val ct = view.collectionType?.lowercase().orEmpty()
        ct in preferredTypes
    }
    if (preferred.isNotEmpty()) return preferred.take(4)
    val videoCandidates = views.filter { view ->
        val ct = view.collectionType?.lowercase().orEmpty()
        ct.isBlank() || ct !in excludedTypes
    }
    return videoCandidates.ifEmpty { views }.take(4)
}

data class HomeResumeCardUi(
    val id: String,
    val title: String,
    val subtitle: String,
    val remainingLabel: String,
    val progressFraction: Float,
    val imageUrl: String? = null,
    val placeholderColor: Color = LgColors.toneNavy,
    val rawItem: EmbyItem? = null,
)

data class HomeLibraryCardUi(
    val id: String,
    val name: String,
    val collectionType: String? = null,
    val coverUrl: String? = null,
    val placeholderColor: Color = LgColors.toneSlate,
)

data class HomePosterCardUi(
    val id: String,
    val title: String,
    val year: String,
    val badge: String? = null,
    val imageUrl: String? = null,
    val placeholderColor: Color = LgColors.toneCharcoal,
    val rawItem: EmbyItem? = null,
)

data class HomeCategoryRowUi(
    val viewId: String,
    val viewName: String,
    val collectionType: String? = null,
    val items: List<HomePosterCardUi>,
    val isLandscape: Boolean = false,
    val isLoading: Boolean = false,
    val isFailed: Boolean = false,
)

/**
 * 0.2.1.1 首页内容（Home.dc.html + 我的收藏 + 媒体库封面与全部页 + 横竖版自动切换 + 去掉“最新 · ”）。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreenContent(
    serverName: String,
    serverInitial: String,
    serverAvatarColor: Color,
    serverIconUrl: String? = null,
    libraryCountLine: String = "",
    resumeItems: List<HomeResumeCardUi>,
    favoriteItems: List<HomePosterCardUi> = emptyList(),
    favoritesLandscape: Boolean = false,
    showcaseItems: List<HomeShowcaseItemUi> = emptyList(),
    libraries: List<HomeLibraryCardUi>,
    categoryRows: List<HomeCategoryRowUi>,
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    onOpenServerSheet: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenShowcaseItem: (HomeShowcaseItemUi) -> Unit = {},
    onShowcaseIndexChanged: (Int) -> Unit = {},
    onOpenResumeItem: (HomeResumeCardUi) -> Unit = {},
    onLongClickResumeItem: (HomeResumeCardUi) -> Unit = {},
    onResumeFirstVisibleChanged: (Int) -> Unit = {},
    onOpenAllFavorites: () -> Unit = {},
    onOpenFavoriteItem: (HomePosterCardUi) -> Unit = {},
    onOpenAllLibraries: () -> Unit = {},
    onOpenLibrary: (HomeLibraryCardUi) -> Unit = {},
    onVisibleLibrariesChanged: (List<String>) -> Unit = {},
    onOpenCategory: (HomeCategoryRowUi) -> Unit = {},
    onOpenPosterItem: (HomePosterCardUi) -> Unit = {},
    onRetryRow: (HomeCategoryRowUi) -> Unit = {},
) {
    val colors = LgTheme.colors
    val backdrop = LocalLgBackdrop.current
    val resumeRowState = rememberLazyListState()

    // 首页整块高清展台：仅展示原图高清竖版封面，绝不降级使用 300px 列表缩略图导致发糊
    val effectiveShowcase = remember(showcaseItems) { showcaseItems }
    var stageIndex by remember(effectiveShowcase.size) { mutableIntStateOf(0) }
    var autoAdvanceResetKey by remember { mutableIntStateOf(0) }

    // 每 5 秒自动轮换下一张，并同步通知背景动态取色
    LaunchedEffect(stageIndex) {
        onShowcaseIndexChanged(stageIndex)
    }
    LaunchedEffect(effectiveShowcase.size, stageIndex, autoAdvanceResetKey) {
        if (effectiveShowcase.size > 1) {
            delay(5_000L)
            stageIndex = (stageIndex + 1) % effectiveShowcase.size
        }
    }

    val leftmostResumeIndex by remember {
        derivedStateOf {
            val firstFullyVisible = resumeRowState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.offset >= 0 }
                ?.index
            firstFullyVisible ?: resumeRowState.firstVisibleItemIndex
        }
    }
    LaunchedEffect(leftmostResumeIndex) {
        onResumeFirstVisibleChanged(leftmostResumeIndex)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 顶栏：晶莹玻璃服务器切换胶囊 + 搜索与刷新玻璃圆钮
        item(key = "home_top_bar", contentType = "top_bar") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .lgLiquidGlassButton(
                            onClick = onOpenServerSheet,
                            shape = RoundedCornerShape(20.dp),
                            fillColor = colors.glassFillButton,
                            backdrop = backdrop,
                        )
                        .padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(serverAvatarColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!serverIconUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = serverIconUrl,
                                contentDescription = serverName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(
                                text = serverInitial,
                                fontSize = LgType.footnote.fontSize,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            )
                        }
                    }
                    Text(
                        text = serverName,
                        fontSize = LgType.subhead.fontSize,
                        lineHeight = LgType.subhead.lineHeight,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lg_chevron_down),
                        contentDescription = "切换服务器",
                        tint = colors.label2,
                        modifier = Modifier.size(14.dp),
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LgGlassCircleButton(
                        iconRes = R.drawable.ic_lg_heart_outline,
                        contentDescription = "我的收藏",
                        onClick = onOpenAllFavorites,
                        size = 38.dp,
                        iconSize = 18.dp,
                    )
                    LgGlassCircleButton(
                        iconRes = R.drawable.ic_lg_refresh,
                        contentDescription = "刷新",
                        onClick = onRefresh,
                        size = 38.dp,
                        iconSize = 18.dp,
                    )
                }
            }
        }

        // 首页整块高清展台（用户老婆作品优先；无老婆显示女优竖版封面，只取剧情/剧情4K/LTX，每 5 秒自动轮换）
        if (effectiveShowcase.isNotEmpty()) {
            item(key = "home_collector_stage", contentType = "collector_stage") {
                val safeIdx = stageIndex.coerceIn(0, effectiveShowcase.lastIndex)
                val focused = effectiveShowcase[safeIdx]
                var dragAccum by remember { mutableStateOf(0f) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .aspectRatio(0.75f)
                        .clip(RoundedCornerShape(22.dp))
                        .background(focused.placeholderColor)
                        .pointerInput(effectiveShowcase.size) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragAccum = 0f },
                                onHorizontalDrag = { _, dragAmount -> dragAccum += dragAmount },
                                onDragEnd = {
                                    if (effectiveShowcase.size > 1) {
                                        if (dragAccum < -60f) {
                                            stageIndex = (stageIndex + 1) % effectiveShowcase.size
                                            autoAdvanceResetKey++
                                        } else if (dragAccum > 60f) {
                                            stageIndex = (stageIndex - 1 + effectiveShowcase.size) % effectiveShowcase.size
                                            autoAdvanceResetKey++
                                        }
                                    }
                                    dragAccum = 0f
                                },
                            )
                        }
                        .clickable {
                            if (focused.rawItem != null) {
                                onOpenShowcaseItem(focused)
                            }
                        },
                ) {
                    Crossfade(
                        targetState = focused,
                        animationSpec = tween(durationMillis = 480),
                        label = "homeShowcaseCrossfade",
                        modifier = Modifier.fillMaxSize(),
                    ) { entry ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(entry.placeholderColor),
                        ) {
                            if (!entry.imageUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = entry.imageUrl,
                                    contentDescription = entry.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }

                    // 顶部轻暗角保护角标
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(72.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.42f),
                                    1f to Color.Transparent,
                                ),
                            ),
                    )

                    // 底部暗色渐变承载片名与轮播指示点
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.36f)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.55f to Color.Black.copy(alpha = 0.58f),
                                    1f to Color.Black.copy(alpha = 0.88f),
                                ),
                            ),
                    )

                    // 左上角身份角标（老婆名 / 女优精选）
                    if (!focused.badgeText.isNullOrBlank()) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(14.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.48f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = focused.badgeText,
                                style = LgTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White.copy(alpha = 0.94f),
                                maxLines = 1,
                            )
                        }
                    }

                    // 底部片名、副标题与指示点
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = focused.title,
                            style = LgTheme.type.headline.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = focused.subtitle,
                                style = LgTheme.type.caption1.tabularNums(),
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (effectiveShowcase.size > 1) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(start = 10.dp),
                                ) {
                                    effectiveShowcase.indices.forEach { idx ->
                                        val isActive = idx == safeIdx
                                        Box(
                                            modifier = Modifier
                                                .height(5.dp)
                                                .width(if (isActive) 16.dp else 5.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (isActive) Color.White else Color.White.copy(alpha = 0.36f),
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 0.3.6 轮播图下方显示当前服务器的电影与剧集总数
        if (libraryCountLine.isNotBlank()) {
            item(key = "section_library_counts", contentType = "library_counts") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = libraryCountLine,
                            style = LgTheme.type.caption1.tabularNums(),
                            color = colors.label2,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // 继续观看
        if (resumeItems.isNotEmpty()) {
            item(key = "section_resume", contentType = "resume") {
                val haptic = LocalHapticFeedback.current
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeSectionTitle(title = "继续观看")
                    LazyRow(
                        state = resumeRowState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(resumeItems, key = { "resume_${it.id}" }, contentType = { "resume_card" }) { item ->
                            Column(
                                modifier = Modifier
                                    .width(228.dp)
                                    .combinedClickable(
                                        onClick = { onOpenResumeItem(item) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            onLongClickResumeItem(item)
                                        },
                                    ),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(128.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(item.placeholderColor),
                                ) {
                                    if (!item.imageUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = item.imageUrl,
                                            contentDescription = item.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    if (item.remainingLabel.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(start = 10.dp, bottom = 12.dp)
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(Color.Black.copy(alpha = 0.60f))
                                                .padding(horizontal = 7.dp, vertical = 3.dp),
                                        ) {
                                            Text(
                                                text = item.remainingLabel,
                                                fontSize = LgType.caption1.fontSize,
                                                lineHeight = LgType.caption1.lineHeight,
                                                color = colors.label,
                                                style = LgTheme.type.caption1.tabularNums(),
                                            )
                                        }
                                    }
                                    // 底部 3dp 进度条
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .background(Color.White.copy(alpha = 0.18f)),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(item.progressFraction.coerceIn(0f, 1f))
                                                .fillMaxHeight()
                                                .background(colors.progressBlue),
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = item.title,
                                        fontSize = LgType.subhead.fontSize,
                                        lineHeight = LgType.subhead.lineHeight,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (item.subtitle.isNotBlank()) {
                                        Text(
                                            text = item.subtitle,
                                            fontSize = LgType.footnote.fontSize,
                                            lineHeight = LgType.footnote.lineHeight,
                                            color = colors.label2,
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

        // 我的收藏已移至首页右上角爱心图标入口

        // 媒体库横向小卡（200×112 16:9，滚到可见才按需拉取缺失封面）
        if (libraries.isNotEmpty()) {
            item(key = "section_libraries", contentType = "libraries") {
                val libRowState = rememberLazyListState()
                LaunchedEffect(libRowState, libraries) {
                    snapshotFlow {
                        libRowState.layoutInfo.visibleItemsInfo.mapNotNull { info ->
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
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    HomeSectionTitle(
                        title = "媒体库",
                        actionText = "全部 ${libraries.size} 个",
                        onAction = onOpenAllLibraries,
                    )
                    LazyRow(
                        state = libRowState,
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(libraries, key = { "lib_${it.id}" }, contentType = { "lib_card" }) { lib ->
                            Box(
                                modifier = Modifier
                                    .width(200.dp)
                                    .height(112.dp)
                                    .clip(RoundedCornerShape(14.dp))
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
                                                0.30f to Color.Transparent,
                                                1.0f to Color.Black.copy(alpha = 0.65f),
                                            ),
                                        ),
                                )
                                Text(
                                    text = lib.name,
                                    fontSize = LgType.cardTitle.fontSize,
                                    lineHeight = LgType.footnote.lineHeight,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // 各库行（去掉“最新 · ”前缀，按横竖版自动切换）
        items(
            items = categoryRows,
            key = { "view_${it.viewId}" },
            contentType = { "category_row" },
        ) { row ->
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeSectionTitle(
                    title = row.viewName,
                    actionText = "全部",
                    onAction = { onOpenCategory(row) },
                )
                when {
                    row.items.isNotEmpty() -> {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(
                                row.items,
                                key = { "${row.viewId}_${it.id}" },
                                contentType = { if (row.isLandscape) "landscape_card" else "poster_card" },
                            ) { poster ->
                                HomeMediaCard(
                                    poster = poster,
                                    isLandscape = row.isLandscape,
                                    onClick = { onOpenPosterItem(poster) },
                                )
                            }
                        }
                    }
                    row.isFailed -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp)
                                .padding(horizontal = 16.dp)
                                .lgLiquidGlassButton(
                                    onClick = { onRetryRow(row) },
                                    shape = RoundedCornerShape(12.dp),
                                    fillColor = colors.glassFill,
                                    inheritBackdrop = false,
                                    interactionScale = 1.02f,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "加载失败，点击重试",
                                style = LgTheme.type.callout,
                                color = colors.label2,
                            )
                        }
                    }
                    row.isLoading -> {
                        PlaceholderPosterRow()
                    }
                    else -> {
                        Text(
                            text = "暂无内容",
                            style = LgTheme.type.footnote,
                            color = colors.label2,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeMediaCard(
    poster: HomePosterCardUi,
    isLandscape: Boolean,
    onClick: () -> Unit,
) {
    val colors = LgTheme.colors
    val cardW = if (isLandscape) 200.dp else 100.dp
    val cardH = if (isLandscape) 112.dp else 150.dp
    val itemIsLandscape = (poster.rawItem?.primaryImageAspectRatio ?: 0.0) >= CardLayoutPolicy.LANDSCAPE_ASPECT_THRESHOLD
    // 0.4.14 竖版行中若混入个别横版封面，用 Fit 完整居中显示，避免左右被裁切 60%
    val fitLandscapeInPortrait = !isLandscape && itemIsLandscape
    Column(
        modifier = Modifier
            .width(cardW)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(cardH)
                .clip(RoundedCornerShape(10.dp))
                .background(if (fitLandscapeInPortrait) Color(0xFF14151A) else poster.placeholderColor),
            contentAlignment = Alignment.Center,
        ) {
            if (!poster.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = poster.imageUrl,
                    contentDescription = poster.title,
                    contentScale = if (fitLandscapeInPortrait) ContentScale.Fit else ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (!poster.badge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color.Black.copy(alpha = 0.60f))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = poster.badge,
                        fontSize = LgType.caption2.fontSize,
                        lineHeight = LgType.caption1.lineHeight,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.label,
                    )
                }
            }
        }
        Column {
            Text(
                text = poster.title,
                fontSize = LgType.footnote.fontSize,
                lineHeight = LgType.footnote.lineHeight,
                fontWeight = FontWeight.Medium,
                color = colors.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!isLandscape && poster.year.isNotBlank()) {
                Text(
                    text = poster.year,
                    fontSize = LgType.caption1.fontSize,
                    lineHeight = LgType.caption1.lineHeight,
                    color = colors.label3,
                    style = LgTheme.type.caption1.tabularNums(),
                )
            }
        }
    }
}

@Composable
private fun HomeSectionTitle(
    title: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            fontSize = LgType.headline.fontSize,
            lineHeight = LgType.headline.lineHeight,
            fontWeight = FontWeight.SemiBold,
            color = colors.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!actionText.isNullOrBlank() && onAction != null) {
            Text(
                text = actionText,
                fontSize = LgType.subhead.fontSize,
                lineHeight = LgType.subhead.lineHeight,
                color = colors.accentBlue,
                modifier = Modifier
                    .lgLiquidGlassButton(
                        onClick = onAction,
                        shape = androidx.compose.foundation.shape.CircleShape,
                        inheritBackdrop = false,
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun EmptyNoServerState(
    modifier: Modifier = Modifier,
    onLoginGallery: () -> Unit,
    onAddOtherServer: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = LgSpacing.s24),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LgEmptyState(
            title = "还没有服务器",
            description = "",
        )
        Spacer(modifier = Modifier.height(LgSpacing.s16))
        LgPrimaryButton(
            text = "登录流光画廊",
            onClick = onLoginGallery,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(LgSpacing.s12))
        LgSecondaryButton(
            text = "添加其他 Emby 服务器",
            onClick = onAddOtherServer,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun PlaceholderPosterRow() {
    val colors = LgTheme.colors
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
    ) {
        items(4) {
            Column(modifier = Modifier.width(100.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.glassFill),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.75f)
                        .height(12.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(colors.glassFill),
                )
            }
        }
    }
}
