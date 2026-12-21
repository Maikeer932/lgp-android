package com.liuguang.player.ui.settings
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.data.ServerActivityStore
import com.liuguang.player.data.ServerProfile
import com.liuguang.player.ui.server.ServerSwitcherSheet

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import com.liuguang.player.BuildConfig
import com.liuguang.player.R
import com.liuguang.player.data.HomeCacheStore
import com.liuguang.player.data.PlaybackInfoReason
import com.liuguang.player.data.RequestCounter
import com.liuguang.player.data.SessionStore
import com.liuguang.player.player.DecodeMode
import com.liuguang.player.player.ResumeByteCache
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgBannerTone
import com.liuguang.player.ui.components.lg.LgBottomSheet
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LgGlassFallbackCardFill
import com.liuguang.player.ui.components.lg.LgGroupedRow
import com.liuguang.player.ui.components.lg.LgGroupedSection
import com.liuguang.player.ui.components.lg.LgRowTrailing
import com.liuguang.player.ui.components.lg.LgSecondaryButton
import com.liuguang.player.ui.components.lg.LgSheetDetent
import com.liuguang.player.ui.components.lg.LgSwitch
import com.liuguang.player.ui.components.lg.LgTextButton
import com.liuguang.player.ui.components.lg.LocalLgBannerState
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.theme.LgHapticType
import com.liuguang.player.ui.theme.LgJankTracker
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.rememberLgHaptics
import com.liuguang.player.ui.theme.tabularNums
import com.liuguang.player.update.AppUpdateManager
import com.liuguang.player.update.UpdateUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val PLAYER_PREFS = "lg_player_prefs"
private const val KEY_SUBTITLE_PREF = "subtitle_pref"
private const val KEY_LONG_PRESS_SPEED = "long_press_speed"

internal val SUBTITLE_PREF_OPTIONS = listOf("zh" to "优先中文", "orig" to "原始", "off" to "关闭")
internal val LONG_PRESS_SPEED_OPTIONS = listOf("1.5" to "1.5×", "2.0" to "2.0×", "3.0" to "3.0×")

data class SettingsRowEntry(
    val title: String,
    val iconRes: Int,
    val value: String,
    val showOnlineDot: Boolean = false,
    val onClick: () -> Unit,
)

