package com.liuguang.player.ui.detail

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.liuguang.player.R
import com.liuguang.player.data.CardImageResult
import com.liuguang.player.data.CardLayoutPolicy
import com.liuguang.player.data.DetailMemoryCache
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.EpisodeNavigation
import com.liuguang.player.data.FavoriteTogglePolicy
import com.liuguang.player.data.GalleryFeatureGate
import com.liuguang.player.data.QualityLimitOption
import com.liuguang.player.data.ItemPreviewCache
import com.liuguang.player.data.SeriesEpisodesMemoryCache
import com.liuguang.player.data.SessionStore
import com.liuguang.player.data.TimeTicks
import com.liuguang.player.player.DecodeMode
import com.liuguang.player.player.PlaybackPrewarmer
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.NetworkErrorView
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgBannerTone
import com.liuguang.player.ui.components.lg.LgBluRayCase
import com.liuguang.player.ui.components.lg.LgBottomSheet
import com.liuguang.player.ui.components.lg.LgGlassApi31SheetBackdrop
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LgGlassFallbackCardFill
import com.liuguang.player.ui.components.lg.LgGroupedRow
import com.liuguang.player.ui.components.lg.LgGroupedSection
import com.liuguang.player.ui.components.lg.LgRowTrailing
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.LocalLgBannerState
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.components.lg.lgLiquidPressScale
import com.liuguang.player.ui.components.lg.lgPrimaryGlassSurface
import com.liuguang.player.ui.components.lg.lgPressScale
import com.liuguang.player.ui.theme.LgColors
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.tabularNums
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Pure helper for unit testing whether DetailScreen should show a full-screen spinner
 * vs. rendering immediately from detail cache or list preview cache.
 */
object DetailInitialDisplayPolicy {
    fun resolveInitialItem(
        detailCached: EmbyItem?,
        previewCached: EmbyItem?,
    ): EmbyItem? = detailCached ?: previewCached

    fun shouldShowFullPageSpinner(
        detailCached: EmbyItem?,
        previewCached: EmbyItem?,
    ): Boolean = resolveInitialItem(detailCached, previewCached) == null

    fun canPlayImmediately(item: EmbyItem): Boolean {
        if (item.isPlayableMedia) return true
        if (item.isFolder) return false
        val t = item.type.trim().lowercase()
        return t == "movie" || t == "episode" || t == "video" || t.isEmpty()
    }
}

