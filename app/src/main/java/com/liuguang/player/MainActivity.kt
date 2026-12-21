package com.liuguang.player

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import com.liuguang.player.ui.components.lg.LgGlassDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.FileProvider
import androidx.metrics.performance.JankStats
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.liuguang.player.crash.CrashGuard
import com.liuguang.player.data.CategoryListMode
import com.liuguang.player.data.GalleryFeatureGate
import com.liuguang.player.data.ItemDestination
import com.liuguang.player.data.ItemNavigator
import com.liuguang.player.ui.category.CategoryScreen
import com.liuguang.player.ui.components.lg.LgBottomBar
import com.liuguang.player.ui.components.lg.LgBottomBarCollapseState
import com.liuguang.player.ui.components.lg.LgBottomBarItem
import com.liuguang.player.ui.components.lg.LgPrimaryButton
import com.liuguang.player.ui.components.lg.LgTextButton
import com.liuguang.player.ui.components.lg.LgTopBannerHost
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.LocalLgBottomBarCollapseState
import com.liuguang.player.ui.components.lg.lgSwipeBack
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.liuguang.player.ui.components.lg.LocalLgBannerState
import com.liuguang.player.ui.components.lg.rememberLgBannerState
import com.liuguang.player.ui.detail.DetailScreen
import com.liuguang.player.ui.detail.PersonDetailScreen
import com.liuguang.player.ui.home.AllLibrariesScreen
import com.liuguang.player.ui.home.FavoritesScreen
import com.liuguang.player.ui.home.HomeScreen
import com.liuguang.player.ui.login.LoginScreen
import com.liuguang.player.ui.player.PlayerActivity
import com.liuguang.player.ui.rooms.RoomsScreen
import com.liuguang.player.ui.search.SearchScreen
import com.liuguang.player.ui.series.SeriesScreen
import com.liuguang.player.ui.server.AddServerScreen
import com.liuguang.player.ui.server.ServerManageScreen
import com.liuguang.player.ui.settings.SettingsScreen
import com.liuguang.player.ui.theme.LgJankTracker
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.welcome.WelcomeScreen
import com.liuguang.player.update.AppUpdateManager
import com.liuguang.player.update.AppUpdatePolicy
import com.liuguang.player.update.UpdateUiState
import java.io.File
import kotlinx.coroutines.launch
import java.util.Locale

private val TOP_TAB_ROUTES = setOf("home", "rooms", "settings")

class MainActivity : ComponentActivity() {
    private var pendingInstallApk: File? = null
    private var jankStats: JankStats? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LiuguangApp
        val bypassSafeMode = intent?.getBooleanExtra(EXTRA_BYPASS_SAFE_MODE, false) == true
        if (!bypassSafeMode && CrashGuard.shouldEnterSafeMode(this)) {
            startActivity(Intent(this, SafeModeActivity::class.java))
            finish()
            return
        }
        val isRecreated = savedInstanceState != null
        val recreateCount = if (isRecreated) {
            app.mainActivityRecreateCount.incrementAndGet()
        } else {
            app.mainActivityRecreateCount.get()
        }
        Log.i("LgNav", "MainActivity.onCreate recreated=$isRecreated recreateCount=$recreateCount")
        setContent {
            LgTheme {
                val jankEnabled by LgJankTracker.enabled.collectAsState()
                LaunchedEffect(jankEnabled) {
                    syncJankStats(jankEnabled)
                }
                val bannerState = rememberLgBannerState()
                CompositionLocalProvider(LocalLgBannerState provides bannerState) {
                    Box(modifier = Modifier.fillMaxSize().background(LgTheme.colors.bg)) {
                        AppNavHost(
                            app = app,
                            onLaunchPlayer = { itemId, title, resumeTicks, tapElapsedMs, createRoom, joinRoomCode, initialPaused, initialSpeed, seriesId ->
                                startActivity(
                                    PlayerActivity.createIntent(
                                        context = this@MainActivity,
                                        itemId = itemId,
                                        title = title,
                                        resumePositionTicks = resumeTicks,
                                        tapElapsedMs = tapElapsedMs,
                                        createRoom = createRoom,
                                        joinRoomCode = joinRoomCode,
                                        initialPaused = initialPaused,
                                        initialSpeed = initialSpeed,
                                        seriesId = seriesId,
                                    ),
                                )
                            },
                            onInstallApk = { apkFile ->
                                requestInstallApk(apkFile)
                            },
                        )
                        LgTopBannerHost(state = bannerState)
                    }
                }
            }
        }