@Composable
fun SettingsScreen(
    sessionStore: SessionStore,
    requestCounter: RequestCounter,
    homeCacheStore: HomeCacheStore,
    resumeByteCache: ResumeByteCache,
    updateManager: AppUpdateManager,
    recreateCount: Int = 0,
    onManageServers: () -> Unit,
    onLoginGallery: () -> Unit,
    onAddOtherServer: () -> Unit,
    onOpenSearch: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    scrollToTopTrigger: Int = 0,
) {
    val colors = LgTheme.colors
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(PLAYER_PREFS, Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()
    val bannerState = LocalLgBannerState.current
    val motionEnabled = rememberDecorativeMotionEnabled()
    val haptics = rememberLgHaptics()

    val updateState by updateManager.state.collectAsState()
    val servers by sessionStore.serversFlow.collectAsState()
    val activeServer by sessionStore.activeServerFlow.collectAsState()
    val jankEnabled by LgJankTracker.enabled.collectAsState()
    val jankStats by LgJankTracker.homeScrollStats.collectAsState()

    val activeServerId = activeServer?.id ?: RequestCounter.DEFAULT_SERVER_ID
    val hasGalleryAccount = servers.any { it.isGallery && it.hasValidSession }

    var subtitlePref by remember { mutableStateOf(prefs.getString(KEY_SUBTITLE_PREF, "zh") ?: "zh") }
    var longPressSpeed by remember { mutableStateOf(prefs.getString(KEY_LONG_PRESS_SPEED, "2.0") ?: "2.0") }

    var imageCacheBytes by remember { mutableLongStateOf(0L) }
    var resumeCacheBytes by remember { mutableLongStateOf(0L) }
    var homeCacheBytes by remember { mutableLongStateOf(0L) }
    var libraryMovieCount by remember(activeServerId) { mutableIntStateOf(0) }
    var librarySeriesCount by remember(activeServerId) { mutableIntStateOf(0) }
    var counterSnapshot by remember(activeServerId) { mutableStateOf(requestCounter.snapshot(activeServerId)) }

    var showDecodeSheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showServers by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(sessionStore.isPlaybackSpeedVisible()) }
    var useProxy by remember { mutableStateOf(sessionStore.isLocalProxyEnabled()) }
    var showRouteSheet by remember(activeServerId) { mutableStateOf(false) }
    var showCacheSheet by remember { mutableStateOf(false) }
    var showDiagnosticsSheet by remember { mutableStateOf(false) }

    var versionTapCount by remember { mutableIntStateOf(0) }
    var easterEggVisible by remember { mutableStateOf(false) }
    val easterEggSweep = remember { Animatable(0f) }

    LaunchedEffect(easterEggVisible) {
        if (!easterEggVisible) return@LaunchedEffect
        if (motionEnabled) {
            easterEggSweep.snapTo(0f)
            easterEggSweep.animateTo(1f, tween(durationMillis = 1600, easing = LinearEasing))
            delay(400L)
        } else {
            delay(1_200L)
        }
        easterEggVisible = false
    }

    suspend fun refreshSizes() = withContext(Dispatchers.IO) {
        imageCacheBytes = dirSizeBytes(File(context.cacheDir, "image_cache"))
        resumeCacheBytes = resumeByteCache.totalSizeBytes()
        homeCacheBytes = homeCacheStore.sizeBytes()
    }

    LaunchedEffect(activeServerId) {
        refreshSizes()
        counterSnapshot = requestCounter.snapshot(activeServerId)
        val uid = activeServer?.userId.orEmpty()
        if (uid.isNotBlank()) {
            val cached = withContext(Dispatchers.IO) { homeCacheStore.loadSync(uid, activeServerId) }
            if (cached != null) {
                libraryMovieCount = cached.movieCount
                librarySeriesCount = cached.seriesCount
            }
        }
    }

    fun clearImageCache() {
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching { Coil.imageLoader(context).diskCache?.clear() }
                runCatching { Coil.imageLoader(context).memoryCache?.clear() }
                File(context.cacheDir, "image_cache").deleteRecursively()
            }
            refreshSizes()
            bannerState?.show("已清理封面缓存", LgBannerTone.Success)
        }
    }

    fun clearResumeCache() {
        scope.launch {
            withContext(Dispatchers.IO) { resumeByteCache.clearAll() }
            refreshSizes()
            bannerState?.show("已清理续播缓存", LgBannerTone.Success)
        }
    }

    fun clearHomeCache() {
        scope.launch {
            withContext(Dispatchers.IO) { homeCacheStore.clear() }
            refreshSizes()
            bannerState?.show("已清理首页缓存", LgBannerTone.Success)
        }
    }

    val currentDecode = DecodeMode.fromId(activeServer?.decodeModeId)
    val decodeLabel = when (currentDecode) {
        DecodeMode.HW_EMBED -> "硬解+"
        DecodeMode.HW_COPY -> "硬解"
        DecodeMode.SW -> "软解"
    }
    val subtitleLabel = SUBTITLE_PREF_OPTIONS.firstOrNull { it.first == subtitlePref }?.second ?: "优先中文"
    val speedLabel = LONG_PRESS_SPEED_OPTIONS.firstOrNull { it.first == longPressSpeed }?.second ?: "2.0×"

    val totalCacheBytes = imageCacheBytes + resumeCacheBytes + homeCacheBytes
    LaunchedEffect(activeServerId, activeServer?.userId) {
        ServerActivityStore.refresh(context, listOfNotNull(activeServer))
    }
    val serverStatusLine = activeServer?.let { ServerActivityStore.subtitle(context, it) } ?: "点击添加服务器"
    val routeSummary = activeServer?.let { srv ->
        val idx = srv.lockedUrlIndex ?: srv.activeUrlIndex
        when {
            srv.isGallery -> if (ServerProfile.isGalleryLine2Url(srv.activeUrl)) "流光白线" else "主线路"
            srv.urls.size > 1 && srv.lockedUrlIndex == null -> "自动"
            else -> "线路 ${idx + 1}"
        }
    } ?: "未连接"

    val updateSummary = when {
        !hasGalleryAccount -> "需登录画廊"
        updateState is UpdateUiState.Checking -> "检查中..."
        updateState is UpdateUiState.Available -> "发现新版本"
        updateState is UpdateUiState.UpToDate -> "已是最新"
        else -> "已是最新"
    }
    var doubleTapSeekSec by remember { mutableIntStateOf(sessionStore.getDoubleTapSeekSeconds()) }
    var showDoubleTapSheet by remember { mutableStateOf(false) }
    var playerMaxCacheEnabled by remember { mutableStateOf(sessionStore.isPlayerMaxCacheEnabled()) }
    var playerMaxCacheWifiMb by remember { mutableIntStateOf(sessionStore.getPlayerMaxCacheWifiMb()) }
    var playerMaxCacheMobileMb by remember { mutableIntStateOf(sessionStore.getPlayerMaxCacheMobileMb()) }
    var showPlayerMaxCacheSheet by remember { mutableStateOf(false) }
    val playerMaxCacheSummary = if (playerMaxCacheEnabled) {
        if (playerMaxCacheWifiMb == playerMaxCacheMobileMb) SessionStore.formatPlayerCacheMb(playerMaxCacheWifiMb)
        else "已开启"
    } else {
        "已禁用"
    }

    val libraryCountLine = remember(libraryMovieCount, librarySeriesCount) {
        if (libraryMovieCount <= 0 && librarySeriesCount <= 0) {
            ""
        } else {
            val parts = buildList {
                if (libraryMovieCount > 0) add("电影 ${String.format(Locale.US, "%,d", libraryMovieCount)}")
                if (librarySeriesCount > 0) add("剧集 ${String.format(Locale.US, "%,d", librarySeriesCount)}")
            }
            parts.joinToString(" · ")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        SettingsScreenContent(
            versionName = BuildConfig.VERSION_NAME,
            scrollToTopTrigger = scrollToTopTrigger,
            serverStatusLine = serverStatusLine,
            serverName = activeServer?.displayName ?: "未连接服务器",
            serverIcon = activeServer?.iconUrl,
            isGallery = activeServer?.isGallery == true,
            onSwitchServer = { showServers = true },
            showSpeed = showSpeed,
            onSpeedVisibility = { visible ->
                sessionStore.setPlaybackSpeedVisible(visible)
                showSpeed = visible
            },
            useProxy = useProxy,
            onProxyChange = { enabled ->
                sessionStore.setLocalProxyEnabled(enabled)
                useProxy = enabled
            },
            libraryCountLine = libraryCountLine,
            decodeModeText = decodeLabel,
            subtitlePrefText = subtitleLabel,
            longPressSpeedText = speedLabel,
            doubleTapSeekText = "${doubleTapSeekSec} 秒",
            playerMaxCacheText = playerMaxCacheSummary,
            serverCountText = "${servers.size} 个",
            serverOnline = activeServer != null,
            routeSummaryText = routeSummary,
            cacheSummaryText = formatBytes(totalCacheBytes),
            updateSummaryText = updateSummary,
            onTapVersion = {
                versionTapCount++
                if (versionTapCount >= 7) {
                    versionTapCount = 0
                    haptics.perform(LgHapticType.RefreshTrigger)
                    easterEggVisible = true
                    bannerState?.show("你发现了流光 ✨", LgBannerTone.Info, durationMillis = 2_000L)
                }
            },
            onOpenSearch = onOpenSearch,
            onClickDecode = { showDecodeSheet = true },
            onClickSubtitle = { showSubtitleSheet = true },
            onClickSpeed = { showSpeedSheet = true },
            onClickDoubleTapSeek = { showDoubleTapSheet = true },
            onClickPlayerMaxCache = { showPlayerMaxCacheSheet = true },
            onClickServers = onManageServers,
            onClickRoute = { showRouteSheet = true },
            onClickCache = {
                scope.launch { refreshSizes() }
                showCacheSheet = true
            },
            onClickUpdate = {
                if (hasGalleryAccount &&
                    updateState !is UpdateUiState.Checking &&
                    updateState !is UpdateUiState.Downloading
                ) {
                    updateManager.checkForUpdate(manual = true)
                    bannerState?.show("正在检查更新...", LgBannerTone.Info)
                } else if (!hasGalleryAccount) {
                    bannerState?.show("自动更新需要流光画廊账号", LgBannerTone.Info)
                }
            },
            onClickDiagnostics = {
                counterSnapshot = requestCounter.snapshot(activeServerId)
                showDiagnosticsSheet = true
            },
        )

        if (easterEggVisible && motionEnabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val phase = easterEggSweep.value
                        val band = size.width * 0.65f
                        val startX = phase * (size.width + band) - band
                        val brush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                colors.liuguangStart.copy(alpha = 0.35f),
                                colors.liuguangMid.copy(alpha = 0.45f),
                                colors.liuguangEnd.copy(alpha = 0.35f),
                                Color.Transparent,
                            ),
                            start = androidx.compose.ui.geometry.Offset(startX, 0f),
                            end = androidx.compose.ui.geometry.Offset(startX + band, size.height),
                        )
                        drawRect(brush = brush)
                    },
            )
        }
    }

    // 解码方式三选一弹层
    if (showDecodeSheet) {
        LgBottomSheet(
            visible = true,
            onDismiss = { showDecodeSheet = false },
            title = "视频解码",
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LgGroupedSection(cornerRadius = 18.dp) {
                    val modes = listOf(
                        DecodeMode.HW_EMBED to "硬解+",
                        DecodeMode.HW_COPY to "硬解",
                        DecodeMode.SW to "软解",
                    )
                    modes.forEachIndexed { idx, (mode, label) ->
                        LgGroupedRow(
                            title = label,
                            trailing = LgRowTrailing.Value(if (mode == currentDecode) "当前" else ""),
                            showDivider = idx < modes.lastIndex,
                            onClick = {
                                activeServer?.let { srv ->
                                    sessionStore.updateServer(srv.id) {
                                        it.copy(decodeModeId = mode.id, decodeModeUserSelected = true)
                                    }
                                }
                                showDecodeSheet = false
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // 字幕偏好三选一弹层
    if (showSubtitleSheet) {
        LgBottomSheet(
            visible = true,
            onDismiss = { showSubtitleSheet = false },
            title = "字幕偏好",
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                LgGroupedSection(cornerRadius = 18.dp) {
                    SUBTITLE_PREF_OPTIONS.forEachIndexed { idx, (code, label) ->
                        LgGroupedRow(
                            title = label,
                            trailing = LgRowTrailing.Value(if (code == subtitlePref) "当前" else ""),
                            showDivider = idx < SUBTITLE_PREF_OPTIONS.lastIndex,
                            onClick = {
                                subtitlePref = code
                                prefs.edit().putString(KEY_SUBTITLE_PREF, code).apply()
                                showSubtitleSheet = false
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // 长按倍速三选一弹层
    if (showSpeedSheet) {
        LgBottomSheet(
            visible = true,
            onDismiss = { showSpeedSheet = false },
            title = "长按倍速",
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                LgGroupedSection(cornerRadius = 18.dp) {
                    LONG_PRESS_SPEED_OPTIONS.forEachIndexed { idx, (code, label) ->
                        LgGroupedRow(
                            title = label,
                            trailing = LgRowTrailing.Value(if (code == longPressSpeed) "当前" else ""),
                            showDivider = idx < LONG_PRESS_SPEED_OPTIONS.lastIndex,
                            onClick = {
                                longPressSpeed = code
                                prefs.edit().putString(KEY_LONG_PRESS_SPEED, code).apply()
                                showSpeedSheet = false
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // 双击快进/快退秒数三选一弹层（3秒 / 5秒 / 10秒）
    if (showDoubleTapSheet) {
        LgBottomSheet(
            visible = true,
            onDismiss = { showDoubleTapSheet = false },
            title = "双击快进 / 快退",
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                LgGroupedSection(cornerRadius = 18.dp) {
                    val options = com.liuguang.player.data.SessionStore.ALLOWED_DOUBLE_TAP_SEEK_SECONDS
                    options.forEachIndexed { idx, sec ->
                        LgGroupedRow(
                            title = "${sec} 秒",
                            trailing = LgRowTrailing.Value(if (sec == doubleTapSeekSec) "当前" else ""),
                            showDivider = idx < options.lastIndex,
                            onClick = {
                                doubleTapSeekSec = sec
                                sessionStore.setDoubleTapSeekSeconds(sec)
                                showDoubleTapSheet = false
                            },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // 0.3.2 播放器最大缓存弹层（开启/禁用 + Wi-Fi / 移动网络分别选 150M~4G，退出播放自动清除）
    if (showPlayerMaxCacheSheet) {
        LgBottomSheet(
            visible = true,
            onDismiss = { showPlayerMaxCacheSheet = false },
            title = "播放缓存上限",
            initialDetent = LgSheetDetent.Half,
        ) {
            PlayerMaxCacheSheetContent(
                enabled = playerMaxCacheEnabled,
                wifiMb = playerMaxCacheWifiMb,
                mobileMb = playerMaxCacheMobileMb,
                onToggleEnabled = { next ->
                    playerMaxCacheEnabled = next
                    sessionStore.setPlayerMaxCacheEnabled(next)
                },
                onSelectWifiMb = { mb ->
                    playerMaxCacheWifiMb = mb
                    sessionStore.setPlayerMaxCacheWifiMb(mb)
                },
                onSelectMobileMb = { mb ->
                    playerMaxCacheMobileMb = mb
                    sessionStore.setPlayerMaxCacheMobileMb(mb)
                },
            )
        }
    }

    // 线路选择弹层（支持画廊主线路/白线一键切换，画廊线路不可删改地址）
    if (showServers) {
        ServerSwitcherSheet(
            servers = servers,
            activeServerId = activeServer?.id,
            onDismiss = { showServers = false },
            onSelectServer = { sessionStore.setActiveServer(it) },
            onLoginGallery = onLoginGallery,
            onAddOtherServer = onAddOtherServer,
            onManageServers = onManageServers,
        )
    }

    if (showRouteSheet) {
        val srv = activeServer
        LgBottomSheet(
            visible = true,
            onDismiss = { showRouteSheet = false },
            title = "播放线路",
            initialDetent = LgSheetDetent.Half,
        ) {
            if (srv == null) {
                Text("请先添加服务器", color = colors.label2, modifier = Modifier.padding(16.dp))
            } else {
                Text(srv.displayName, color = colors.label2, modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
                val routeItems = srv.urls.mapIndexed { idx, url ->
                    val name = if (srv.isGallery) {
                        if (ServerProfile.isGalleryLine2Url(url)) "流光白线" else "主线路"
                    } else {
                        "线路 ${idx + 1} · ${ServerProfile.extractHost(url)}"
                    }
                    val lat = srv.lastMeasuredLatencyMs[url.trimEnd('/')]
                    RouteOptionUi(
                        index = idx,
                        label = name,
                        latencyText = lat?.let { "$it ms" }.orEmpty(),
                        isSelected = idx == (srv.lockedUrlIndex ?: srv.activeUrlIndex) && (srv.isGallery || srv.urls.size == 1 || srv.lockedUrlIndex != null),
                    )
                }
                RoutePickerSheetContent(
                    isGallery = srv.isGallery,
                    autoSelected = srv.lockedUrlIndex == null && !srv.isGallery,
                    routes = routeItems,
                    onSelectAuto = {
                        sessionStore.updateServer(srv.id) { current ->
                            val best = current.urls.indices.minByOrNull { index ->
                                current.lastMeasuredLatencyMs[current.urls[index].trimEnd('/')] ?: Long.MAX_VALUE
                            }?.takeIf { current.lastMeasuredLatencyMs.containsKey(current.urls[it].trimEnd('/')) }
                            current.copy(lockedUrlIndex = null, activeUrlIndex = best ?: current.activeUrlIndex, lastLatencyCheckMs = 0)
                        }
                        showRouteSheet = false
                    },
                    onSelectRoute = { idx ->
                        sessionStore.updateServer(srv.id) {
                            if (it.urls.getOrNull(idx) == srv.urls[idx]) it.copy(activeUrlIndex = idx, lockedUrlIndex = idx)
                            else it
                        }
                        showRouteSheet = false
                    },
                )
                Text(
                    when {
                        srv.isGallery -> "仅对当前服务器生效。流光白线仅对已获授权的账号开放。"
                        srv.urls.size < 2 -> "可在服务器管理中为此服务器添加备用线路。"
                        else -> "仅对当前服务器生效。手动选择后将固定使用该线路。"
                    },
                    color = colors.label2, style = LgTheme.type.footnote,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                )
            }
        }
    }

    // 缓存管理二级弹层
    if (showCacheSheet) {
        LgBottomSheet(
            visible = true,
            onDismiss = { showCacheSheet = false },
            title = "缓存管理",
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LgGroupedSection(cornerRadius = 18.dp) {
                    LgGroupedRow(
                        title = "封面缓存",
                        trailing = LgRowTrailing.Value(formatBytes(imageCacheBytes)),
                        onClick = { clearImageCache() },
                    )
                    LgGroupedRow(
                        title = "续播缓存",
                        trailing = LgRowTrailing.Value(formatBytes(resumeCacheBytes)),
                        onClick = { clearResumeCache() },
                    )
                    LgGroupedRow(
                        title = "首页缓存",
                        trailing = LgRowTrailing.Value(formatBytes(homeCacheBytes)),
                        showDivider = false,
                        onClick = { clearHomeCache() },
                    )
                }
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    LgTextButton(
                        text = "清除全部缓存",
                        destructive = true,
                        onClick = {
                            clearImageCache()
                            clearResumeCache()
                            clearHomeCache()
                        },
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // 诊断信息二级弹层
    if (showDiagnosticsSheet) {
        LgBottomSheet(
            visible = true,
            onDismiss = { showDiagnosticsSheet = false },
            title = "运行诊断",
            initialDetent = LgSheetDetent.Full,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LgGroupedSection(header = "性能监控", cornerRadius = 18.dp) {
                    LgGroupedRow(
                        title = "首页帧率诊断",
                        subtitle = if (jankEnabled) {
                            String.format(
                                Locale.US,
                                "卡顿帧 %.1f%%（%d / %d）",
                                jankStats.jankPercent,
                                jankStats.jankyFrames,
                                jankStats.totalFrames,
                            )
                        } else null,
                        trailing = LgRowTrailing.Toggle(
                            checked = jankEnabled,
                            onCheckedChange = { LgJankTracker.setEnabled(it) },
                        ),
                        showDivider = false,
                    )
                }

                LgGroupedSection(header = "请求统计（当前服务器）", cornerRadius = 18.dp) {
                    LgGroupedRow(
                        title = "API 总请求",
                        trailing = LgRowTrailing.Value("${counterSnapshot.totalApiCount}"),
                    )
                    LgGroupedRow(
                        title = "图片网络请求",
                        trailing = LgRowTrailing.Value("${counterSnapshot.imageNetworkCount}"),
                    )
                    LgGroupedRow(
                        title = "主界面重建次数",
                        trailing = LgRowTrailing.Value("$recreateCount"),
                        showDivider = false,
                    )
                }

                val pbBreakdown = counterSnapshot.playbackInfoByReason
                if (pbBreakdown.values.any { it > 0 }) {
                    LgGroupedSection(header = "PlaybackInfo 明细", cornerRadius = 18.dp) {
                        val entries = PlaybackInfoReason.entries.filter { (pbBreakdown[it] ?: 0) > 0 }
                        entries.forEachIndexed { idx, reason ->
                            LgGroupedRow(
                                title = reason.label,
                                trailing = LgRowTrailing.Value("${pbBreakdown[reason] ?: 0}"),
                                showDivider = idx < entries.lastIndex,
                            )
                        }
                    }
                }

                if (counterSnapshot.otherTopPaths.isNotEmpty()) {
                    LgGroupedSection(header = "其它路径（Top 10）", cornerRadius = 18.dp) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            counterSnapshot.otherTopPaths.forEach { (path, pathCount) ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = path,
                                        style = LgTheme.type.caption2,
                                        color = colors.label2,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = pathCount.toString(),
                                        style = LgTheme.type.caption2.tabularNums().copy(fontFamily = FontFamily.Monospace),
                                        color = colors.label,
                                    )
                                }
                            }
                        }
                    }
                }

                LgSecondaryButton(
                    text = "清零当前服务器统计",
                    onClick = {
                        requestCounter.reset(activeServerId)
                        LgJankTracker.reset()
                        counterSnapshot = requestCounter.snapshot(activeServerId)
                        bannerState?.show("已清零统计", LgBannerTone.Info)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

fun buildSettingsGroups(
    decodeModeText: String,
    subtitlePrefText: String,
    longPressSpeedText: String,
    serverCountText: String,
    serverOnline: Boolean,
    routeSummaryText: String,
    cacheSummaryText: String,
    updateSummaryText: String,
    onClickDecode: () -> Unit,
    onClickSubtitle: () -> Unit,
    onClickSpeed: () -> Unit,
    onClickServers: () -> Unit,
    onClickRoute: () -> Unit,
    onClickCache: () -> Unit,
    onClickUpdate: () -> Unit,
    onClickDiagnostics: () -> Unit,
    doubleTapSeekText: String = "10 秒",
    onClickDoubleTapSeek: () -> Unit = {},
    playerMaxCacheText: String = "已禁用",
    onClickPlayerMaxCache: () -> Unit = {},
): List<Pair<String, List<SettingsRowEntry>>> = listOf(
    "服务器与网络" to listOf(
        SettingsRowEntry("服务器管理", R.drawable.ic_lg_set_server, serverCountText, showOnlineDot = serverOnline, onClick = onClickServers),
        SettingsRowEntry("播放线路", R.drawable.ic_lg_set_line, routeSummaryText, onClick = onClickRoute),
    ),
    "播放与手势" to listOf(
        SettingsRowEntry("视频解码", R.drawable.ic_lg_set_play, decodeModeText, onClick = onClickDecode),
        SettingsRowEntry("字幕偏好", R.drawable.ic_lg_set_sub, subtitlePrefText, onClick = onClickSubtitle),
        SettingsRowEntry("长按倍速", R.drawable.ic_lg_set_speed, longPressSpeedText, onClick = onClickSpeed),
        SettingsRowEntry("双击快进 / 快退", R.drawable.ic_lg_set_speed, doubleTapSeekText, onClick = onClickDoubleTapSeek),
        SettingsRowEntry("播放缓存上限", R.drawable.ic_lg_set_cache, playerMaxCacheText, onClick = onClickPlayerMaxCache),
    ),
    "外观与存储" to listOf(
        SettingsRowEntry("缓存管理", R.drawable.ic_lg_set_cache, cacheSummaryText, onClick = onClickCache),
    ),
    "支持与关于" to listOf(
        SettingsRowEntry("检查更新", R.drawable.ic_lg_refresh, updateSummaryText, onClick = onClickUpdate),
        SettingsRowEntry("运行诊断", R.drawable.ic_lg_set_pulse, "", onClick = onClickDiagnostics),
    ),
)

/**
 * 0.2.1.1 设置页一级内容（已移除“默认画质”，每行均绑定真实点击行为）。
 */
@Composable
fun SettingsScreenContent(
    versionName: String,
    scrollToTopTrigger: Int = 0,
    serverStatusLine: String,
    serverName: String = "流光画廊",
    serverIcon: String? = null,
    isGallery: Boolean = true,
    onSwitchServer: () -> Unit = {},
    showSpeed: Boolean = true,
    onSpeedVisibility: (Boolean) -> Unit = {},
    useProxy: Boolean = true,
    onProxyChange: (Boolean) -> Unit = {},
    libraryCountLine: String = "",
    decodeModeText: String = "硬解+",
    subtitlePrefText: String = "优先中文",
    longPressSpeedText: String = "2.0×",
    doubleTapSeekText: String = "10 秒",
    playerMaxCacheText: String = "已禁用",
    serverCountText: String = "1 台",
    serverOnline: Boolean = true,
    routeSummaryText: String = "自动",
    cacheSummaryText: String = "0 B",
    updateSummaryText: String = "已是最新",
    onTapVersion: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onClickDecode: () -> Unit = {},
    onClickSubtitle: () -> Unit = {},
    onClickSpeed: () -> Unit = {},
    onClickDoubleTapSeek: () -> Unit = {},
    onClickPlayerMaxCache: () -> Unit = {},
    onClickServers: () -> Unit = {},
    onClickRoute: () -> Unit = {},
    onClickCache: () -> Unit = {},
    onClickUpdate: () -> Unit = {},
    onClickDiagnostics: () -> Unit = {},
) {
    val colors = LgTheme.colors
    val backdrop = LocalLgBackdrop.current
    val app = LocalContext.current.applicationContext
    val iconManager = remember(app) { LauncherIcons(app) }
    var activeIcon by remember(iconManager) { mutableStateOf(iconManager.current()) }
    val groups = buildSettingsGroups(
        decodeModeText = decodeModeText,
        subtitlePrefText = subtitlePrefText,
        longPressSpeedText = longPressSpeedText,
        doubleTapSeekText = doubleTapSeekText,
        playerMaxCacheText = playerMaxCacheText,
        serverCountText = serverCountText,
        serverOnline = serverOnline,
        routeSummaryText = routeSummaryText,
        cacheSummaryText = cacheSummaryText,
        updateSummaryText = updateSummaryText,
        onClickDecode = onClickDecode,
        onClickSubtitle = onClickSubtitle,
        onClickSpeed = onClickSpeed,
        onClickDoubleTapSeek = onClickDoubleTapSeek,
        onClickPlayerMaxCache = onClickPlayerMaxCache,
        onClickServers = onClickServers,
        onClickRoute = onClickRoute,
        onClickCache = onClickCache,
        onClickUpdate = onClickUpdate,
        onClickDiagnostics = onClickDiagnostics,
    )

    val scrollState = rememberScrollState()
    var lastHandledTopTick by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledTopTick) {
            lastHandledTopTick = scrollToTopTrigger
            scrollState.animateScrollTo(0)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .navigationBarsPadding()
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 128.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("设置", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = colors.warmLabel,
                modifier = Modifier.weight(1f).padding(start = 6.dp))
            LgGlassCircleButton(iconRes = R.drawable.ic_lg_search, contentDescription = "搜索",
                onClick = onOpenSearch, size = 44.dp, iconSize = 21.dp, iconTint = colors.warmLabel)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .lgGlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    fillColor = colors.glassFill,
                    borderColor = colors.glassBorder,
                    topHighlightColor = colors.glassHighlight,
                    blurRadius = 24.dp,
                    backdrop = backdrop,
                    shadowElevation = 10.dp,
                    fallbackFillColor = LgGlassFallbackCardFill,
                )
                .clip(RoundedCornerShape(28.dp)).clickable(onClick = onSwitchServer)
                .padding(start = 14.dp, top = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val badge = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
            if (!serverIcon.isNullOrBlank()) {
                coil.compose.AsyncImage(model = serverIcon, contentDescription = null, modifier = badge)
            } else if (isGallery) {
                Image(
                    painter = painterResource(id = activeIcon?.preview ?: R.drawable.ic_lg_brand_icon),
                    contentDescription = null, modifier = badge,
                )
            } else {
                Box(badge.background(colors.otherServerAvatar), contentAlignment = Alignment.Center) {
                    Text(serverName.take(1), fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(serverName, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.warmLabel,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = serverStatusLine,
                    fontSize = LgType.footnote.fontSize,
                    lineHeight = LgType.footnote.lineHeight,
                    color = colors.warmLabel.copy(alpha = 0.70f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("⇄", color = colors.warmLabel, fontSize = 24.sp)
        }

        groups.forEach { (header, rows) ->
            LgGroupedSection(
                header = header,
                warmTint = true,
                modifier = Modifier.padding(top = 8.dp),
            ) {
                if (header == "外观与存储") {
                    LauncherIconSetting(iconManager, activeIcon) { activeIcon = it }
                }
                rows.forEachIndexed { idx, row ->
                    LgGroupedRow(
                        title = row.title,
                        leadingIconRes = row.iconRes,
                        warmTint = true,
                        trailing = LgRowTrailing.Chevron(value = row.value.ifBlank { null }),
                        showDivider = idx < rows.lastIndex || header != "外观与存储",
                        onClick = row.onClick,
                    )
                }
                when (header) {
                    "服务器与网络" -> LgGroupedRow(
                        title = "本地播放代理", leadingIconRes = R.drawable.ic_lg_set_line,
                        trailing = LgRowTrailing.Toggle(useProxy, onProxyChange),
                        warmTint = true, showDivider = false, onClick = { onProxyChange(!useProxy) },
                    )
                    "播放与手势" -> LgGroupedRow(
                        title = "显示播放网速", leadingIconRes = R.drawable.ic_lg_set_pulse,
                        trailing = LgRowTrailing.Toggle(showSpeed, onSpeedVisibility),
                        warmTint = true, showDivider = false, onClick = { onSpeedVisibility(!showSpeed) },
                    )
                    "支持与关于" -> LgGroupedRow(
                        title = "应用版本", leadingIconRes = R.drawable.ic_lg_brand_icon,
                        trailing = LgRowTrailing.Value(versionName),
                        warmTint = true, showDivider = false, onClick = onTapVersion,
                    )
                }
            }
        }
    }
}

data class RouteOptionUi(
    val index: Int,
    val label: String,
    val latencyText: String = "",
    val isSelected: Boolean = false,
)

@Composable
fun RoutePickerSheetContent(
    isGallery: Boolean,
    autoSelected: Boolean,
    routes: List<RouteOptionUi>,
    onSelectAuto: () -> Unit = {},
    onSelectRoute: (Int) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        LgGroupedSection(cornerRadius = 18.dp) {
            if (!isGallery && routes.size > 1) {
                LgGroupedRow(
                    title = "自动选择最快线路",
                    trailing = LgRowTrailing.Value(if (autoSelected) "✓" else ""),
                    showDivider = routes.isNotEmpty(),
                    onClick = onSelectAuto,
                )
            }
            routes.forEachIndexed { idx, route ->
                val valueStr = buildString {
                    if (route.latencyText.isNotBlank()) append(route.latencyText)
                    if (route.isSelected) {
                        if (isNotEmpty()) append(" · ")
                        append("✓")
                    }
                }
                LgGroupedRow(
                    title = route.label,
                    trailing = LgRowTrailing.Value(valueStr),
                    showDivider = idx < routes.lastIndex,
                    onClick = { onSelectRoute(route.index) },
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlayerMaxCacheSheetContent(
    enabled: Boolean,
    wifiMb: Int,
    mobileMb: Int,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectWifiMb: (Int) -> Unit,
    onSelectMobileMb: (Int) -> Unit,
) {
    val colors = LgTheme.colors
    val options = SessionStore.ALLOWED_PLAYER_MAX_CACHE_MB
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LgGroupedSection(cornerRadius = 18.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleEnabled(!enabled) }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(
                        text = "启用播放缓存上限",
                        style = LgTheme.type.body,
                        color = colors.label,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = "开启后按网络类型预缓存视频，退出播放后自动清除",
                        style = LgTheme.type.caption2,
                        color = colors.label2,
                    )
                }
                LgSwitch(
                    checked = enabled,
                    onCheckedChange = onToggleEnabled,
                )
            }
        }

        if (enabled) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Wi‑Fi 网络最大缓存",
                    style = LgTheme.type.caption1,
                    color = colors.label2,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { mb ->
                        val selected = mb == wifiMb
                        Box(
                            modifier = Modifier
                                .lgLiquidGlassButton(
                                    onClick = { onSelectWifiMb(mb) },
                                    shape = RoundedCornerShape(12.dp),
                                    fillColor = if (selected) colors.tint.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
                                    rimIntensity = if (selected) 1.2f else 0.8f,
                                    glowColor = if (selected) colors.tint.copy(alpha = 0.30f) else com.liuguang.player.ui.components.lg.LgLiquidGlassDefaults.GlowColor,
                                    inheritBackdrop = false,
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = SessionStore.formatPlayerCacheMb(mb),
                                style = LgTheme.type.body.tabularNums(),
                                color = if (selected) colors.tint else colors.label,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "移动网络最大缓存",
                    style = LgTheme.type.caption1,
                    color = colors.label2,
                    fontWeight = FontWeight.Medium,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    options.forEach { mb ->
                        val selected = mb == mobileMb
                        Box(
                            modifier = Modifier
                                .lgLiquidGlassButton(
                                    onClick = { onSelectMobileMb(mb) },
                                    shape = RoundedCornerShape(12.dp),
                                    fillColor = if (selected) colors.tint.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f),
                                    rimIntensity = if (selected) 1.2f else 0.8f,
                                    glowColor = if (selected) colors.tint.copy(alpha = 0.30f) else com.liuguang.player.ui.components.lg.LgLiquidGlassDefaults.GlowColor,
                                    inheritBackdrop = false,
                                )
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = SessionStore.formatPlayerCacheMb(mb),
                                style = LgTheme.type.body.tabularNums(),
                                color = if (selected) colors.tint else colors.label,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = "缓存仅在当前播放期间有效，退出播放页后将自动彻底删除，不会长期占用手机存储。",
            style = LgTheme.type.caption2,
            color = colors.label3,
        )
        Spacer(modifier = Modifier.height(16.dp))
    }
}

private fun dirSizeBytes(file: File): Long {
    if (!file.exists()) return 0L
    if (file.isFile) return file.length()
    return file.listFiles()?.sumOf { dirSizeBytes(it) } ?: 0L
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(Locale.US, "%.1f MB", mb)
}