@Composable
fun DetailScreen(
    itemId: String,
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    playbackPrewarmer: PlaybackPrewarmer,
    detailMemoryCache: DetailMemoryCache,
    itemPreviewCache: ItemPreviewCache,
    seriesEpisodesMemoryCache: SeriesEpisodesMemoryCache,
    onBack: () -> Unit,
    onPlay: (itemId: String, title: String, resumePositionTicks: Long, tapElapsedMs: Long) -> Unit,
    onWatchTogether: (itemId: String, title: String, resumePositionTicks: Long, tapElapsedMs: Long) -> Unit,
    onOpenNextEpisode: (EmbyItem) -> Unit,
    onOpenPerson: (personId: String, personName: String, imageTag: String?) -> Unit = { _, _, _ -> },
    onOpenSimilarItem: (EmbyItem) -> Unit = {},
    onOpenGenre: (genreName: String) -> Unit = {},
    onOpenStudio: (studioName: String) -> Unit = {},
    onOpenDirector: (personId: String, directorName: String) -> Unit = { _, _ -> },
) {
    val activeServer = sessionStore.getActiveServer()
    val serverId = activeServer?.id ?: "gallery"
    val showWatchTogether = GalleryFeatureGate.enableWatchParty(activeServer)
    val allowPrefetch = GalleryFeatureGate.enableDetailPlaybackPrefetch(activeServer)

    val cachedDetail = remember(serverId, itemId) { detailMemoryCache.get(itemId, serverId) }
    val cachedPreview = remember(serverId, itemId) { itemPreviewCache.get(itemId, serverId) }
    val initialItem = remember(serverId, itemId) {
        DetailInitialDisplayPolicy.resolveInitialItem(cachedDetail, cachedPreview)
    }

    var item by remember(serverId, itemId) { mutableStateOf(initialItem) }
    var isFullDetailLoaded by remember(serverId, itemId) { mutableStateOf(cachedDetail != null) }
    var nextEpisode by remember(serverId, itemId) { mutableStateOf<EmbyItem?>(null) }
    var loading by remember(serverId, itemId) {
        mutableStateOf(DetailInitialDisplayPolicy.shouldShowFullPageSpinner(cachedDetail, cachedPreview))
    }
    var errorMsg by remember(serverId, itemId) { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var launchedPlayer by remember(itemId) { mutableStateOf(false) }
    var lastResumeAtMs by remember(itemId) { mutableStateOf(0L) }

    LaunchedEffect(itemId, isFullDetailLoaded, item?.type, item?.isPlayableMedia) {
        val currentDetail = item ?: return@LaunchedEffect
        val isPlayableType = currentDetail.isPlayableMedia ||
            currentDetail.type.equals("Movie", ignoreCase = true) ||
            currentDetail.type.equals("Episode", ignoreCase = true) ||
            currentDetail.type.equals("Video", ignoreCase = true)
        if (!isPlayableType && !DetailInitialDisplayPolicy.canPlayImmediately(currentDetail)) return@LaunchedEffect
        val session = sessionStore.getSession() ?: return@LaunchedEffect
        val mode = DecodeMode.fromId(sessionStore.getDecodeModeId())
        playbackPrewarmer.warmUpController(itemId, mode)
        if (allowPrefetch && isPlayableType && sessionStore.getQualityLimit() == QualityLimitOption.ORIGINAL) {
            playbackPrewarmer.prefetchForDetail(
                userId = session.userId,
                itemId = itemId,
                token = session.accessToken,
                resumePositionTicks = currentDetail.userData?.playbackPositionTicks ?: 0L,
                localProxyEnabled = sessionStore.isLocalProxyEnabled(),
            )
        }
    }

    DisposableEffect(itemId) {
        onDispose {
            if (!launchedPlayer) {
                playbackPrewarmer.releaseUnusedWarmController(itemId)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var startedOnce = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (startedOnce) {
                    lastResumeAtMs = SystemClock.elapsedRealtime()
                    Log.i("LgNav", "detail_resume item=$itemId hasCached=${item != null}")
                    reloadKey++
                }
                startedOnce = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(itemId, reloadKey) {
        val session = sessionStore.getSession() ?: return@LaunchedEffect
        if (item == null) loading = true
        errorMsg = null
        try {
            val fetched = apiClient.getItemDetail(session.userId, itemId)
            item = fetched
            isFullDetailLoaded = true
            detailMemoryCache.put(fetched, serverId)
            if (lastResumeAtMs > 0L) {
                val elapsed = SystemClock.elapsedRealtime() - lastResumeAtMs
                Log.i("LgNav", "detail_refreshed item=$itemId refreshMs=$elapsed")
                lastResumeAtMs = 0L
            }
            if (fetched.type.equals("Episode", ignoreCase = true) && !fetched.seriesId.isNullOrBlank()) {
                val cachedEps = seriesEpisodesMemoryCache.get(fetched.seriesId, serverId)
                if (cachedEps != null) {
                    nextEpisode = EpisodeNavigation.findNextEpisode(cachedEps, fetched.id)
                } else {
                    try {
                        val eps = EpisodeNavigation.sortEpisodes(apiClient.getSeriesEpisodes(session.userId, fetched.seriesId))
                        seriesEpisodesMemoryCache.put(fetched.seriesId, eps, serverId)
                        nextEpisode = EpisodeNavigation.findNextEpisode(eps, fetched.id)
                    } catch (_: Exception) {
                        nextEpisode = null
                    }
                }
            } else {
                nextEpisode = null
            }
        } catch (_: Exception) {
            if (item == null) {
                errorMsg = "网络异常，点击重试"
            }
        } finally {
            loading = false
        }
    }

    val scope = rememberCoroutineScope()
    val bannerState = LocalLgBannerState.current
    val clipboardManager = LocalClipboardManager.current
    var overviewExpanded by remember(itemId) { mutableStateOf(false) }
    var localPlayedOverride by remember(itemId) { mutableStateOf<Boolean?>(null) }
    var localFavoriteOverride by remember(itemId) { mutableStateOf<Boolean?>(null) }
    var similarItems by remember(itemId) { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var similarRequested by remember(itemId) { mutableStateOf(false) }
    var viewerInitialIndex by remember(itemId) { mutableStateOf<Int?>(null) }
    var showMoreSheet by remember(itemId) { mutableStateOf(false) }

    val detail = item

    // 0.4.3 详情加载后主动拉取类似作品（含第三方 Emby 服同类型兜底），不再只等滚动触发
    LaunchedEffect(detail?.id, detail?.genres, serverId) {
        val cur = detail ?: return@LaunchedEffect
        val session = sessionStore.getSession() ?: return@LaunchedEffect
        similarRequested = true
        val fallbackTypes = if (cur.type.equals("Series", ignoreCase = true)) "Series" else "Movie"
        runCatching {
            apiClient.getSimilarItems(
                userId = session.userId,
                itemId = cur.id,
                limit = 12,
                fallbackGenres = cur.genres,
                fallbackItemTypes = fallbackTypes,
            )
        }.onSuccess { loaded ->
            if (loaded.isNotEmpty() || similarItems.isEmpty()) {
                similarItems = loaded
            }
        }
    }
    // 0.4.14 详情页背景照片直接使用外层展示封面，分辨率上限提至 1440px（2K 屏高清锐利）
    val heroPosterUrl = remember(detail?.id, detail?.imageTags, detail?.backdropImageTags, serverId) {
        detail?.let {
            val primaryTag = it.imageTags.entries.firstOrNull { e -> e.key.equals("Primary", ignoreCase = true) }?.value
            when {
                !primaryTag.isNullOrBlank() -> apiClient.primaryImageUrl(it, maxWidth = 1440, quality = 92)
                else -> (apiClient.resolveCardImage(it, maxWidth = 1440, quality = 92) as? CardImageResult.Url)?.url
                    ?: apiClient.thumbImageUrl(it, maxWidth = 1440, quality = 90)
                    ?: apiClient.backdropImageUrl(it, maxWidth = 1440, quality = 90)
            }
        }
    }
    val logoUrl = remember(detail?.id, detail?.imageTags, serverId) {
        detail?.let { apiClient.logoImageUrl(it, maxWidth = 640, quality = 90) }
    }
    // 0.2.2：整页氛围底图从 Primary 48px 小图取色延展
    val ambientUrl = remember(detail?.id, detail?.imageTags, serverId) {
        detail?.let {
            if (!it.imageTags["Primary"].isNullOrBlank()) {
                apiClient.primaryImageUrl(it, maxWidth = 48, quality = 65)
            } else {
                apiClient.thumbImageUrl(it, maxWidth = 48, quality = 65)
                    ?: apiClient.backdropImageUrl(it, maxWidth = 48, quality = 65)
            }
        }
    }

    val stillsUi = remember(detail?.id, detail?.backdropImageTags, serverId) {
        val rawEntries = detail?.let { DetailStillsPolicy.extractStillEntries(it.backdropImageTags) }.orEmpty()
        // 0.4.3 兼容第三方 Emby 服（大量影片仅 1 张 Backdrop）：若只有 1 张背景图则保留 index=0 展示在艺术图区
        val entries = if (rawEntries.isNotEmpty()) {
            rawEntries
        } else {
            val firstTag = detail?.backdropImageTags?.firstOrNull()?.trim().orEmpty()
            if (firstTag.isNotEmpty()) listOf(StillImageEntry(index = 0, tag = firstTag)) else emptyList()
        }
        val palette = LgColors.placeholderTones
        entries.mapIndexed { idx, entry ->
            DetailStillUi(
                index = entry.index,
                thumbUrl = apiClient.backdropImageUrlAt(detail!!.id, entry.index, entry.tag, maxWidth = 640, quality = 82),
                fullUrl = apiClient.backdropImageUrlAt(detail.id, entry.index, entry.tag, maxWidth = 1920, quality = 90),
                placeholderColor = palette[idx % palette.size],
            )
        }
    }

    var detailScrollFraction by remember(itemId) { mutableStateOf(0f) }
    val detailAmbientBackdrop = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        rememberLayerBackdrop()
    } else null

    Box(modifier = Modifier.fillMaxSize().background(LgTheme.colors.detailDarkMatteBg)) {
        // 0.4.4 不再将隐藏在 detailDarkMatteBg 后方的取色层传入 LocalLgBackdrop，避免播放胶囊穿透采样出褐红杂色
        androidx.compose.runtime.CompositionLocalProvider(LocalLgBackdrop provides null) {
        when {
            loading && detail == null -> LoadingView()
            errorMsg != null && detail == null -> NetworkErrorView(
                message = errorMsg!!,
                onRetry = { reloadKey++ },
            )
            detail != null -> {
                val resumeTicks = detail.userData?.playbackPositionTicks ?: 0L
                val totalTicks = detail.runTimeTicks ?: 0L
                val hasProgress = resumeTicks >= TimeTicks.TICKS_PER_SECOND
                val remainingMin = if (totalTicks > resumeTicks && hasProgress) {
                    (((totalTicks - resumeTicks) / 10_000_000L) / 60L).coerceAtLeast(1L)
                } else 0L
                val progressFrac = if (totalTicks > 0L && hasProgress) {
                    (resumeTicks.toFloat() / totalTicks.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val playLabel = when {
                    hasProgress -> {
                        val totalSec = (resumeTicks / 10_000_000L).coerceAtLeast(0L)
                        val h = totalSec / 3600L
                        val m = (totalSec % 3600L) / 60L
                        val s = totalSec % 60L
                        String.format(Locale.US, "播放  %02d:%02d:%02d", h, m, s)
                    }
                    else -> "播放"
                }
                val canPlay = DetailInitialDisplayPolicy.canPlayImmediately(detail)
                val isPlayed = localPlayedOverride ?: (detail.userData?.played == true)
                val isFavorite = localFavoriteOverride ?: (detail.userData?.isFavorite == true)

                val codeText = remember(detail.id, detail.name, detail.providerIds) {
                    DetailCodeExtractor.extract(detail)
                }
                val displayTitle = detail.name.trim().ifEmpty {
                    DetailCodeStripper.stripLeadingCode(detail.name, code = codeText, keepOriginalIfBlank = true)
                }
                val datePart = detail.premiereDate?.take(10)?.takeIf { it.length == 10 }
                    ?: detail.productionYear?.toString()
                val dateZhPart = remember(detail.premiereDate, detail.productionYear) {
                    formatChineseDate(detail.premiereDate, detail.productionYear)
                }
                val durationPart = totalTicks.takeIf { it > 0L }?.let { ticks ->
                    val mins = (ticks / 10_000_000L) / 60L
                    val h = mins / 60
                    val m = mins % 60
                    if (h > 0) "${h}小时 ${m}分钟" else "${m}分钟"
                }
                val ratingScore = detail.communityRating?.takeIf { it > 0.0 }
                val ratingFormatted = ratingScore?.let { String.format(Locale.US, "%.1f", it) }
                val criticRatingScore = detail.criticRating?.takeIf { it > 0.0 }
                val officialRatingText = detail.officialRating?.trim()?.takeIf { it.isNotEmpty() }

                val primarySource = detail.mediaSources.firstOrNull()
                val streams = primarySource?.mediaStreams?.ifEmpty { detail.mediaStreams } ?: detail.mediaStreams
                val videoStream = streams.firstOrNull { it.type.equals("Video", ignoreCase = true) }
                val audioStream = streams.firstOrNull { it.type.equals("Audio", ignoreCase = true) }
                val subStreams = streams.filter { it.type.equals("Subtitle", ignoreCase = true) }

                val genreTags = remember(detail.id, detail.genres) {
                    detail.genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                }
                val studios = remember(detail.id, detail.studios) {
                    detail.studios.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct()
                }
                val directors = remember(detail.id, detail.people) {
                    detail.people
                        .filter { it.type.equals("Director", ignoreCase = true) && it.name.isNotBlank() }
                        .distinctBy { it.id.ifBlank { it.name.trim() } }
                        .map { DetailPersonLinkUi(id = it.id.trim(), name = it.name.trim()) }
                }

                // 0.2.2：演职人员导演排第一，随后演员
                val castUi = remember(detail.id, detail.people, serverId) {
                    val palette = LgColors.placeholderTones
                    DetailCastPolicy.buildOrderedCast(detail.people, maxCount = 18)
                        .mapIndexed { idx, p ->
                            val avatarUrl = if (p.id.isNotBlank() && !p.imageTag.isNullOrBlank()) {
                                apiClient.imageUrl(p.id, maxWidth = 180, quality = 80, imageType = "Primary", tag = p.imageTag)
                            } else null
                            DetailCastUi(
                                id = p.id,
                                name = p.name,
                                role = p.roleLabel,
                                isDirector = p.isDirector,
                                avatarUrl = avatarUrl,
                                imageTag = p.imageTag,
                                placeholderColor = palette[idx % palette.size],
                            )
                        }
                }

                val resolution = DetailInfoTablePolicy.extractResolution(videoStream?.displayTitle, detail.name)
                    ?: formatResolutionFromDims(videoStream?.width, videoStream?.height)
                val videoRangeText = videoStream?.videoRangeType?.trim()?.takeIf { it.isNotEmpty() }
                    ?: videoStream?.videoRange?.trim()?.takeIf { it.isNotEmpty() }
                val frameRateText = (videoStream?.averageFrameRate ?: videoStream?.realFrameRate)
                    ?.takeIf { it > 0.0 }
                    ?.let { "${it.toInt()}FPS" }
                val fileSizeText = primarySource?.size?.takeIf { it > 0L }?.let(::formatCompactFileSize)
                val codec = videoStream?.codec?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
                val audioText = audioStream?.displayTitle?.trim()?.takeIf { it.isNotEmpty() }
                    ?: audioStream?.codec?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
                val subText = if (subStreams.isNotEmpty()) {
                    subStreams.take(3).mapNotNull { it.displayTitle?.takeIf(String::isNotBlank) ?: it.language?.takeIf(String::isNotBlank) }
                        .distinct()
                        .joinToString(" · ")
                        .takeIf { it.isNotEmpty() }
                } else null
                val containerText = primarySource?.container?.trim()?.takeIf { it.isNotEmpty() }?.uppercase()
                val bitrateText = primarySource?.bitrate?.takeIf { it > 0L }?.let { bps ->
                    String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
                }

                val infoTable = remember(
                    detail.id, datePart, durationPart, codeText, ratingFormatted,
                    resolution, codec, audioText, subText, containerText, bitrateText,
                    genreTags, studios, directors, detail.originalTitle, displayTitle,
                ) {
                    DetailInfoTablePolicy.build(
                        releaseDate = datePart,
                        duration = durationPart,
                        code = codeText,
                        rating = ratingFormatted,
                        resolution = resolution,
                        codec = codec,
                        audio = audioText,
                        subtitle = subText,
                        container = containerText,
                        bitrate = bitrateText,
                        genres = genreTags,
                        studios = studios,
                        directors = directors,
                        originalTitle = detail.originalTitle,
                        displayTitle = displayTitle,
                        rawTitle = detail.name,
                    )
                }

                val similarUi = remember(similarItems, serverId) {
                    similarItems.map { sim ->
                        val url = (apiClient.resolveCardImage(sim, maxWidth = 320) as? CardImageResult.Url)?.url
                        DetailSimilarUi(
                            id = sim.id,
                            title = sim.name,
                            year = sim.productionYear?.toString(),
                            rating = sim.communityRating?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) },
                            imageUrl = url,
                            isLandscape = (sim.primaryImageAspectRatio ?: 0.0) >= CardLayoutPolicy.LANDSCAPE_ASPECT_THRESHOLD,
                            rawItem = sim,
                        )
                    }
                }

                val rawOverview = remember(detail.id, detail.overview) {
                    detail.overview?.trim().orEmpty()
                }

                DetailScreenContent(
                    title = displayTitle,
                    logoUrl = logoUrl,
                    heroPosterUrl = heroPosterUrl,
                    posterAspectRatio = detail.primaryImageAspectRatio,
                    code = codeText,
                    date = dateZhPart ?: datePart,
                    genres = genreTags,
                    duration = durationPart,
                    communityRating = ratingScore,
                    criticRating = criticRatingScore,
                    officialRating = officialRatingText,
                    videoRange = videoRangeText,
                    frameRate = frameRateText,
                    fileSize = fileSizeText,
                    playButtonText = playLabel,
                    progressFraction = progressFrac,
                    canPlay = canPlay,
                    showWatchTogether = showWatchTogether,
                    isPlayed = isPlayed,
                    isFavorite = isFavorite,
                    overview = rawOverview,
                    overviewExpanded = overviewExpanded,
                    isFullDetailLoaded = isFullDetailLoaded,
                    stills = stillsUi,
                    cast = castUi,
                    infoTable = infoTable,
                    similarItems = similarUi,
                    nextEpisodeLabel = nextEpisode?.let { ep ->
                        val epPrefix = ep.indexNumber?.let { "第 ${it} 集 · " }.orEmpty()
                        "下一集：$epPrefix${ep.name}"
                    },
                    onBack = onBack,
                    onOpenMore = { showMoreSheet = true },
                    onCopyCode = { copied ->
                        clipboardManager.setText(AnnotatedString(copied))
                        bannerState?.show("已复制番号 $copied", LgBannerTone.Success)
                    },
                    onToggleFavorite = {
                        val session = sessionStore.getSession() ?: return@DetailScreenContent
                        scope.launch {
                            FavoriteTogglePolicy.toggleOptimistically(
                                currentFavorite = isFavorite,
                                applyLocal = { localFavoriteOverride = it },
                                remoteCall = { target -> apiClient.setFavorite(session.userId, detail.id, target) },
                                onError = { bannerState?.show("收藏操作失败，请重试", LgBannerTone.Danger) },
                            )
                        }
                    },
                    onPlay = {
                        launchedPlayer = true
                        onPlay(detail.id, detail.name, resumeTicks, SystemClock.elapsedRealtime())
                    },
                    onWatchTogether = {
                        launchedPlayer = true
                        onWatchTogether(detail.id, detail.name, resumeTicks, SystemClock.elapsedRealtime())
                    },
                    onTogglePlayed = { localPlayedOverride = !isPlayed },
                    onPlayFromStart = {
                        launchedPlayer = true
                        onPlay(detail.id, detail.name, 0L, SystemClock.elapsedRealtime())
                    },
                    onToggleOverview = { overviewExpanded = !overviewExpanded },
                    onOpenNextEpisode = { nextEpisode?.let(onOpenNextEpisode) },
                    onClickGenre = onOpenGenre,
                    onClickStudio = onOpenStudio,
                    onClickDirector = { dir ->
                        if (dir.id.isNotBlank()) onOpenDirector(dir.id, dir.name)
                    },
                    onClickCast = { person ->
                        if (person.id.isNotBlank()) {
                            if (person.isDirector) {
                                onOpenDirector(person.id, person.name)
                            } else {
                                onOpenPerson(person.id, person.name, person.imageTag)
                            }
                        }
                    },
                    onClickStill = { index -> viewerInitialIndex = index },
                    onClickSimilar = { sim -> sim.rawItem?.let(onOpenSimilarItem) },
                    onScrollFractionChanged = { detailScrollFraction = it },
                    onSimilarSectionVisible = {
                        if (!similarRequested && similarItems.isEmpty()) {
                            similarRequested = true
                            val session = sessionStore.getSession()
                            if (session != null) {
                                val fallbackTypes = if (detail.type.equals("Series", ignoreCase = true)) "Series" else "Movie"
                                scope.launch {
                                    runCatching {
                                        apiClient.getSimilarItems(
                                            userId = session.userId,
                                            itemId = detail.id,
                                            limit = 12,
                                            fallbackGenres = detail.genres,
                                            fallbackItemTypes = fallbackTypes,
                                        )
                                    }.onSuccess { similarItems = it }
                                }
                            }
                        }
                    },
                )

                val activeViewerIndex = viewerInitialIndex
                if (activeViewerIndex != null && stillsUi.isNotEmpty()) {
                    DetailPhotoViewerDialog(
                        stills = stillsUi,
                        initialIndex = activeViewerIndex,
                        onDismiss = { viewerInitialIndex = null },
                    )
                }

                // 右上「⋯」更多操作底部玻璃弹层
                LgBottomSheet(
                    visible = showMoreSheet,
                    onDismiss = { showMoreSheet = false },
                    title = "更多操作",
                    allowFullExpand = false,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LgGroupedSection(cornerRadius = 18.dp) {
                            val hasCode = !codeText.isNullOrBlank()
                            val firstActor = castUi.firstOrNull { !it.isDirector && it.id.isNotBlank() }
                            val firstStudio = studios.firstOrNull()
                            val firstGenre = genreTags.firstOrNull()

                            if (hasCode) {
                                LgGroupedRow(
                                    title = "复制番号",
                                    subtitle = codeText,
                                    trailing = LgRowTrailing.Chevron(),
                                    showDivider = firstActor != null || firstStudio != null || firstGenre != null,
                                    onClick = {
                                        showMoreSheet = false
                                        clipboardManager.setText(AnnotatedString(codeText!!))
                                        bannerState?.show("已复制番号 $codeText", LgBannerTone.Success)
                                    },
                                )
                            }
                            if (firstActor != null) {
                                LgGroupedRow(
                                    title = "打开女优 / 演员页",
                                    subtitle = firstActor.name,
                                    trailing = LgRowTrailing.Chevron(),
                                    showDivider = firstStudio != null || firstGenre != null,
                                    onClick = {
                                        showMoreSheet = false
                                        onOpenPerson(firstActor.id, firstActor.name, firstActor.imageTag)
                                    },
                                )
                            }
                            if (firstStudio != null) {
                                LgGroupedRow(
                                    title = "打开所在片商",
                                    subtitle = firstStudio,
                                    trailing = LgRowTrailing.Chevron(),
                                    showDivider = firstGenre != null,
                                    onClick = {
                                        showMoreSheet = false
                                        onOpenStudio(firstStudio)
                                    },
                                )
                            }
                            if (firstGenre != null) {
                                LgGroupedRow(
                                    title = "打开所属类型合集",
                                    subtitle = firstGenre,
                                    trailing = LgRowTrailing.Chevron(),
                                    showDivider = false,
                                    onClick = {
                                        showMoreSheet = false
                                        onOpenGenre(firstGenre)
                                    },
                                )
                            }
                            if (!hasCode && firstActor == null && firstStudio == null && firstGenre == null) {
                                LgGroupedRow(
                                    title = "复制片名",
                                    subtitle = displayTitle,
                                    trailing = LgRowTrailing.Chevron(),
                                    showDivider = false,
                                    onClick = {
                                        showMoreSheet = false
                                        clipboardManager.setText(AnnotatedString(displayTitle))
                                        bannerState?.show("已复制片名", LgBannerTone.Success)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

/**
 * 0.2.1.2 严格番号提取：只匹配 ^[A-Z0-9]{2,8}-\d{2,6}[A-Z]?$，任何 http 开头或含 / 的 URL 一律忽略。
 */
object DetailCodeExtractor {
    private val STRICT_CODE_REGEX = Regex("^[A-Z0-9]{2,8}-\\d{2,6}[A-Z]?$")
    private val TOKEN_SPLIT_REGEX = Regex("[\\s\\[\\]()（）【】/_,]+")

    fun extract(item: EmbyItem): String? = extractFrom(item.name, item.providerIds)

    fun extractFrom(title: String, providerIds: Map<String, String>): String? {
        providerIds.values.forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("http", ignoreCase = true) || trimmed.contains("/")) {
                return@forEach
            }
            val upper = trimmed.uppercase()
            if (STRICT_CODE_REGEX.matches(upper)) {
                return upper
            }
        }
        title.split(TOKEN_SPLIT_REGEX).forEach { token ->
            val trimmed = token.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("http", ignoreCase = true) || trimmed.contains("/")) {
                return@forEach
            }
            val upper = trimmed.uppercase()
            if (STRICT_CODE_REGEX.matches(upper)) {
                return upper
            }
        }
        return null
    }
}

data class DetailMediaRowUi(val key: String, val value: String)
data class DetailPersonLinkUi(val id: String, val name: String)
data class DetailCastUi(
    val name: String,
    val placeholderColor: Color,
    val role: String = "演员",
    val isDirector: Boolean = false,
    val id: String = "",
    val avatarUrl: String? = null,
    val imageTag: String? = null,
)
data class DetailSimilarUi(
    val id: String,
    val title: String,
    val year: String? = null,
    val rating: String? = null,
    val imageUrl: String? = null,
    val isLandscape: Boolean = false,
    val placeholderColor: Color = LgColors.defaultCardPlaceholder,
    val rawItem: EmbyItem? = null,
)

/**
 * 0.2.2 影片详情页主视觉内容（对照 ref-detail/01_hero, 02_sections, 03_info_similar 1:1 重排）：
 * 1) 首屏：竖图 Primary 铺满约 62% 屏高（沉浸到状态栏）+ 底部 40% 渐隐融入海报取色氛围底；
 * 2) 居中片名（有 Logo 优先展示 Logo，否则 22sp 粗体带阴影）+ 独立番号胶囊（长按复制）+ 居中信息行 + 彩色评分徽章；
 * 3) 居中宽浅色实心主播放胶囊（白 90% + #111 字，高 56dp）+ 底部 4dp 进度条 + 无框竖线分隔操作行；
 * 4) 顶部左右悬浮玻璃圆钮（< 返回 / ⋯ 更多），滚过头图切换玻璃顶栏（居中 Logo 或单行片名）；
 * 5) 正文区块（32dp 间距、22sp/700 标题）：剧情 → 剧照（280x158 大图）→ 演职人员（88dp 圆头像，导演第一）→ 影片资料（两列玻璃表）→ 类似影片（120x180 竖海报）。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun DetailScreenContent(
    title: String,
    logoUrl: String? = null,
    logoFallbackPreview: (@Composable (compact: Boolean) -> Unit)? = null,
    heroPosterUrl: String? = null,
    posterAspectRatio: Double? = null,
    code: String? = null,
    date: String? = null,
    genres: List<String> = emptyList(),
    duration: String? = null,
    communityRating: Double? = null,
    criticRating: Double? = null,
    officialRating: String? = null,
    videoRange: String? = null,
    frameRate: String? = null,
    fileSize: String? = null,
    playButtonText: String,
    progressFraction: Float = 0f,
    canPlay: Boolean = true,
    showWatchTogether: Boolean = true,
    isPlayed: Boolean = false,
    isFavorite: Boolean = false,
    overview: String = "",
    overviewExpanded: Boolean = false,
    isFullDetailLoaded: Boolean = true,
    stills: List<DetailStillUi> = emptyList(),
    cast: List<DetailCastUi> = emptyList(),
    infoTable: DetailInfoTableModel = DetailInfoTableModel(),
    similarItems: List<DetailSimilarUi> = emptyList(),
    nextEpisodeLabel: String? = null,
    forceScrolledHeader: Boolean = false,
    initialFirstVisibleItemIndex: Int = 0,
    onBack: () -> Unit = {},
    onOpenMore: () -> Unit = {},
    onCopyCode: (String) -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onPlay: () -> Unit = {},
    onWatchTogether: () -> Unit = {},
    onTogglePlayed: () -> Unit = {},
    onPlayFromStart: () -> Unit = {},
    onToggleOverview: () -> Unit = {},
    onOpenNextEpisode: () -> Unit = {},
    onClickGenre: (String) -> Unit = {},
    onClickStudio: (String) -> Unit = {},
    onClickDirector: (DetailPersonLinkUi) -> Unit = {},
    onClickCast: (DetailCastUi) -> Unit = {},
    onClickStill: (Int) -> Unit = {},
    onClickSimilar: (DetailSimilarUi) -> Unit = {},
    onScrollFractionChanged: (Float) -> Unit = {},
    onSimilarSectionVisible: () -> Unit = {},
) {
    val colors = LgTheme.colors
    val inheritedBackdrop = LocalLgBackdrop.current
    val scrollBackdrop = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
        rememberLayerBackdrop()
    } else null
    val overlayBackdrop = scrollBackdrop ?: inheritedBackdrop
    val configuration = LocalConfiguration.current

    // 0.4.15 横版封面动态贴合实际宽高比高度，彻底消除横版封面与标题之间的空白断层
    val isLandscapeHero = (posterAspectRatio ?: 0.0) >= 1.15
    val heroHeightDp = remember(configuration.screenWidthDp, configuration.screenHeightDp, posterAspectRatio) {
        if (isLandscapeHero) {
            val ar = (posterAspectRatio ?: 1.5).coerceIn(1.25, 1.90)
            ((configuration.screenWidthDp / ar).toFloat() + 14f).coerceIn(210f, 300f).dp
        } else {
            (configuration.screenHeightDp * 0.44f).coerceIn(320f, 390f).dp
        }
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialFirstVisibleItemIndex)
    val scrollFraction by remember(listState) {
        derivedStateOf {
            ((listState.firstVisibleItemIndex * 240f + listState.firstVisibleItemScrollOffset) / 1400f).coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(scrollFraction) {
        onScrollFractionChanged(scrollFraction)
    }

    val ratingFormatted = remember(communityRating) {
        communityRating?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }
    }
    val criticRatingFormatted = remember(criticRating) {
        criticRating?.takeIf { it > 0.0 }?.let { "${kotlin.math.round(it).toInt()}%" }
    }
    val badgeText = remember(officialRating, code) {
        officialRating?.trim()?.takeIf { it.isNotEmpty() }
            ?: code?.trim()?.takeIf { it.isNotEmpty() }
    }
    val specLineText = remember(duration, date, infoTable, videoRange, frameRate, fileSize) {
        val cells = infoTable.gridRows.flatMap { listOfNotNull(it.first, it.second) }
        val res = cells.firstOrNull { it.label == "分辨率" }?.value?.uppercase(Locale.US)
        val fallbackCodec = cells.firstOrNull { it.label == "编码" }?.value?.uppercase(Locale.US)
        val fallbackBitrate = cells.firstOrNull { it.label == "码率" }?.value
        val hasReferenceSpecs = !videoRange.isNullOrBlank() || !frameRate.isNullOrBlank() || !fileSize.isNullOrBlank()
        listOfNotNull(
            duration?.takeIf { it.isNotBlank() },
            date?.takeIf { it.isNotBlank() },
            res,
            videoRange?.takeIf { it.isNotBlank() }?.uppercase(Locale.US),
            frameRate?.takeIf { it.isNotBlank() },
            fileSize?.takeIf { it.isNotBlank() },
            if (!hasReferenceSpecs) fallbackCodec else null,
            if (!hasReferenceSpecs) fallbackBitrate else null,
        ).joinToString("  ")
    }
    val actions = remember(showWatchTogether, nextEpisodeLabel) {
        DetailActionRowPolicy.resolveActions(
            showWatchTogether = showWatchTogether,
            hasNextEpisode = !nextEpisodeLabel.isNullOrBlank(),
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(LgTheme.colors.detailDarkMatteBg)) {
        // 0.4.12 整页封面动态取色氛围底（下半部自动随封面主色调柔和变换）
        com.liuguang.player.ui.components.lg.LgDetailDynamicAmbientBackground(
            posterUrl = heroPosterUrl,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (scrollBackdrop != null) {
                        Modifier.layerBackdrop(scrollBackdrop)
                    } else {
                        Modifier
                    },
                ),
        ) {
            // 0.4.12 单层完整满宽封面自然向下淡出融入封面动态取色底
            com.liuguang.player.ui.components.lg.LgDetailExtendedPosterBackdrop(
                posterUrl = heroPosterUrl,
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
                item(key = "hero") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroHeightDp),
                    ) {
                        // 居中粗体片名压在头图底部
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                        if (logoFallbackPreview != null) {
                            logoFallbackPreview(false)
                        } else {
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
            }

            // 2. 评分与分级框 + 技术参数单行 + 可点类型行 + 内置进度浅色播放胶囊 + 极简图标操作行
            item(key = "hero_meta_and_actions") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // 第 1 行：珊瑚红星评分 + 番茄影评率 + 细框分级标（对齐参考图：★ 8.9  🍅 89%  [JP-18+]）
                    if (!ratingFormatted.isNullOrBlank() || !criticRatingFormatted.isNullOrBlank() || !badgeText.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (!ratingFormatted.isNullOrBlank()) {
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
                                        text = ratingFormatted,
                                        style = LgTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                                        color = Color.White.copy(alpha = 0.92f),
                                    )
                                }
                            }
                            if (!criticRatingFormatted.isNullOrBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = "🍅",
                                        style = LgTheme.type.caption1,
                                    )
                                    Text(
                                        text = criticRatingFormatted,
                                        style = LgTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                                        color = Color.White.copy(alpha = 0.92f),
                                    )
                                }
                            }
                            if (!badgeText.isNullOrBlank()) {
                                val copyTarget = code?.takeIf { it.isNotBlank() } ?: badgeText
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .border(
                                            width = 0.8.dp,
                                            color = Color.White.copy(alpha = 0.45f),
                                            shape = RoundedCornerShape(4.dp),
                                        )
                                        .combinedClickable(
                                            onClick = { onCopyCode(copyTarget) },
                                            onLongClick = { onCopyCode(copyTarget) },
                                        )
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium).tabularNums(),
                                        color = Color.White.copy(alpha = 0.90f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }

                    // 第 2 行：时长 日期 分辨率 编码 码率
                    if (specLineText.isNotEmpty()) {
                        Text(
                            text = specLineText,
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

                    // 标志性播放胶囊：进度条直接内置在浅色胶囊内部
                    if (canPlay) {
                        Spacer(modifier = Modifier.height(14.dp))
                        DetailPrimaryPlayPill(
                            text = playButtonText,
                            progressFraction = progressFraction,
                            onClick = onPlay,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 36.dp),
                        )

                        // 0.4.13 方案 B：与播放按钮完全同宽左右对齐（padding horizontal = 36dp，等宽均分）
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 36.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            actions.forEach { actionId ->
                                when (actionId) {
                                    DetailActionId.FROM_START -> com.liuguang.player.ui.components.lg.LgDetailActionPill(
                                        iconRes = R.drawable.ic_lg_restart,
                                        label = "重播",
                                        onClick = onPlayFromStart,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DetailActionId.PLAYED -> com.liuguang.player.ui.components.lg.LgDetailActionPill(
                                        iconRes = R.drawable.ic_lg_check,
                                        label = "已看",
                                        active = isPlayed,
                                        activeAccent = colors.success,
                                        onClick = onTogglePlayed,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DetailActionId.FAVORITE -> com.liuguang.player.ui.components.lg.LgDetailActionPill(
                                        iconRes = if (isFavorite) R.drawable.ic_lg_heart_filled else R.drawable.ic_lg_heart_outline,
                                        label = if (isFavorite) "已收藏" else "收藏",
                                        active = isFavorite,
                                        activeAccent = colors.favoritePink,
                                        onClick = onToggleFavorite,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DetailActionId.WATCH_TOGETHER -> com.liuguang.player.ui.components.lg.LgDetailActionPill(
                                        iconRes = R.drawable.ic_lg_rooms_outline,
                                        label = "一起看",
                                        onClick = onWatchTogether,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DetailActionId.NEXT_EPISODE -> com.liuguang.player.ui.components.lg.LgDetailActionPill(
                                        iconRes = R.drawable.ic_lg_play_filled,
                                        label = "下一集",
                                        onClick = onOpenNextEpisode,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. 简洁简介正文（直接紧跟操作图标，点按展开/收起）
            if (overview.isNotBlank() || !isFullDetailLoaded) {
                item(key = "overview") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 14.dp),
                    ) {
                        if (overview.isNotBlank()) {
                            Text(
                                text = overview,
                                style = LgTheme.type.detailMeta,
                                color = Color.White.copy(alpha = 0.84f),
                                maxLines = if (overviewExpanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable(onClick = onToggleOverview),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.fill),
                            )
                        }
                    }
                }
            }

            // 4. 演职人员（参考图同款 78x78dp 圆角方形卡片，左对齐姓名与角色，导演排第一）
            if (cast.isNotEmpty()) {
                item(key = "cast") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DetailSectionHeader(
                            title = "演职人员",
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(cast, key = { "${if (it.isDirector) "dir" else "act"}_${it.id.ifBlank { it.name }}" }) { person ->
                                Column(
                                    horizontalAlignment = Alignment.Start,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .width(78.dp)
                                        .clickable { onClickCast(person) },
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(78.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(person.placeholderColor),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = person.name.take(1),
                                            style = LgTheme.type.title3,
                                            color = Color.White.copy(alpha = 0.72f),
                                        )
                                        if (!person.avatarUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = person.avatarUrl,
                                                contentDescription = person.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    Text(
                                        text = person.name,
                                        style = LgTheme.type.footnote.copy(fontWeight = FontWeight.Medium),
                                        color = Color.White.copy(alpha = 0.92f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = person.role,
                                        style = LgTheme.type.caption1,
                                        color = Color.White.copy(alpha = 0.48f),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. 艺术图 / 剧照（参考图同款 186x108dp 圆角横卡，点击全屏查看）
            if (stills.isNotEmpty()) {
                item(key = "stills") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DetailSectionHeader(
                            title = "艺术图",
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            itemsIndexed(stills, key = { _, s -> "still_${s.index}" }) { idx, still ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 186.dp, height = 108.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(still.placeholderColor)
                                        .clickable { onClickStill(idx) },
                                ) {
                                    if (!still.thumbUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = still.thumbUrl,
                                            contentDescription = "艺术图 ${idx + 1}",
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

            // 6. 类似作品（参考图同款 106x158dp 竖海报 + 右下角评分角标 + 标题 + 年份）
            item(key = "similar_anchor") {
                LaunchedEffect(Unit) { onSimilarSectionVisible() }
                if (similarItems.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        DetailSectionHeader(
                            title = "类似作品",
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(similarItems, key = { it.id }) { sim ->
                                val simW = if (sim.isLandscape) 184.dp else 106.dp
                                val simH = if (sim.isLandscape) 104.dp else 158.dp
                                Column(
                                    modifier = Modifier
                                        .width(simW)
                                        .clickable { onClickSimilar(sim) },
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(width = simW, height = simH)
                                            .clip(RoundedCornerShape(10.dp))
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
                                        if (!sim.rating.isNullOrBlank()) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(6.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color.Black.copy(alpha = 0.62f))
                                                    .padding(horizontal = 5.dp, vertical = 1.5.dp),
                                            ) {
                                                Text(
                                                    text = sim.rating,
                                                    style = LgTheme.type.caption2.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                                                    color = Color.White,
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = sim.title,
                                        style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
                                        color = Color.White.copy(alpha = 0.92f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!sim.year.isNullOrBlank()) {
                                        Text(
                                            text = sim.year,
                                            style = LgTheme.type.caption2.tabularNums(),
                                            color = Color.White.copy(alpha = 0.48f),
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 7. 影片信息（置底紧凑两列信息卡）
            if (!infoTable.isEmpty) {
                item(key = "info_table") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DetailSectionHeader(title = "影片信息")
                        DetailInfoTableCard(
                            model = infoTable.copy(genres = emptyList()),
                            onClickGenre = onClickGenre,
                            onClickStudio = onClickStudio,
                            onClickDirector = onClickDirector,
                        )
                    }
                }
            }
        }
        }

        // 0.2.5 始终悬浮的左右两颗苹果原生 iOS 26 液态玻璃圆钮（滚动时文字与图片直接穿透圆镜折射，无生硬方框顶栏）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LgGlassCircleButton(
                iconRes = R.drawable.ic_lg_back,
                contentDescription = "返回",
                onClick = onBack,
                size = 42.dp,
                iconSize = 20.dp,
                darkScrim = true,
                backdrop = overlayBackdrop,
            )
            LgGlassCircleButton(
                iconRes = R.drawable.ic_lg_more,
                contentDescription = "更多",
                onClick = onOpenMore,
                size = 42.dp,
                iconSize = 20.dp,
                darkScrim = true,
                backdrop = overlayBackdrop,
            )
        }
    }
}

@Composable
private fun DetailPrimaryPlayPill(
    text: String,
    progressFraction: Float = 0f,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val shape = RoundedCornerShape(24.dp)

    Box(
        modifier = modifier
            .height(48.dp)
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = shape,
                fillColor = com.liuguang.player.ui.components.lg.LgLiquidGlassDefaults.ProminentFill,
                rimIntensity = 1.1f,
                interactionSource = interactionSource,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // 内置播放进度条：底部 2.5dp 精致进度线，避免半透明整块矩形割裂水晶玻璃胶囊造成双层错觉
        if (progressFraction > 0.01f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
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
                text = text,
                style = LgTheme.type.subhead.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun DetailMinimalIconAction(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    iconTint: Color = Color.White.copy(alpha = 0.76f),
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(38.dp)
            .lgLiquidGlassButton(
                onClick = onClick,
                shape = CircleShape,
                interactionSource = interactionSource,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun DetailSectionHeader(
    title: String,
    count: Int? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = LgTheme.type.detailSectionTitle,
            color = Color.White,
        )
        if (count != null && count > 0) {
            Text(
                text = count.toString(),
                style = LgTheme.type.headline.tabularNums(),
                color = Color.White.copy(alpha = 0.50f),
                modifier = Modifier.padding(bottom = 2.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailInfoTableCard(
    model: DetailInfoTableModel,
    onClickGenre: (String) -> Unit,
    onClickStudio: (String) -> Unit,
    onClickDirector: (DetailPersonLinkUi) -> Unit,
) {
    val colors = LgTheme.colors
    val hasFooterRows = model.genres.isNotEmpty() ||
        model.studios.isNotEmpty() ||
        model.directors.isNotEmpty() ||
        !model.originalTitle.isNullOrBlank()

    val dividerColor = Color.White.copy(alpha = 0.08f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.045f)),
    ) {
        // 两列紧凑网格行（无毛玻璃）
        model.gridRows.forEachIndexed { rowIdx, (left, right) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                DetailInfoGridCell(
                    cell = left,
                    modifier = Modifier.weight(1f),
                )
                if (right != null) {
                    Box(
                        modifier = Modifier
                            .width(0.5.dp)
                            .fillMaxHeight()
                            .background(dividerColor),
                    )
                    DetailInfoGridCell(
                        cell = right,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            if (rowIdx < model.gridRows.lastIndex || hasFooterRows) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(dividerColor),
                )
            }
        }

        // 底部全宽行：类型 / 片商 / 导演 / 原名
        val footerItems = buildList<Pair<String, @Composable () -> Unit>> {
            if (model.genres.isNotEmpty()) {
                add(
                    "类型" to {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            model.genres.forEach { genre ->
                                Box(
                                    modifier = Modifier
                                        .lgLiquidGlassButton(
                                            onClick = { onClickGenre(genre) },
                                            shape = androidx.compose.foundation.shape.CircleShape,
                                            fillColor = Color.White.copy(alpha = 0.10f),
                                            inheritBackdrop = false,
                                            rimIntensity = 0.85f,
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = genre,
                                        style = LgTheme.type.footnote,
                                        color = Color.White.copy(alpha = 0.90f),
                                    )
                                }
                            }
                        }
                    },
                )
            }
            if (model.studios.isNotEmpty()) {
                add(
                    "片商" to {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            model.studios.forEach { studio ->
                                Text(
                                    text = studio,
                                    style = LgTheme.type.subhead,
                                    color = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onClickStudio(studio) }
                                        .padding(vertical = 2.dp),
                                )
                            }
                        }
                    },
                )
            }
            if (model.directors.isNotEmpty()) {
                add(
                    "导演" to {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            model.directors.forEach { dir ->
                                Text(
                                    text = dir.name,
                                    style = LgTheme.type.subhead,
                                    color = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { onClickDirector(dir) }
                                        .padding(vertical = 2.dp),
                                )
                            }
                        }
                    },
                )
            }
            if (!model.originalTitle.isNullOrBlank()) {
                add(
                    "原名" to {
                        Text(
                            text = model.originalTitle,
                            style = LgTheme.type.subhead,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    },
                )
            }
        }

        footerItems.forEachIndexed { idx, (label, content) ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = label,
                    style = LgTheme.type.caption2,
                    color = Color.White.copy(alpha = 0.48f),
                )
                content()
            }
            if (idx < footerItems.lastIndex) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(dividerColor),
                )
            }
        }
    }
}

@Composable
private fun DetailInfoGridCell(
    cell: DetailInfoCell,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = cell.label,
            style = LgTheme.type.caption2,
            color = Color.White.copy(alpha = 0.48f),
            maxLines = 1,
        )
        Text(
            text = cell.value,
            style = LgTheme.type.footnote.copy(fontWeight = FontWeight.Medium).tabularNums(),
            color = Color.White.copy(alpha = 0.90f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun formatChineseDate(premiereDate: String?, productionYear: Int?): String? {
    val iso = premiereDate?.trim()?.take(10)
    if (iso != null && iso.length == 10 && iso[4] == '-' && iso[7] == '-') {
        val y = iso.substring(0, 4).toIntOrNull()
        val m = iso.substring(5, 7).toIntOrNull()
        val d = iso.substring(8, 10).toIntOrNull()
        if (y != null && m != null && d != null && m in 1..12 && d in 1..31) {
            return "${y}年${m}月${d}日"
        }
    }
    return productionYear?.let { "${it}年" }
}

internal fun formatResolutionFromDims(width: Int?, height: Int?): String? {
    val w = width ?: 0
    val h = height ?: 0
    return when {
        w >= 3800 || h >= 2100 -> "4K"
        w >= 1900 || h >= 1000 -> "1080P"
        w >= 1200 || h >= 700 -> "720P"
        h > 0 -> "${h}P"
        else -> null
    }
}

internal fun formatCompactFileSize(bytes: Long): String {
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.1fG", gb)
    } else {
        val mb = (bytes / (1024.0 * 1024.0)).toInt().coerceAtLeast(1)
        "${mb}M"
    }
}
