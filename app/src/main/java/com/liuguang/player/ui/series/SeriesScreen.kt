package com.liuguang.player.ui.series
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.ui.theme.LgColors

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liuguang.player.data.FavoriteTogglePolicy
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgBannerTone
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.LocalLgBannerState
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.components.lg.lgPrimaryGlassSurface
import kotlinx.coroutines.launch
import java.util.Locale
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.CardImageResult
import com.liuguang.player.data.DetailMemoryCache
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.GalleryFeatureGate
import com.liuguang.player.data.ItemPreviewCache
import com.liuguang.player.data.QualityLimitOption
import com.liuguang.player.player.DecodeMode
import com.liuguang.player.player.PlaybackPrewarmer
import com.liuguang.player.data.SeriesEpisodePickerPolicy
import com.liuguang.player.data.SeriesEpisodesMemoryCache
import com.liuguang.player.data.SessionStore
import com.liuguang.player.data.TimeTicks
import com.liuguang.player.ui.detail.DetailPhotoViewerDialog
import com.liuguang.player.ui.detail.DetailStillUi
import com.liuguang.player.ui.detail.DetailStillsPolicy
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.NetworkErrorView
import com.liuguang.player.ui.components.lg.LgBottomSheet
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgEpisodePickerSection
import com.liuguang.player.ui.components.lg.LgLargeTitleTopBar
import com.liuguang.player.ui.components.lg.LgLiuguangRefreshIndicator
import com.liuguang.player.ui.components.lg.LgPrimaryButton
import com.liuguang.player.ui.components.lg.LgSecondaryButton
import com.liuguang.player.ui.components.lg.LgSheetDetent
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.tabularNums
import com.liuguang.player.ui.viewmodel.SeriesViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeriesScreen(
    seriesId: String,
    initialTitle: String,
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    playbackPrewarmer: PlaybackPrewarmer,
    detailMemoryCache: DetailMemoryCache,
    seriesEpisodesMemoryCache: SeriesEpisodesMemoryCache,
    itemPreviewCache: ItemPreviewCache? = null,
    onBack: () -> Unit,
    onPlayEpisode: (EmbyItem) -> Unit,
    onOpenEpisodeDetail: (EmbyItem) -> Unit,
    onOpenPerson: (personId: String, personName: String, imageTag: String?) -> Unit = { _, _, _ -> },
    onOpenSimilarItem: (EmbyItem) -> Unit = {},
    onOpenGenre: (String) -> Unit = {},
    onOpenStudio: (String) -> Unit = {},
    viewModel: SeriesViewModel = viewModel(),
) {
    val colors = LgTheme.colors
    val uiState by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()
    val pullState = rememberPullToRefreshState()
    val serverId = apiClient.activeServerId()
    val scope = rememberCoroutineScope()
    val bannerState = LocalLgBannerState.current
    var overviewExpanded by remember(seriesId) { mutableStateOf(false) }
    var episodeAscending by remember(seriesId) { mutableStateOf(true) }
    var inspectedEpisode by remember { mutableStateOf<EmbyItem?>(null) }
    var localFavoriteOverride by remember(seriesId) { mutableStateOf<Boolean?>(null) }
    var similarItems by remember(seriesId, serverId) { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var viewerStillIndex by remember(seriesId) { mutableStateOf<Int?>(null) }

    val cachedPreview = remember(seriesId, serverId) {
        itemPreviewCache?.get(seriesId, serverId)
    }

    LaunchedEffect(serverId, seriesId) {
        val session = sessionStore.getSession() ?: return@LaunchedEffect
        viewModel.ensureLoaded(
            serverId = serverId,
            seriesId = seriesId,
            detailMemoryCache = detailMemoryCache,
            seriesEpisodesMemoryCache = seriesEpisodesMemoryCache,
            fetchDetail = { apiClient.getItemDetail(session.userId, seriesId) },
            fetchEpisodes = { apiClient.getSeriesEpisodes(session.userId, seriesId) },
        )
    }

    val seriesItem = uiState.seriesItem ?: cachedPreview

    // 0.4.3 剧集类似作品加载（含第三方 Emby 服同类型兜底）
    LaunchedEffect(serverId, seriesId, seriesItem?.genres) {
        val session = sessionStore.getSession() ?: return@LaunchedEffect
        val loaded = runCatching {
            apiClient.getSimilarItems(
                userId = session.userId,
                itemId = seriesId,
                limit = 12,
                fallbackGenres = seriesItem?.genres.orEmpty(),
                fallbackItemTypes = "Series",
            )
        }.getOrDefault(emptyList())
        if (loaded.isNotEmpty() || similarItems.isEmpty()) {
            similarItems = loaded
        }
    }
    val episodes = uiState.episodes
    val title = seriesItem?.name?.takeIf { it.isNotBlank() } ?: initialTitle.ifBlank { "番剧" }
    val primaryAction = remember(episodes) {
        SeriesEpisodePickerPolicy.resolvePrimaryAction(episodes)
    }
    // 仅预热主按钮对应的一集，启动播放器后由播放器接管。
    val owner = LocalLifecycleOwner.current
    val target = primaryAction?.episode?.takeIf {
        it.id.isNotBlank() && (it.seriesId.isNullOrBlank() || it.seriesId == seriesId)
    }
    var launched by remember(serverId, seriesId) { mutableStateOf(false) }
    val warming = remember(serverId, seriesId) { mutableStateOf<String?>(null) }
    val playEpisode: (EmbyItem) -> Unit = { ep ->
        launched = true
        warming.value?.takeIf { it != ep.id }?.let(playbackPrewarmer::releaseUnusedWarmController)
        warming.value = null
        onPlayEpisode(ep)
    }
    if (target != null && GalleryFeatureGate.enableDetailPlaybackPrefetch(sessionStore.getActiveServer())) {
        DisposableEffect(owner, serverId, seriesId, target.id) {
            fun releaseUnused() {
                if (warming.value == target.id) {
                    warming.value = null
                    playbackPrewarmer.releaseUnusedWarmController(target.id)
                }
            }
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_START && launched) {
                    launched = false
                } else if (event == Lifecycle.Event.ON_START &&
                    sessionStore.getQualityLimit() == QualityLimitOption.ORIGINAL &&
                    apiClient.activeServerId() == serverId
                ) {
                    val session = sessionStore.getSession() ?: return@LifecycleEventObserver
                    warming.value = target.id
                    playbackPrewarmer.warmUpController(target.id, DecodeMode.fromId(sessionStore.getDecodeModeId()))
                    playbackPrewarmer.prefetchForDetail(
                        userId = session.userId,
                        itemId = target.id,
                        token = session.accessToken,
                        resumePositionTicks = target.userData?.playbackPositionTicks ?: 0L,
                        localProxyEnabled = sessionStore.isLocalProxyEnabled(),
                    )
                } else if (event == Lifecycle.Event.ON_STOP) {
                    releaseUnused()
                }
            }
            owner.lifecycle.addObserver(observer)
            onDispose {
                owner.lifecycle.removeObserver(observer)
                releaseUnused()
            }
        }
    }
    val seasonGroups = remember(episodes) {
        val grouped = episodes.groupBy { it.parentIndexNumber ?: 1 }
        grouped.keys.sorted().map { seasonNum ->
            SeriesSeasonGroupUi(
                seasonNumber = seasonNum,
                label = "第 $seasonNum 季",
                episodes = grouped[seasonNum].orEmpty(),
            )
        }
    }
    val defaultSeason = primaryAction?.episode?.parentIndexNumber ?: seasonGroups.firstOrNull()?.seasonNumber ?: 1
    var selectedSeason by remember(seriesId, defaultSeason) { mutableStateOf(defaultSeason) }

    // 0.4.14 剧集详情页背景照片直接使用外层展示封面，分辨率上限提至 1440px（2K 屏高清锐利）
    val backdropUrl = remember(seriesItem?.id, seriesItem?.imageTags, seriesItem?.backdropImageTags, serverId) {
        seriesItem?.let {
            val primaryTag = it.imageTags.entries.firstOrNull { e -> e.key.equals("Primary", ignoreCase = true) }?.value
            when {
                !primaryTag.isNullOrBlank() -> apiClient.primaryImageUrl(it, maxWidth = 1440, quality = 92)
                else -> (apiClient.resolveCardImage(it, maxWidth = 1440, quality = 92) as? CardImageResult.Url)?.url
                    ?: apiClient.thumbImageUrl(it, maxWidth = 1440, quality = 90)
                    ?: apiClient.backdropImageUrl(it, maxWidth = 1440, quality = 90)
            }
        }
    }
    val ambientUrl = remember(seriesItem?.id, serverId) {
        seriesItem?.let {
            if (!it.imageTags["Primary"].isNullOrBlank()) {
                apiClient.primaryImageUrl(it, maxWidth = 64, quality = 65)
            } else {
                apiClient.thumbImageUrl(it, maxWidth = 64, quality = 65)
                    ?: apiClient.backdropImageUrl(it, maxWidth = 64, quality = 65)
            }
        }
    }
    val seriesScrollFraction by remember(listState) {
        derivedStateOf {
            val idx = listState.firstVisibleItemIndex
            val off = listState.firstVisibleItemScrollOffset
            ((idx * 260f + off) / 700f).coerceIn(0f, 1f)
        }
    }
    val seriesBackdrop = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        rememberLayerBackdrop()
    } else null
    val isFavorite = localFavoriteOverride ?: (seriesItem?.userData?.isFavorite == true)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        // 0.4.4 不再将隐藏在 detailDarkMatteBg 后方的取色层传入 LocalLgBackdrop，避免播放胶囊穿透采样出褐红杂色
        CompositionLocalProvider(LocalLgBackdrop provides null) {
        when {
            uiState.loading && seriesItem == null && episodes.isEmpty() -> LoadingView()
            uiState.errorMsg != null && episodes.isEmpty() -> NetworkErrorView(
                message = uiState.errorMsg!!,
                onRetry = {
                    val session = sessionStore.getSession() ?: return@NetworkErrorView
                    viewModel.refresh(
                        serverId = serverId,
                        seriesId = seriesId,
                        detailMemoryCache = detailMemoryCache,
                        seriesEpisodesMemoryCache = seriesEpisodesMemoryCache,
                        fetchDetail = { apiClient.getItemDetail(session.userId, seriesId) },
                        fetchEpisodes = { apiClient.getSeriesEpisodes(session.userId, seriesId) },
                    )
                },
            )
            else -> {
                val watchedCount = episodes.count { it.userData?.played == true }
                val datePart = seriesItem?.premiereDate?.take(10)?.takeIf { it.length == 10 }
                    ?: seriesItem?.productionYear?.toString()
                val genresPart = seriesItem?.genres?.take(2)?.joinToString(" / ")?.takeIf { it.isNotBlank() }
                val epRuntimeMin = seriesItem?.runTimeTicks?.takeIf { it > 0L }
                    ?.let { ((it / 10_000_000L) / 60L).coerceAtLeast(1L) }
                    ?.let { "${it}分钟" }
                val metaLine = buildList {
                    datePart?.let { add(it) }
                    genresPart?.let { add(it) }
                    epRuntimeMin?.let { add(it) }
                    if (seasonGroups.size > 1) add("${seasonGroups.size} 季")
                    if (episodes.isNotEmpty()) add("共 ${episodes.size} 集")
                    if (watchedCount > 0) add("已看 $watchedCount")
                }.joinToString(" · ")
                val ratingText = seriesItem?.communityRating?.takeIf { it > 0.0 }
                    ?.let { String.format(Locale.US, "%.1f", it) }
                val criticRatingText = seriesItem?.criticRating?.takeIf { it > 0.0 }?.let { "${it.toInt()}%" }
                val officialRating = seriesItem?.officialRating?.trim()?.takeIf { it.isNotBlank() }

                val primaryEp = primaryAction?.episode
                val primaryTitle = if (primaryEp != null) {
                    val s = primaryEp.parentIndexNumber
                    val e = primaryEp.indexNumber
                    val hasResume = (primaryEp.userData?.playbackPositionTicks ?: 0L) >= TimeTicks.TICKS_PER_SECOND
                    val verb = if (hasResume) "继续播放" else "开始播放"
                    when {
                        s != null && e != null -> "$verb 第 $s 季 第 $e 集"
                        e != null -> "$verb 第 $e 集"
                        else -> primaryAction.label
                    }
                } else null
                val primarySub = primaryEp?.let { ep ->
                    val pos = ep.userData?.playbackPositionTicks ?: 0L
                    val total = ep.runTimeTicks ?: 0L
                    if (total > pos && pos >= TimeTicks.TICKS_PER_SECOND) {
                        val min = (((total - pos) / 10_000_000L) / 60L).coerceAtLeast(1L)
                        "剩余 $min 分钟"
                    } else if (total > 0L) {
                        val min = ((total / 10_000_000L) / 60L).coerceAtLeast(1L)
                        "$min 分钟"
                    } else ""
                }.orEmpty()

                val currentSeasonEpisodes = seasonGroups.firstOrNull { it.seasonNumber == selectedSeason }?.episodes
                    ?: episodes
                val orderedSeasonEpisodes = if (episodeAscending) currentSeasonEpisodes else currentSeasonEpisodes.asReversed()
                val epCells = orderedSeasonEpisodes.mapIndexed { idx, ep ->
                    val isCur = ep.id == primaryEp?.id
                    val isWatched = ep.userData?.played == true
                    val pos = ep.userData?.playbackPositionTicks ?: 0L
                    val total = ep.runTimeTicks ?: 0L
                    val frac = if (total > 0L && pos > 0L) (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    val durText = total.takeIf { it > 0L }?.let {
                        val m = ((it / 10_000_000L) / 60L).coerceAtLeast(1L)
                        "${m}分钟"
                    }.orEmpty()
                    val epThumb = if (!ep.imageTags["Primary"].isNullOrBlank()) {
                        apiClient.primaryImageUrl(ep, maxWidth = 360, quality = 78)
                    } else {
                        apiClient.thumbImageUrl(ep, maxWidth = 360, quality = 78) ?: backdropUrl
                    }
                    SeriesEpisodeCellUi(
                        id = ep.id,
                        numberText = (ep.indexNumber ?: (idx + 1)).toString(),
                        isCurrent = isCur,
                        isWatched = isWatched,
                        progressFraction = if (isCur) frac.coerceAtLeast(0.15f) else frac,
                        episodeTitle = ep.name.trim(),
                        episodeOverview = ep.overview?.trim().orEmpty(),
                        durationText = durText,
                        thumbUrl = epThumb,
                        rawEpisode = ep,
                    )
                }

                val nextUp = remember(episodes, primaryEp?.id, serverId) {
                    val curIdx = primaryEp?.let { p -> episodes.indexOfFirst { it.id == p.id } } ?: -1
                    val start = if (curIdx >= 0) curIdx + 1 else 0
                    episodes.drop(start).take(2).mapIndexed { i, ep ->
                        val epPrefix = ep.indexNumber?.let { "第 $it 集 · " }.orEmpty()
                        val durMin = ep.runTimeTicks?.takeIf { it > 0L }?.let { ((it / 10_000_000L) / 60L).coerceAtLeast(1L) }
                        val thumb = apiClient.thumbImageUrl(ep, maxWidth = 320, quality = 80)
                        SeriesNextEpisodeUi(
                            id = ep.id,
                            title = "$epPrefix${ep.name}",
                            durationText = durMin?.let { "$it 分钟" }.orEmpty(),
                            thumbUrl = thumb,
                            placeholderColor = if (i % 2 == 0) LgColors.tonePine else LgColors.toneSteel,
                            rawEpisode = ep,
                        )
                    }
                }

                val primaryProgressFraction = primaryEp?.let { ep ->
                    val pos = ep.userData?.playbackPositionTicks ?: 0L
                    val total = ep.runTimeTicks ?: 0L
                    if (total > 0L && pos > 0L) (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                } ?: 0f
                val seriesGenres = remember(seriesItem?.id, seriesItem?.genres) {
                    seriesItem?.genres?.map { it.trim() }?.filter { it.isNotEmpty() }?.distinct().orEmpty()
                }
                val seriesCast = remember(seriesItem?.id, seriesItem?.people, serverId) {
                    val palette = LgColors.placeholderTones
                    seriesItem?.people.orEmpty()
                        .filter { it.name.isNotBlank() }
                        .distinctBy { it.id.ifBlank { it.name.trim() } }
                        .take(18)
                        .mapIndexed { idx, p ->
                            val avatarUrl = if (p.id.isNotBlank() && !p.primaryImageTag.isNullOrBlank()) {
                                apiClient.imageUrl(p.id, maxWidth = 180, quality = 80, imageType = "Primary", tag = p.primaryImageTag)
                            } else null
                            SeriesCastUi(
                                id = p.id,
                                name = p.name.trim(),
                                role = p.role?.trim().orEmpty().ifBlank { if (p.type.equals("Director", true)) "导演" else "演员" },
                                avatarUrl = avatarUrl,
                                imageTag = p.primaryImageTag,
                                placeholderColor = palette[idx % palette.size],
                            )
                        }
                }
                val seriesStills = remember(seriesItem?.id, seriesItem?.backdropImageTags, serverId) {
                    val item = seriesItem ?: return@remember emptyList()
                    val entries = DetailStillsPolicy.extractStillEntries(item.backdropImageTags)
                    if (entries.isNotEmpty()) {
                        entries.map { entry ->
                            apiClient.backdropImageUrlAt(item.id, entry.index, entry.tag, maxWidth = 640, quality = 82)
                        }
                    } else {
                        // 0.4.3 兼容第三方 Emby 服（单张 Backdrop 时仍展示艺术图）
                        val firstTag = item.backdropImageTags.firstOrNull()?.trim().orEmpty()
                        if (firstTag.isNotEmpty()) {
                            listOf(apiClient.backdropImageUrlAt(item.id, 0, firstTag, maxWidth = 640, quality = 82))
                        } else {
                            emptyList()
                        }
                    }
                }
                val seriesSimilarUi = remember(similarItems, serverId) {
                    val palette = LgColors.placeholderTones
                    similarItems.mapIndexed { idx, sim ->
                        val imgRes = apiClient.resolveCardImage(sim, maxWidth = 300)
                        SeriesSimilarUi(
                            id = sim.id,
                            title = sim.name,
                            year = sim.productionYear?.toString().orEmpty(),
                            imageUrl = (imgRes as? CardImageResult.Url)?.url,
                            placeholderColor = palette[idx % palette.size],
                            rawItem = sim,
                        )
                    }
                }
                val seriesInfoPairs = remember(seriesItem, seasonGroups.size, episodes.size, datePart, epRuntimeMin, ratingText, officialRating) {
                    buildList {
                        datePart?.let { add("首播日期" to it) }
                        if (seasonGroups.isNotEmpty()) add("季数" to "${seasonGroups.size} 季")
                        if (episodes.isNotEmpty()) add("总集数" to "共 ${episodes.size} 集")
                        epRuntimeMin?.let { add("单集时长" to it) }
                        ratingText?.let { add("评分" to "★ $it") }
                        officialRating?.let { add("分级" to it) }
                        seriesItem?.studios?.map { it.name.trim() }?.filter { it.isNotEmpty() }?.distinct()
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { add("出品方" to it.joinToString(" · ")) }
                        seriesItem?.originalTitle?.trim()?.takeIf { it.isNotBlank() && it != title }
                            ?.let { add("原名" to it) }
                    }
                }
                val isAllPlayed = episodes.isNotEmpty() && watchedCount == episodes.size

                PullToRefreshBox(
                    isRefreshing = uiState.isPullRefreshing,
                    onRefresh = {
                        val session = sessionStore.getSession() ?: return@PullToRefreshBox
                        viewModel.refresh(
                            serverId = serverId,
                            seriesId = seriesId,
                            detailMemoryCache = detailMemoryCache,
                            seriesEpisodesMemoryCache = seriesEpisodesMemoryCache,
                            fetchDetail = { apiClient.getItemDetail(session.userId, seriesId) },
                            fetchEpisodes = { apiClient.getSeriesEpisodes(session.userId, seriesId) },
                        )
                    },
                    state = pullState,
                    indicator = {
                        LgLiuguangRefreshIndicator(
                            pullProgress = pullState.distanceFraction.coerceIn(0f, 1f),
                            isRefreshing = uiState.isPullRefreshing,
                            modifier = Modifier.align(Alignment.TopCenter),
                        )
                    },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    SeriesScreenContent(
                        title = title,
                        metaLine = metaLine,
                        genres = seriesGenres,
                        ratingText = ratingText,
                        criticRatingText = criticRatingText,
                        officialRating = officialRating,
                        backdropUrl = backdropUrl,
                        posterAspectRatio = seriesItem?.primaryImageAspectRatio,
                        primaryTitle = primaryTitle,
                        primarySubtitle = primarySub,
                        primaryProgressFraction = primaryProgressFraction,
                        isPlayed = isAllPlayed,
                        isFavorite = isFavorite,
                        onPlayFromStart = {
                            val firstEp = currentSeasonEpisodes.firstOrNull() ?: episodes.firstOrNull()
                            firstEp?.let(playEpisode)
                        },
                        onToggleFavorite = {
                            val session = sessionStore.getSession() ?: return@SeriesScreenContent
                            scope.launch {
                                FavoriteTogglePolicy.toggleOptimistically(
                                    currentFavorite = isFavorite,
                                    applyLocal = { localFavoriteOverride = it },
                                    remoteCall = { target -> apiClient.setFavorite(session.userId, seriesId, target) },
                                    onError = { bannerState?.show("收藏操作失败，请重试", LgBannerTone.Danger) },
                                )
                            }
                        },
                        overview = seriesItem?.overview?.trim().orEmpty(),
                        overviewExpanded = overviewExpanded,
                        seasons = seasonGroups.map { it.seasonNumber to it.label },
                        selectedSeason = selectedSeason,
                        episodeAscending = episodeAscending,
                        onToggleEpisodeOrder = { episodeAscending = !episodeAscending },
                        episodes = epCells,
                        cast = seriesCast,
                        stills = seriesStills,
                        similarItems = seriesSimilarUi,
                        infoPairs = seriesInfoPairs,
                        nextEpisodes = nextUp,
                        listState = listState,
                        onBack = onBack,
                        onPrimaryPlay = { primaryEp?.let(playEpisode) },
                        onToggleOverview = { overviewExpanded = !overviewExpanded },
                        onSelectSeason = { selectedSeason = it },
                        onClickEpisode = { it.rawEpisode?.let(playEpisode) },
                        onLongPressEpisode = { it.rawEpisode?.let { ep -> inspectedEpisode = ep } },
                        onClickNextEpisode = { it.rawEpisode?.let(playEpisode) },
                        onClickCast = { person ->
                            if (person.id.isNotBlank()) onOpenPerson(person.id, person.name, person.imageTag)
                        },
                        onClickSimilar = { sim -> sim.rawItem?.let(onOpenSimilarItem) },
                        onClickGenre = onOpenGenre,
                        onClickStill = { idx -> viewerStillIndex = idx },
                    )
                    val activeStillIdx = viewerStillIndex
                    if (activeStillIdx != null && seriesStills.isNotEmpty()) {
                        DetailPhotoViewerDialog(
                            stills = seriesStills.mapIndexed { idx, url ->
                                DetailStillUi(index = idx, thumbUrl = url, fullUrl = url.replace("maxWidth=640", "maxWidth=1920"))
                            },
                            initialIndex = activeStillIdx,
                            onDismiss = { viewerStillIndex = null },
                        )
                    }
                }
            }
        }
        }
    }

    val epSheet = inspectedEpisode
    if (epSheet != null) {
        val epTitle = buildString {
            epSheet.indexNumber?.let { append("第 $it 集 · ") }
            append(epSheet.name.ifBlank { "分集" })
        }
        val durationText = epSheet.runTimeTicks?.takeIf { it > 0L }?.let { "时长 ${TimeTicks.formatTicks(it)}" }
        LgBottomSheet(
            visible = true,
            onDismiss = { inspectedEpisode = null },
            title = epTitle,
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s8),
                verticalArrangement = Arrangement.spacedBy(LgSpacing.s12),
            ) {
                if (!durationText.isNullOrBlank()) {
                    Text(
                        text = durationText,
                        style = LgTheme.type.footnote.tabularNums(),
                        color = colors.label2,
                    )
                }
                val epOverview = epSheet.overview?.trim().orEmpty()
                if (epOverview.isNotEmpty()) {
                    Text(
                        text = epOverview,
                        style = LgTheme.type.body,
                        color = colors.label2,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.height(LgSpacing.s4))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LgSpacing.cardGap),
                ) {
                    LgPrimaryButton(
                        text = "播放",
                        onClick = {
                            inspectedEpisode = null
                            playEpisode(epSheet)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    LgSecondaryButton(
                        text = "查看详情",
                        onClick = {
                            inspectedEpisode = null
                            onOpenEpisodeDetail(epSheet)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(LgSpacing.s16))
            }
        }
    }
}

private data class SeriesSeasonGroupUi(
    val seasonNumber: Int,
    val label: String,
    val episodes: List<EmbyItem>,
)

data class SeriesEpisodeCellUi(
    val id: String,
    val numberText: String,
    val isCurrent: Boolean = false,
    val isWatched: Boolean = false,
    val progressFraction: Float = 0f,
    val episodeTitle: String = "",
    val episodeOverview: String = "",
    val durationText: String = "",
    val thumbUrl: String? = null,
    val rawEpisode: EmbyItem? = null,
)

data class SeriesNextEpisodeUi(
    val id: String,
    val title: String,
    val durationText: String,
    val thumbUrl: String? = null,
    val placeholderColor: Color = LgColors.tonePine,
    val rawEpisode: EmbyItem? = null,
)

data class SeriesCastUi(
    val id: String,
    val name: String,
    val role: String = "",
    val avatarUrl: String? = null,
    val imageTag: String? = null,
    val placeholderColor: Color = LgColors.toneSteel,
)

data class SeriesSimilarUi(
    val id: String,
    val title: String,
    val year: String = "",
    val imageUrl: String? = null,
    val placeholderColor: Color = LgColors.toneSlate,
    val rawItem: EmbyItem? = null,
)

/**
 * 0.4.0 剧集详情页内容：布局、按钮位置与元数据 1:1 对齐电影详情页，剧集区采用横向 16:9 剧照大卡。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun SeriesScreenContent(
    title: String,
    metaLine: String,
    backdropUrl: String? = null,
    posterAspectRatio: Double? = null,
    primaryTitle: String? = null,
    primarySubtitle: String = "",
    overview: String = "",
    overviewExpanded: Boolean = false,
    seasons: List<Pair<Int, String>> = emptyList(),
    selectedSeason: Int = 1,
    episodes: List<SeriesEpisodeCellUi> = emptyList(),
    nextEpisodes: List<SeriesNextEpisodeUi> = emptyList(),
    listState: androidx.compose.foundation.lazy.LazyListState = rememberLazyListState(),
    onBack: () -> Unit = {},
    onPrimaryPlay: () -> Unit = {},
    onToggleOverview: () -> Unit = {},
    onSelectSeason: (Int) -> Unit = {},
    onClickEpisode: (SeriesEpisodeCellUi) -> Unit = {},
    onLongPressEpisode: (SeriesEpisodeCellUi) -> Unit = {},
    onClickNextEpisode: (SeriesNextEpisodeUi) -> Unit = {},
    genres: List<String> = emptyList(),
    ratingText: String? = null,
    criticRatingText: String? = null,
    officialRating: String? = null,
    primaryProgressFraction: Float = 0f,
    isPlayed: Boolean = false,
    isFavorite: Boolean = false,
    onPlayFromStart: (() -> Unit)? = null,
    onToggleFavorite: (() -> Unit)? = null,
    episodeAscending: Boolean = true,
    onToggleEpisodeOrder: () -> Unit = {},
    cast: List<SeriesCastUi> = emptyList(),
    stills: List<String> = emptyList(),
    similarItems: List<SeriesSimilarUi> = emptyList(),
    infoPairs: List<Pair<String, String>> = emptyList(),
    onClickCast: (SeriesCastUi) -> Unit = {},
    onClickSimilar: (SeriesSimilarUi) -> Unit = {},
    onClickGenre: (String) -> Unit = {},
    onClickStill: (Int) -> Unit = {},
) {
    val colors = LgTheme.colors
    val backdrop = LocalLgBackdrop.current
    val configuration = LocalConfiguration.current
    val isLandscapeHero = (posterAspectRatio ?: 0.0) >= 1.15
    val heroHeightDp = remember(configuration.screenWidthDp, configuration.screenHeightDp, posterAspectRatio) {
        if (isLandscapeHero) {
            val ar = (posterAspectRatio ?: 1.5).coerceIn(1.25, 1.90)
            ((configuration.screenWidthDp / ar).toFloat() + 14f).coerceIn(210f, 300f).dp
        } else {
            (configuration.screenHeightDp * 0.44f).coerceIn(320f, 390f).dp
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(colors.detailDarkMatteBg)) {
        // 0.4.12 整页封面动态取色氛围底（下半部自动随封面主色调柔和变换）
        com.liuguang.player.ui.components.lg.LgDetailDynamicAmbientBackground(
            posterUrl = backdropUrl,
        )
        // 0.4.15 单层完整满宽封面自然向下淡出融入封面动态取色底（横版封面自动贴合实际高度无空白断层）
        com.liuguang.player.ui.components.lg.LgDetailExtendedPosterBackdrop(
            posterUrl = backdropUrl,
            contentDescription = title,
            heroHeightDp = heroHeightDp,
            listState = listState,
            isLandscapeCover = isLandscapeHero,
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 44.dp),
        ) {
            // 1. 保持原有 heroHeightDp 占位与底部居中粗体片名，透明透出后方延伸虚化封面
            item(key = "series_hero", contentType = "hero") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(heroHeightDp),
                ) {
                    // 居中粗体片名压在头图底部（与电影详情页完全一致）
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = title,
                            style = LgTheme.type.detailTitle.copy(
                                shadow = Shadow(
                                    color = Color.Black.copy(alpha = 0.55f),
                                    offset = Offset(0f, 1.5f),
                                    blurRadius = 6f,
                                ),
                            ),
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 2. 与电影详情页 1:1 一致的 3 行元数据 + 水晶玻璃播放胶囊 + 下方居中纯图标操作行
            item(key = "series_meta_and_actions", contentType = "meta_actions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 第 1 行：珊瑚红星评分 + 番茄影评率 + 细框分级标
                    if (!ratingText.isNullOrBlank() || !criticRatingText.isNullOrBlank() || !officialRating.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!ratingText.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "★",
                                        style = LgTheme.type.footnote,
                                        color = colors.ratingStarCoral,
                                    )
                                    Text(
                                        text = ratingText,
                                        style = LgTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                                        color = Color.White.copy(alpha = 0.92f),
                                    )
                                }
                            }
                            if (!criticRatingText.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(text = "🍅", style = LgTheme.type.caption1)
                                    Text(
                                        text = criticRatingText,
                                        style = LgTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                                        color = Color.White.copy(alpha = 0.92f),
                                    )
                                }
                            }
                            if (!officialRating.isNullOrBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .border(0.8.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = officialRating,
                                        style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium).tabularNums(),
                                        color = Color.White.copy(alpha = 0.90f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // 第 2 行：日期 · 季数 · 集数 · 单集时长
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = LgTheme.type.footnote.tabularNums(),
                            color = Color.White.copy(alpha = 0.84f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 20.dp),
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                    }

                    // 第 3 行：0.4.12 方案 B 可点击透明水晶微胶囊类型标签
                    if (genres.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        FlowRow(
                            modifier = Modifier.padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            genres.take(4).forEach { genre ->
                                com.liuguang.player.ui.components.lg.LgDetailGenreChip(
                                    text = genre,
                                    onClick = { onClickGenre(genre) },
                                )
                            }
                        }
                    }

                    // 标志性水晶玻璃主播放胶囊（36dp 水平缩进、48dp 高、内置进度层，与电影详情页 1:1 统一）
                    if (!primaryTitle.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 36.dp)
                                .height(48.dp)
                                .lgLiquidGlassButton(
                                    onClick = onPrimaryPlay,
                                    shape = RoundedCornerShape(24.dp),
                                    fillColor = com.liuguang.player.ui.components.lg.LgLiquidGlassDefaults.ProminentFill,
                                    rimIntensity = 1.1f,
                                    backdrop = backdrop,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (primaryProgressFraction > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .fillMaxWidth(primaryProgressFraction.coerceIn(0f, 1f))
                                        .height(2.5.dp)
                                        .background(Color.White.copy(alpha = 0.55f)),
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 20.dp),
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lg_play_filled),
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (primarySubtitle.isNotBlank()) "$primaryTitle · $primarySubtitle" else primaryTitle,
                                    style = LgTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        // 0.4.13 方案 B：与播放按钮完全同宽左右对齐（padding horizontal = 36dp，等宽均分）
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 36.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            com.liuguang.player.ui.components.lg.LgDetailActionPill(
                                iconRes = R.drawable.ic_lg_check,
                                label = "已看",
                                active = isPlayed,
                                activeAccent = colors.success,
                                onClick = {},
                                modifier = Modifier.weight(1f),
                            )
                            if (onToggleFavorite != null) {
                                com.liuguang.player.ui.components.lg.LgDetailActionPill(
                                    iconRes = if (isFavorite) R.drawable.ic_lg_heart_filled else R.drawable.ic_lg_heart_outline,
                                    label = if (isFavorite) "已收藏" else "收藏",
                                    active = isFavorite,
                                    activeAccent = colors.favoritePink,
                                    onClick = onToggleFavorite,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            // 3. 简洁简介正文（直接紧跟操作图标，与电影详情页完全一致，点击展开/收起）
            if (overview.isNotBlank()) {
                item(key = "series_overview", contentType = "overview") {
                    Text(
                        text = overview,
                        style = LgTheme.type.detailMeta,
                        color = Color.White.copy(alpha = 0.84f),
                        maxLines = if (overviewExpanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp)
                            .clickable(onClick = onToggleOverview),
                    )
                }
            }

            // 4. 「剧集」横向 16:9 剧照大卡（带集数角标、进度条、每集标题与 2 行简介 + 水晶玻璃正序/选季）
            item(key = "series_episodes_section", contentType = "episodes_section") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "剧集",
                                style = LgTheme.type.title3.copy(fontWeight = FontWeight.Bold),
                                color = colors.label,
                            )
                            if (episodes.isNotEmpty()) {
                                Text(
                                    text = "${episodes.size} 集",
                                    style = LgTheme.type.footnote.tabularNums(),
                                    color = colors.label2,
                                )
                            }
                        }

                        // 透明水晶玻璃正序/倒序切换胶囊
                        if (episodes.size > 1) {
                            Row(
                                modifier = Modifier
                                    .lgLiquidGlassButton(
                                        onClick = onToggleEpisodeOrder,
                                        shape = CircleShape,
                                        fillColor = Color.White.copy(alpha = 0.07f),
                                        backdrop = backdrop,
                                    )
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = if (episodeAscending) "↑ 正序" else "↓ 倒序",
                                    style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
                                    color = colors.label,
                                )
                            }
                        }
                    }

                    // 多季水晶玻璃切换胶囊
                    if (seasons.size > 1) {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(seasons, key = { "season_${it.first}" }) { (num, label) ->
                                val active = num == selectedSeason
                                Box(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .lgLiquidGlassButton(
                                            onClick = { onSelectSeason(num) },
                                            shape = CircleShape,
                                            fillColor = Color.White.copy(alpha = if (active) 0.16f else 0.06f),
                                            rimIntensity = if (active) 1.2f else 0.8f,
                                            backdrop = backdrop,
                                        )
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = LgTheme.type.footnote.copy(
                                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        ),
                                        color = if (active) Color.White else colors.label2,
                                    )
                                }
                            }
                        }
                    }

                    if (episodes.isEmpty()) {
                        LgEmptyState(
                            title = "暂无可播放的分集",
                            description = "",
                        )
                    } else {
                        // 0.4.3 切换正序/倒序或切换季时自动滚回列表最左端（倒序即直接定位最后一集）
                        val episodeRowState = rememberLazyListState()
                        LaunchedEffect(episodeAscending, selectedSeason) {
                            episodeRowState.scrollToItem(0)
                        }
                        LazyRow(
                            state = episodeRowState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(episodes, key = { "ep_${it.id}" }, contentType = { "episode_card" }) { cell ->
                                Column(
                                    modifier = Modifier
                                        .width(240.dp)
                                        .combinedClickable(
                                            onClick = { onClickEpisode(cell) },
                                            onLongClick = { onLongPressEpisode(cell) },
                                        ),
                                    verticalArrangement = Arrangement.spacedBy(7.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 9f)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(Color(0xFF1A1C23))
                                            .then(
                                                if (cell.isCurrent) {
                                                    Modifier.border(
                                                        1.5.dp,
                                                        Color.White.copy(alpha = 0.72f),
                                                        RoundedCornerShape(14.dp),
                                                    )
                                                } else {
                                                    Modifier.border(
                                                        1.dp,
                                                        Color.White.copy(alpha = 0.10f),
                                                        RoundedCornerShape(14.dp),
                                                    )
                                                },
                                            ),
                                    ) {
                                        if (!cell.thumbUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = cell.thumbUrl,
                                                contentDescription = cell.episodeTitle,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                        // 底部柔和暗梯度，确保「第 N 集」与时长清晰可读
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .background(
                                                    Brush.verticalGradient(
                                                        0f to Color.Transparent,
                                                        1f to Color.Black.copy(alpha = 0.78f),
                                                    ),
                                                ),
                                        )
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .fillMaxWidth()
                                                .padding(horizontal = 10.dp, vertical = 7.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "第 ${cell.numberText} 集",
                                                style = LgTheme.type.caption1.tabularNums().copy(fontWeight = FontWeight.SemiBold),
                                                color = Color.White,
                                            )
                                            val rightMeta = when {
                                                cell.isWatched -> "✓ 已看"
                                                cell.durationText.isNotBlank() -> cell.durationText
                                                else -> ""
                                            }
                                            if (rightMeta.isNotBlank()) {
                                                Text(
                                                    text = rightMeta,
                                                    style = LgTheme.type.caption2.tabularNums(),
                                                    color = Color.White.copy(alpha = 0.78f),
                                                )
                                            }
                                        }
                                        if (cell.progressFraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomStart)
                                                    .fillMaxWidth()
                                                    .height(3.dp)
                                                    .background(Color.White.copy(alpha = 0.20f)),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(cell.progressFraction.coerceIn(0f, 1f))
                                                        .fillMaxHeight()
                                                        .background(colors.progressBlue),
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = cell.episodeTitle.ifBlank { "第 ${cell.numberText} 集" },
                                        style = LgTheme.type.body.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (cell.isWatched && !cell.isCurrent) colors.label.copy(alpha = 0.65f) else colors.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (cell.episodeOverview.isNotBlank()) {
                                        Text(
                                            text = cell.episodeOverview,
                                            style = LgTheme.type.caption1,
                                            color = colors.label2,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. 演职人员（与电影详情页一致的 78dp 圆角方形卡片）
            if (cast.isNotEmpty()) {
                item(key = "series_cast", contentType = "cast") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "演职人员",
                            style = LgTheme.type.title3.copy(fontWeight = FontWeight.Bold),
                            color = colors.label,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(cast, key = { "cast_${it.id}_${it.name}" }) { person ->
                                Column(
                                    modifier = Modifier
                                        .width(78.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onClickCast(person) },
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(78.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(person.placeholderColor),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (!person.avatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = person.avatarUrl,
                                                contentDescription = person.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        } else {
                                            Text(
                                                text = person.name.firstOrNull()?.toString() ?: "?",
                                                style = LgTheme.type.title3,
                                                color = Color.White.copy(alpha = 0.8f),
                                            )
                                        }
                                    }
                                    Text(
                                        text = person.name,
                                        style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
                                        color = colors.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (person.role.isNotBlank()) {
                                        Text(
                                            text = person.role,
                                            style = LgTheme.type.caption2,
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

            // 6. 艺术图（剧照大图横向滚动，与电影详情页一致）
            if (stills.isNotEmpty()) {
                item(key = "series_stills", contentType = "stills") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "艺术图",
                            style = LgTheme.type.title3.copy(fontWeight = FontWeight.Bold),
                            color = colors.label,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(stills, key = { idx, url -> "still_${idx}_$url" }) { idx, url ->
                                Box(
                                    modifier = Modifier
                                        .width(248.dp)
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0xFF1A1C23))
                                        .clickable { onClickStill(idx) },
                                ) {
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

            // 7. 类似作品（横向竖版海报，点击进入对应详情）
            if (similarItems.isNotEmpty()) {
                item(key = "series_similar", contentType = "similar") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "类似作品",
                            style = LgTheme.type.title3.copy(fontWeight = FontWeight.Bold),
                            color = colors.label,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(similarItems, key = { "sim_${it.id}" }) { sim ->
                                Column(
                                    modifier = Modifier
                                        .width(114.dp)
                                        .clickable { onClickSimilar(sim) },
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(0.68f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(sim.placeholderColor),
                                    ) {
                                        if (!sim.imageUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = sim.imageUrl,
                                                contentDescription = sim.title,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    Text(
                                        text = sim.title,
                                        style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
                                        color = colors.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (sim.year.isNotBlank()) {
                                        Text(
                                            text = sim.year,
                                            style = LgTheme.type.caption2.tabularNums(),
                                            color = colors.label2,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 8. 影片信息（两列紧凑无毛玻璃哑光表，与电影详情页一致）
            if (infoPairs.isNotEmpty()) {
                item(key = "series_info", contentType = "info") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "影片信息",
                            style = LgTheme.type.title3.copy(fontWeight = FontWeight.Bold),
                            color = colors.label,
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White.copy(alpha = 0.04f))
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            infoPairs.chunked(2).forEach { rowPairs ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowPairs.forEach { (label, value) ->
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                text = label,
                                                style = LgTheme.type.caption2,
                                                color = colors.label3,
                                            )
                                            Text(
                                                text = value,
                                                style = LgTheme.type.footnote.tabularNums(),
                                                color = colors.label,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    if (rowPairs.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 左上浮动真透明玻璃返回圆钮（与电影详情页 1:1 一致）
        LgGlassCircleButton(
            iconRes = R.drawable.ic_lg_back,
            contentDescription = "返回",
            onClick = onBack,
            size = 36.dp,
            iconSize = 20.dp,
            darkScrim = true,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 16.dp, top = 8.dp),
        )
    }
}