        try {
            if (app.sessionStore.getGallerySession() != null) {
                app.updateManager.checkForUpdate(manual = false)
            }
        } catch (e: Throwable) {
            Log.w("LgNav", "checkForUpdate onCreate failed", e)
        }

        // 首帧画出来 5 秒后清零启动崩溃计数并后台上报待传崩溃日志
        try {
            window?.decorView?.post {
                window?.decorView?.postDelayed({
                    if (!isFinishing && !isDestroyed) {
                        CrashGuard.markStartupSucceeded(app)
                        CrashGuard.uploadPendingCrashesAsync(app, app.apiClient.okHttpClient, app.sessionStore)
                    }
                }, STARTUP_SUCCESS_DELAY_MS)
            }
        } catch (e: Throwable) {
            Log.w("LgNav", "schedule startup success mark failed", e)
        }
    }

    private fun syncJankStats(enabled: Boolean) {
        if (!enabled) {
            try {
                jankStats?.isTrackingEnabled = false
            } catch (e: Throwable) {
                Log.w("LgJank", "disable jankStats failed", e)
            }
            return
        }
        val existing = jankStats
        if (existing != null) {
            try {
                existing.isTrackingEnabled = true
            } catch (e: Throwable) {
                Log.w("LgJank", "enable jankStats failed", e)
            }
            return
        }
        try {
            val decor = window?.peekDecorView() ?: window?.decorView ?: return
            decor.post {
                if (isFinishing || isDestroyed || !LgJankTracker.enabled.value) return@post
                if (jankStats == null) {
                    try {
                        jankStats = LgJankTracker.attach(window)
                    } catch (e: Throwable) {
                        Log.w("LgJank", "attach jankStats failed", e)
                    }
                }
                try {
                    jankStats?.isTrackingEnabled = LgJankTracker.enabled.value
                } catch (e: Throwable) {
                    Log.w("LgJank", "toggle jankStats failed", e)
                }
            }
        } catch (e: Throwable) {
            Log.w("LgJank", "schedule jankStats attach failed", e)
        }
    }

    override fun onResume() {
        super.onResume()
        syncJankStats(LgJankTracker.enabled.value)
        val pending = pendingInstallApk
        if (pending != null && pending.exists() && packageManager.canRequestPackageInstalls()) {
            pendingInstallApk = null
            launchSystemInstaller(pending)
        }
    }

    override fun onPause() {
        super.onPause()
        syncJankStats(false)
    }

    override fun onDestroy() {
        try {
            jankStats?.isTrackingEnabled = false
        } catch (e: Throwable) {
            Log.w("LgJank", "release jankStats failed", e)
        }
        jankStats = null
        super.onDestroy()
    }

    private fun requestInstallApk(apkFile: File) {
        if (!apkFile.exists()) return
        if (!packageManager.canRequestPackageInstalls()) {
            pendingInstallApk = apkFile
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName"),
            )
            startActivity(intent)
            return
        }
        launchSystemInstaller(apkFile)
    }

    private fun launchSystemInstaller(apkFile: File) {
        val uri = FileProvider.getUriForFile(
            this,
            "${BuildConfig.APPLICATION_ID}.fileprovider",
            apkFile,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    companion object {
        const val EXTRA_BYPASS_SAFE_MODE = "bypass_safe_mode"
        private const val STARTUP_SUCCESS_DELAY_MS = 5_000L
    }
}

@Composable
private fun AppNavHost(
    app: LiuguangApp,
    onLaunchPlayer: (
        itemId: String,
        title: String,
        resumeTicks: Long,
        tapElapsedMs: Long,
        createRoom: Boolean,
        joinRoomCode: String?,
        initialPaused: Boolean,
        initialSpeed: Double,
        seriesId: String?,
    ) -> Unit,
    onInstallApk: (File) -> Unit,
) {
    val navController = rememberNavController()
    val startDestination = if (app.sessionStore.hasAnySavedServer()) "home" else "welcome"
    val activeServer by app.sessionStore.activeServerFlow.collectAsState()
    val showRoomsTab = GalleryFeatureGate.enableWatchParty(activeServer)
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in setOf("home", "rooms", "settings")

    LaunchedEffect(showRoomsTab, currentRoute) {
        if (!showRoomsTab && currentRoute == "rooms") {
            navController.navigate("home") {
                popUpTo("home") { inclusive = false }
                launchSingleTop = true
            }
        }
    }

    var homeScrollToTopTick by remember { mutableIntStateOf(0) }
    var roomsScrollToTopTick by remember { mutableIntStateOf(0) }
    var settingsScrollToTopTick by remember { mutableIntStateOf(0) }

    fun navigateTopTab(route: String) {
        // 0.4.7 仅在已处于当前 Tab 时再次点击才触发平滑返回顶部；从其他 Tab 切换过来不返回顶部
        if (currentRoute == route) {
            when (route) {
                "home" -> homeScrollToTopTick++
                "rooms" -> roomsScrollToTopTick++
                "settings" -> settingsScrollToTopTick++
            }
            return
        }
        navController.navigate(route) {
            popUpTo("home") {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateToDestination(dest: ItemDestination) {
        when (dest) {
            is ItemDestination.Detail -> navController.navigate("detail/${dest.itemId}")
            is ItemDestination.Series -> {
                val encoded = Uri.encode(dest.title)
                navController.navigate("series/${dest.seriesId}/$encoded")
            }
            is ItemDestination.ListView -> {
                val encoded = Uri.encode(dest.title)
                navController.navigate("category/${dest.parentId}/$encoded/${dest.listMode}")
            }
        }
    }

    val bannerState = com.liuguang.player.ui.components.lg.LocalLgBannerState.current
    val appScope = androidx.compose.runtime.rememberCoroutineScope()

    LaunchedEffect(Unit) {
        app.apiClient.onLine2FallbackToMain = {
            appScope.launch {
                bannerState?.show("已切回主线路", com.liuguang.player.ui.components.lg.LgBannerTone.Info)
                runCatching { app.apiClient.refreshGalleryLine2Entitlement(force = true) }
            }
        }
        runCatching { app.apiClient.refreshGalleryLine2Entitlement(force = false) }
    }

    val motionEnabled = rememberDecorativeMotionEnabled()
    val bottomBarItems = remember(showRoomsTab) {
        buildList {
            add(LgBottomBarItem("home", "首页", R.drawable.ic_lg_home_outline, R.drawable.ic_lg_home_filled))
            if (showRoomsTab) {
                add(LgBottomBarItem("rooms", "房间", R.drawable.ic_lg_rooms_outline, R.drawable.ic_lg_rooms_filled))
            }
            add(LgBottomBarItem("settings", "设置", R.drawable.ic_lg_settings_outline, R.drawable.ic_lg_settings_filled))
        }
    }

    val supportsBlur = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val layerBackdropState = if (supportsBlur) rememberLayerBackdrop() else null
    val canSwipeBack = currentRoute != null &&
        currentRoute !in setOf("home", "rooms", "settings", "welcome") &&
        navController.previousBackStackEntry != null

    androidx.compose.runtime.CompositionLocalProvider(
        LocalLgBackdrop provides null,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LgTheme.colors.bg),
        ) {
            NavHost(
                navController = navController,
                startDestination = startDestination,
                modifier = Modifier
                    .fillMaxSize()
                    .lgSwipeBack(
                        enabled = canSwipeBack,
                        routeKey = backStackEntry?.id,
                        onBack = { navController.popBackStack() },
                    )
                    .then(
                        if (layerBackdropState != null) {
                            Modifier.layerBackdrop(layerBackdropState)
                        } else {
                            Modifier
                        },
                    ),
                enterTransition = {
                if (!motionEnabled) {
                    EnterTransition.None
                } else {
                    val fromTop = initialState.destination.route in TOP_TAB_ROUTES
                    val toTop = targetState.destination.route in TOP_TAB_ROUTES
                    if (fromTop && toTop) {
                        fadeIn(animationSpec = LgMotion.fadeFast())
                    } else {
                        slideInHorizontally(animationSpec = LgMotion.springStandard<IntOffset>()) { it }
                    }
                }
            },
            exitTransition = {
                if (!motionEnabled) {
                    ExitTransition.None
                } else {
                    val fromTop = initialState.destination.route in TOP_TAB_ROUTES
                    val toTop = targetState.destination.route in TOP_TAB_ROUTES
                    if (fromTop && toTop) {
                        fadeOut(animationSpec = LgMotion.fadeFast())
                    } else {
                        slideOutHorizontally(animationSpec = LgMotion.springStandard<IntOffset>()) { -(it * 0.3f).toInt() } +
                            fadeOut(animationSpec = LgMotion.fadeFast(), targetAlpha = 0.9f)
                    }
                }
            },
            popEnterTransition = {
                if (!motionEnabled) {
                    EnterTransition.None
                } else {
                    slideInHorizontally(animationSpec = LgMotion.springStandard<IntOffset>()) { -(it * 0.3f).toInt() } +
                        fadeIn(animationSpec = LgMotion.fadeFast(), initialAlpha = 0.9f)
                }
            },
            popExitTransition = {
                if (!motionEnabled) {
                    ExitTransition.None
                } else {
                    slideOutHorizontally(animationSpec = LgMotion.springStandard<IntOffset>()) { it }
                }
            },
        ) {
            composable("welcome") {
                WelcomeScreen(
                    onGalleryLogin = { navController.navigate("login") },
                    onAddOtherServer = { navController.navigate("add_server") },
                    onEnterHome = {
                        navController.navigate("home") {
                            popUpTo("welcome") { inclusive = true }
                        }
                    },
                    okHttpClient = app.apiClient.okHttpClient,
                )
            }
            composable("login") {
                LoginScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onLoginSuccess = {
                        app.updateManager.checkForUpdate(manual = false)
                        navController.navigate("home") {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable("add_server") {
                AddServerScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onBack = { navController.popBackStack() },
                    onServerAdded = {
                        navController.navigate("home") {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                )
            }
            composable("manage_servers") {
                ServerManageScreen(
                    sessionStore = app.sessionStore,
                    homeCacheStore = app.homeCacheStore,
                    apiClient = app.apiClient,
                    onBack = { navController.popBackStack() },
                    onLoginGallery = { navController.navigate("login") },
                    onAddOtherServer = { navController.navigate("add_server") },
                )
            }
            composable("all_libraries") {
                AllLibrariesScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    homeCacheStore = app.homeCacheStore,
                    onBack = { navController.popBackStack() },
                    onOpenLibrary = { viewId, viewName, listMode ->
                        val encodedName = Uri.encode(viewName)
                        navController.navigate("category/$viewId/$encodedName/$listMode")
                    },
                )
            }
            composable("favorites") {
                FavoritesScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { item ->
                        app.itemPreviewCache.put(item, app.apiClient.activeServerId())
                        navigateToDestination(ItemNavigator.route(item))
                    },
                    onOpenPerson = { personId, personName, tag ->
                        val encodedName = Uri.encode(personName)
                        val encodedTag = Uri.encode(tag.orEmpty())
                        navController.navigate("person/$personId/$encodedName?tag=$encodedTag")
                    },
                )
            }
            composable(
                route = "person/{personId}/{personName}?tag={tag}",
                arguments = listOf(
                    navArgument("personId") { type = NavType.StringType },
                    navArgument("personName") { type = NavType.StringType },
                    navArgument("tag") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                val personId = entry.arguments?.getString("personId").orEmpty()
                val personName = Uri.decode(entry.arguments?.getString("personName").orEmpty())
                val tag = Uri.decode(entry.arguments?.getString("tag").orEmpty()).takeIf { it.isNotBlank() }
                PersonDetailScreen(
                    personId = personId,
                    personName = personName,
                    imageTag = tag,
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { item ->
                        app.itemPreviewCache.put(item, app.apiClient.activeServerId())
                        navigateToDestination(ItemNavigator.route(item))
                    },
                )
            }
            composable("home") {
                HomeScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    homeCacheStore = app.homeCacheStore,
                    pendingResumeRefreshAfterPlayback = app.pendingResumeRefreshAfterPlayback,
                    onOpenSearch = { navController.navigate("search") },
                    onOpenCategory = { viewId, viewName, listMode ->
                        val encodedName = Uri.encode(viewName)
                        navController.navigate("category/$viewId/$encodedName/$listMode")
                    },
                    onOpenAllLibraries = { navController.navigate("all_libraries") },
                    onOpenFavorites = { navController.navigate("favorites") },
                    onOpenItem = { item ->
                        app.itemPreviewCache.put(item, app.apiClient.activeServerId())
                        navigateToDestination(ItemNavigator.route(item))
                    },
                    onLoginGallery = { navController.navigate("login") },
                    onAddOtherServer = { navController.navigate("add_server") },
                    onManageServers = { navController.navigate("manage_servers") },
                    onAuthExpired = {
                        if (!app.sessionStore.hasAnySavedServer()) {
                            navController.navigate("login") {
                                popUpTo(0) { inclusive = true }
                            }
                        }
                    },
                    scrollToTopTrigger = homeScrollToTopTick,
                )
            }
            composable("rooms") {
                RoomsScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onJoinRoom = { roomCode, itemId, title, startTicks, initialPaused, initialSpeed, tapMs ->
                        onLaunchPlayer(
                            itemId,
                            title,
                            startTicks,
                            tapMs,
                            false,
                            roomCode,
                            initialPaused,
                            initialSpeed,
                            null,
                        )
                    },
                    onLogout = {
                        navController.navigate("login") {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                    scrollToTopTrigger = roomsScrollToTopTick,
                )
            }
            composable(
                route = "category/{viewId}/{viewName}/{listMode}",
                arguments = listOf(
                    navArgument("viewId") { type = NavType.StringType },
                    navArgument("viewName") { type = NavType.StringType },
                    navArgument("listMode") { type = NavType.StringType; defaultValue = CategoryListMode.MOVIES },
                ),
            ) { entry ->
                val viewId = Uri.decode(entry.arguments?.getString("viewId").orEmpty())
                val viewName = Uri.decode(entry.arguments?.getString("viewName").orEmpty())
                val listMode = entry.arguments?.getString("listMode").orEmpty().ifBlank { CategoryListMode.MOVIES }
                CategoryScreen(
                    viewId = viewId,
                    viewName = viewName,
                    listMode = listMode,
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onBack = { navController.popBackStack() },
                    onOpenItem = { item ->
                        app.itemPreviewCache.put(item, app.apiClient.activeServerId())
                        navigateToDestination(ItemNavigator.route(item))
                    },
                )
            }
            composable(
                route = "series/{seriesId}/{title}",
                arguments = listOf(
                    navArgument("seriesId") { type = NavType.StringType },
                    navArgument("title") { type = NavType.StringType },
                ),
            ) { entry ->
                val seriesId = entry.arguments?.getString("seriesId").orEmpty()
                val title = Uri.decode(entry.arguments?.getString("title").orEmpty())
                SeriesScreen(
                    seriesId = seriesId,
                    initialTitle = title,
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    playbackPrewarmer = app.playbackPrewarmer,
                    detailMemoryCache = app.detailMemoryCache,
                    seriesEpisodesMemoryCache = app.seriesEpisodesMemoryCache,
                    itemPreviewCache = app.itemPreviewCache,
                    onBack = { navController.popBackStack() },
                    onPlayEpisode = { ep ->
                        app.itemPreviewCache.put(ep, app.apiClient.activeServerId())
                        onLaunchPlayer(
                            ep.id,
                            ep.name,
                            ep.userData?.playbackPositionTicks ?: 0L,
                            SystemClock.elapsedRealtime(),
                            false,
                            null,
                            false,
                            1.0,
                            ep.seriesId?.takeIf { it.isNotBlank() } ?: seriesId,
                        )
                    },
                    onOpenEpisodeDetail = { ep ->
                        app.itemPreviewCache.put(ep, app.apiClient.activeServerId())
                        navController.navigate("detail/${ep.id}")
                    },
                    onOpenPerson = { personId, personName, imageTag ->
                        val encodedName = Uri.encode(personName)
                        val encodedTag = Uri.encode(imageTag.orEmpty())
                        navController.navigate("person/$personId/$encodedName?tag=$encodedTag")
                    },
                    onOpenSimilarItem = { sim ->
                        app.itemPreviewCache.put(sim, app.apiClient.activeServerId())
                        navigateToDestination(ItemNavigator.route(sim))
                    },
                    onOpenGenre = { genre ->
                        navController.navigate("category/${Uri.encode(genre)}/${Uri.encode(genre)}?mode=${CategoryListMode.GENRE}")
                    },
                    onOpenStudio = { studio ->
                        navController.navigate("category/${Uri.encode(studio)}/${Uri.encode(studio)}?mode=${CategoryListMode.STUDIO}")
                    },
                )
            }
            composable("search") {
                SearchScreen(
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    onBack = { navController.popBackStack() },
                    onOpenHint = { hint ->
                        app.itemPreviewCache.putHint(hint, app.apiClient.activeServerId())
                        navigateToDestination(ItemNavigator.route(hint))
                    },
                    onOpenHintFromServer = { serverId, hint ->
                        if (serverId != app.sessionStore.getActiveServer()?.id) {
                            app.sessionStore.setActiveServer(serverId)
                        }
                        app.itemPreviewCache.putHint(hint, serverId)
                        navigateToDestination(ItemNavigator.route(hint))
                    },
                )
            }
            composable("settings") {
                SettingsScreen(
                    onLoginGallery = { navController.navigate("login") },
                    sessionStore = app.sessionStore,
                    requestCounter = app.requestCounter,
                    homeCacheStore = app.homeCacheStore,
                    resumeByteCache = app.resumeByteCache,
                    updateManager = app.updateManager,
                    recreateCount = app.mainActivityRecreateCount.get(),
                    onManageServers = { navController.navigate("manage_servers") },
                    onAddOtherServer = { navController.navigate("add_server") },
                    onOpenSearch = { navController.navigate("search") },
                    onBack = null,
                    scrollToTopTrigger = settingsScrollToTopTick,
                )
            }
            composable(
                route = "detail/{itemId}",
                arguments = listOf(navArgument("itemId") { type = NavType.StringType }),
            ) { entry ->
                val itemId = entry.arguments?.getString("itemId").orEmpty()
                DetailScreen(
                    itemId = itemId,
                    apiClient = app.apiClient,
                    sessionStore = app.sessionStore,
                    playbackPrewarmer = app.playbackPrewarmer,
                    detailMemoryCache = app.detailMemoryCache,
                    itemPreviewCache = app.itemPreviewCache,
                    seriesEpisodesMemoryCache = app.seriesEpisodesMemoryCache,
                    onBack = { navController.popBackStack() },
                    onPlay = { id, title, ticks, tapMs ->
                        onLaunchPlayer(id, title, ticks, tapMs, false, null, false, 1.0, null)
                    },
                    onWatchTogether = { id, title, ticks, tapMs ->
                        onLaunchPlayer(id, title, ticks, tapMs, true, null, false, 1.0, null)
                    },
                    onOpenNextEpisode = { nextEp ->
                        app.itemPreviewCache.put(nextEp, app.apiClient.activeServerId())
                        navController.navigate("detail/${nextEp.id}")
                    },
                    onOpenPerson = { personId, personName, tag ->
                        val encodedName = Uri.encode(personName)
                        val encodedTag = Uri.encode(tag.orEmpty())
                        navController.navigate("person/$personId/$encodedName?tag=$encodedTag")
                    },
                    onOpenSimilarItem = { sim ->
                        app.itemPreviewCache.put(sim, app.apiClient.activeServerId())
                        navigateToDestination(ItemNavigator.route(sim))
                    },
                    onOpenGenre = { genreName ->
                        val encoded = Uri.encode(genreName)
                        navController.navigate("category/$encoded/$encoded/${CategoryListMode.GENRE}")
                    },
                    onOpenStudio = { studioName ->
                        val encoded = Uri.encode(studioName)
                        navController.navigate("category/$encoded/$encoded/${CategoryListMode.STUDIO}")
                    },
                    onOpenDirector = { personId, directorName ->
                        val encodedId = Uri.encode(personId)
                        val encodedName = Uri.encode(directorName)
                        navController.navigate("category/$encodedId/$encodedName/${CategoryListMode.PERSON_MOVIES}")
                    },
                )
            }
        }

            if (showBottomBar) {
                androidx.compose.runtime.CompositionLocalProvider(LocalLgBackdrop provides layerBackdropState) {
                    LgBottomBar(
                        items = bottomBarItems,
                        selectedId = currentRoute ?: "home",
                        onSelect = { item -> navigateTopTab(item.id) },
                        warmTint = currentRoute == "settings",
                        collapsed = false,
                        onSearchClick = { navController.navigate("search") },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }

    UpdateDialogHost(
        updateManager = app.updateManager,
        onInstallApk = onInstallApk,
    )
}

@Composable
private fun UpdateDialogHost(
    updateManager: AppUpdateManager,
    onInstallApk: (File) -> Unit,
) {
    val uiState by updateManager.state.collectAsState()
    val isPlaying by updateManager.isPlayingVideo.collectAsState()

    val hasDialogState = uiState is UpdateUiState.Available ||
        uiState is UpdateUiState.Downloading ||
        uiState is UpdateUiState.ReadyToInstall ||
        uiState is UpdateUiState.Error

    if (!AppUpdatePolicy.shouldShowUpdateDialog(hasDialogState, isPlaying)) return

    val colors = LgTheme.colors
    when (val s = uiState) {
        is UpdateUiState.Available -> {
            LgGlassDialog(
                title = "发现新版本 ${s.manifest.versionName}",
                onDismissRequest = { if (!s.forceUpdate) updateManager.dismissIfOptional() },
                confirmText = "更新",
                onConfirm = { updateManager.startDownload(s.manifest, s.forceUpdate) },
                dismissText = if (!s.forceUpdate) "以后再说" else null,
                onDismissButton = { updateManager.dismissIfOptional() },
            ) {
                Text(
                    text = s.manifest.notes.ifBlank { "建议更新到最新版本以获得更好的播放体验。" },
                    style = LgTheme.type.callout,
                    color = colors.label2,
                )
                if (s.manifest.size > 0L) {
                    Spacer(modifier = Modifier.height(LgSpacing.s8))
                    Text(
                        text = "安装包大小：${String.format(Locale.US, "%.1f MB", s.manifest.size / (1024.0 * 1024.0))}",
                        style = LgTheme.type.footnote,
                        color = colors.label2,
                    )
                }
            }
        }

        is UpdateUiState.Downloading -> {
            val progress = if (s.totalBytes > 0L) {
                (s.downloadedBytes.toFloat() / s.totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            val pct = (progress * 100f).toInt()
            LgGlassDialog(
                title = "正在下载 ${s.manifest.versionName}",
                onDismissRequest = { },
                confirmText = "下载中...",
                onConfirm = { },
                confirmEnabled = false,
                dismissText = if (!s.forceUpdate) "取消" else null,
                onDismissButton = { updateManager.dismissIfOptional() },
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.tint,
                    trackColor = colors.fill,
                )
                Spacer(modifier = Modifier.height(LgSpacing.s8))
                val dlMb = s.downloadedBytes / (1024.0 * 1024.0)
                val totMb = s.totalBytes / (1024.0 * 1024.0)
                Text(
                    text = if (s.totalBytes > 0L) {
                        String.format(Locale.US, "%.1f MB / %.1f MB (%d%%)", dlMb, totMb, pct)
                    } else {
                        String.format(Locale.US, "已下载 %.1f MB", dlMb)
                    },
                    style = LgTheme.type.footnote,
                    color = colors.label2,
                )
            }
        }

        is UpdateUiState.ReadyToInstall -> {
            LaunchedEffect(s.apkFile.absolutePath) {
                onInstallApk(s.apkFile)
            }
            LgGlassDialog(
                title = "更新包已就绪",
                onDismissRequest = { if (!s.forceUpdate) updateManager.dismissIfOptional() },
                confirmText = "安装",
                onConfirm = { onInstallApk(s.apkFile) },
                dismissText = if (!s.forceUpdate) "以后再说" else null,
                onDismissButton = { updateManager.dismissIfOptional() },
            ) {
                Text(
                    text = "已通过完整性与签名校验，点击“安装”完成升级到 ${s.manifest.versionName}。",
                    style = LgTheme.type.callout,
                    color = colors.label2,
                )
            }
        }

        is UpdateUiState.Error -> {
            LgGlassDialog(
                title = "更新提示",
                onDismissRequest = { if (!s.forceUpdate) updateManager.dismissIfOptional() },
                confirmText = if (s.manifest != null) "重试" else "知道了",
                onConfirm = {
                    if (s.manifest != null) {
                        updateManager.startDownload(s.manifest, s.forceUpdate)
                    } else {
                        updateManager.dismissIfOptional()
                    }
                },
                dismissText = if (!s.forceUpdate && s.manifest != null) "以后再说" else null,
                onDismissButton = { updateManager.dismissIfOptional() },
            ) {
                Text(s.message, style = LgTheme.type.callout, color = colors.label2)
            }
        }

        else -> Unit
    }
}
