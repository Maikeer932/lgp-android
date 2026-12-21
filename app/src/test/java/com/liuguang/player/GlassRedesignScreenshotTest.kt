package com.liuguang.player

import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.liuguang.player.data.CardLayoutPolicy
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.player.watchparty.ChatDisplayMessage
import com.liuguang.player.player.watchparty.RoomMember
import com.liuguang.player.player.watchparty.WatchRoomSnapshot
import com.liuguang.player.ui.category.CategoryGridPreviewContent
import com.liuguang.player.ui.category.CategoryPosterCardUi
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgBottomBar
import com.liuguang.player.ui.components.lg.LgBottomBarItem
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgGlassApi31SheetBackdrop
import com.liuguang.player.ui.components.lg.LgGlassBlurClippedKey
import com.liuguang.player.ui.components.lg.LgGlassDialogCard
import com.liuguang.player.ui.components.lg.LgGlassFallbackSheetFill
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.detail.DetailCastUi
import com.liuguang.player.ui.detail.DetailInfoTablePolicy
import com.liuguang.player.ui.detail.DetailPersonLinkUi
import com.liuguang.player.ui.detail.DetailPhotoViewerContent
import com.liuguang.player.ui.detail.DetailScreenContent
import com.liuguang.player.ui.detail.DetailSimilarUi
import com.liuguang.player.ui.detail.DetailStillUi
import com.liuguang.player.ui.detail.DetailStillsPolicy
import com.liuguang.player.ui.home.AllLibrariesScreenContent
import com.liuguang.player.ui.home.FavoriteCardUi
import com.liuguang.player.ui.home.FavoritesScreenContent
import com.liuguang.player.ui.home.HomeCategoryRowUi
import com.liuguang.player.ui.home.HomeLibraryCardUi
import com.liuguang.player.ui.home.HomePosterCardUi
import com.liuguang.player.ui.home.HomeResumeCardUi
import com.liuguang.player.ui.home.HomeScreenContent
import com.liuguang.player.ui.login.LoginScreenContent
import com.liuguang.player.ui.player.PlayerGlassControlsOverlay
import com.liuguang.player.ui.player.PlayerTrackGlassSheetContent
import com.liuguang.player.ui.player.PlayerTrackOptionUi
import com.liuguang.player.ui.player.WatchPartyChatPanel
import com.liuguang.player.ui.player.WatchPartyTopPill
import com.liuguang.player.ui.search.SearchResultCardUi
import com.liuguang.player.ui.search.SearchScreenContent
import com.liuguang.player.ui.series.SeriesEpisodeCellUi
import com.liuguang.player.ui.series.SeriesScreenContent
import com.liuguang.player.ui.server.ServerSheetItemUi
import com.liuguang.player.ui.server.ServerSwitchSheetContent
import com.liuguang.player.ui.settings.RouteOptionUi
import com.liuguang.player.ui.settings.RoutePickerSheetContent
import com.liuguang.player.ui.settings.SettingsScreenContent
import com.liuguang.player.ui.theme.LgColors
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.welcome.WelcomeScreenContent
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * LGplayer 0.2.1.4 双 SDK（API 29 + API 34）全界面 Roborazzi 截图测试（390x844dp，假数据不联网）。
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [29, 34], qualifiers = "w390dp-h844dp-xxhdpi", application = LiuguangApp::class)
class GlassRedesignScreenshotTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val recordOptions = RoborazziOptions(
        taskType = RoborazziTaskType.Record,
    )

    private fun apiSuffix(): String = "api${Build.VERSION.SDK_INT}"

    private fun captureScreen(
        baseName: String,
        enableBackdropOnApi31Plus: Boolean = true,
        afterRender: (() -> Unit)? = null,
        content: @Composable () -> Unit,
    ) {
        val outDir = File("build/outputs/roborazzi").apply { mkdirs() }
        val outFile = File(outDir, "${baseName}_${apiSuffix()}.png")
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            controller.get().setContent {
                LgTheme {
                    val backdrop = if (enableBackdropOnApi31Plus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        rememberLayerBackdrop()
                    } else null
                    // 关键：layerBackdrop 必须挂在与前景内容平级的背景层上，绝不能做 drawBackdrop 的祖先（否则递归绘制）
                    Box(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(LgTheme.colors.bg)
                                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier),
                        )
                        CompositionLocalProvider(LocalLgBackdrop provides backdrop) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                content()
                            }
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            afterRender?.invoke()
            composeRule.onRoot().captureRoboImage(
                filePath = outFile.path,
                roborazziOptions = recordOptions,
            )
            assertTrue("Expected screenshot ${outFile.path}", outFile.exists() && outFile.length() > 0L)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun sampleResume() = listOf(
        HomeResumeCardUi("r1", "海边来信", "流光剧情", "剩余 38 分钟", 0.62f, placeholderColor = LgColors.toneNavy),
        HomeResumeCardUi("r2", "示例番剧 第 5 集", "流光里番", "剩余 18 分钟", 0.35f, placeholderColor = LgColors.toneIris),
    )

    private fun sampleLibraries() = listOf(
        HomeLibraryCardUi("l1", "流光剧情", "movies", placeholderColor = LgColors.toneSlate),
        HomeLibraryCardUi("l2", "流光剧情 4K", "movies", placeholderColor = LgColors.toneUmber),
        HomeLibraryCardUi("l3", "女优馆", "boxsets", placeholderColor = LgColors.tonePlum),
        HomeLibraryCardUi("l4", "流光里番", "tvshows", placeholderColor = LgColors.tonePine),
    )

    private fun sampleRows() = listOf(
        HomeCategoryRowUi(
            viewId = "l1",
            viewName = "流光剧情",
            items = listOf(
                HomePosterCardUi("p1", "城市夜色", "2024", "4K", placeholderColor = LgColors.toneCharcoal),
                HomePosterCardUi("p2", "午后的车站", "2023", null, placeholderColor = LgColors.toneTeal),
                HomePosterCardUi("p3", "雨季", "2024", "中字", placeholderColor = LgColors.toneBronze),
                HomePosterCardUi("p4", "旧照片", "2022", null, placeholderColor = LgColors.toneSteel),
            ),
        ),
    )

    private fun sampleStillsFromTwenty(): List<DetailStillUi> {
        val twentyTags = (0 until 20).map { "tag_$it" }
        val entries = DetailStillsPolicy.extractStillEntries(twentyTags)
        assertEquals(7, entries.size)
        val palette = LgColors.placeholderTones
        return entries.mapIndexed { idx, e ->
            DetailStillUi(
                index = e.index,
                thumbUrl = null,
                fullUrl = null,
                placeholderColor = palette[idx % palette.size],
            )
        }
    }

    private val galleryTabs = listOf(
        LgBottomBarItem("home", "首页", R.drawable.ic_lg_home_outline, R.drawable.ic_lg_home_filled),
        LgBottomBarItem("rooms", "房间", R.drawable.ic_lg_rooms_outline, R.drawable.ic_lg_rooms_filled),
        LgBottomBarItem("settings", "设置", R.drawable.ic_lg_settings_outline, R.drawable.ic_lg_settings_filled),
    )

    @Test
    fun capture01Welcome() = captureScreen("01_welcome") {
        WelcomeScreenContent(onGalleryLogin = {}, onAddOtherServer = {}, onEnterHome = {})
    }

    @Test
    fun capture01bLogin() = captureScreen("01b_login") {
        LoginScreenContent(username = "member01", password = "", onBack = {})
    }

    @Test
    fun capture02HomeGallery() = captureScreen("02_home_gallery") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.HOME)
            HomeScreenContent(
                serverName = "流光画廊",
                serverInitial = "流",
                serverAvatarColor = LgColors.Dark.galleryAvatar,
                resumeItems = sampleResume(),
                libraries = sampleLibraries(),
                categoryRows = sampleRows(),
            )
            LgBottomBar(
                items = galleryTabs,
                selectedId = "home",
                onSelect = {},
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    private fun sampleDetailInfoTable() = DetailInfoTablePolicy.build(
        releaseDate = "2024-06-15",
        duration = "1 小时 52 分钟",
        code = "SSIS-888",
        rating = "8.8",
        resolution = "4K",
        codec = "HEVC",
        audio = "日语 · AAC 5.1",
        subtitle = "简体中文",
        container = "MKV",
        bitrate = "23.4 Mbps",
        genres = listOf("剧情", "恋爱", "单体作品"),
        studios = listOf("流光影业"),
        directors = listOf(DetailPersonLinkUi("dir1", "キョウセイ")),
        originalTitle = "海辺からの手紙",
        displayTitle = "海边来信",
        rawTitle = "SSIS-888 海边来信",
    )

    private fun sampleDetailCast() = listOf(
        DetailCastUi(name = "キョウセイ", placeholderColor = LgColors.toneNavy, role = "导演", isDirector = true, id = "dir1"),
        DetailCastUi(name = "星野遥", placeholderColor = LgColors.toneIris, role = "演员", isDirector = false, id = "a1"),
        DetailCastUi(name = "森下凛", placeholderColor = LgColors.tonePine, role = "演员", isDirector = false, id = "a2"),
        DetailCastUi(name = "白石枫", placeholderColor = LgColors.toneBronze, role = "演员", isDirector = false, id = "a3"),
    )

    private fun sampleDetailSimilar() = listOf(
        DetailSimilarUi("s1", "午后的车站", year = "2023", rating = "8.4", placeholderColor = LgColors.toneTeal),
        DetailSimilarUi("s2", "旧照片", year = "2022", rating = "8.1", placeholderColor = LgColors.toneSteel),
        DetailSimilarUi("s3", "雨季来信", year = "2024", rating = "8.6", placeholderColor = LgColors.tonePlum),
    )

    @Test
    fun capture03DetailHero() = captureScreen("03_detail_hero") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.DETAIL)
            DetailScreenContent(
                title = "海边来信",
                logoFallbackPreview = { compact ->
                    Text(
                        text = "海 边 来 信",
                        style = if (compact) LgTheme.type.headline else LgTheme.type.displayMedium,
                        color = Color.White,
                    )
                },
                code = "SSIS-888",
                date = "2024-06-15",
                genres = listOf("剧情", "恋爱", "单体作品"),
                duration = "1 小时 52 分钟",
                communityRating = 8.8,
                playButtonText = "播放  00:24:59",
                progressFraction = 0.36f,
                canPlay = true,
                showWatchTogether = true,
                isFavorite = true,
                overview = "海边小镇的一封旧信牵出跨越十年的约定，夏末潮汐声里重逢的两人重新翻开尘封日记。",
                stills = sampleStillsFromTwenty(),
                cast = sampleDetailCast(),
                infoTable = sampleDetailInfoTable(),
                similarItems = sampleDetailSimilar(),
            )
        }
    }

    @Test
    fun capture03DetailHeroNoLogo() = captureScreen(
        baseName = "03_detail_hero_nologo",
        afterRender = {
            val codeMatches = composeRule.onAllNodesWithText("SSIS-888", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes()
            assertTrue("Expected SSIS-888 pill to be visible", codeMatches.isNotEmpty())
            val titleMatches = composeRule.onAllNodesWithText("海边来信", substring = false, useUnmergedTree = true)
                .fetchSemanticsNodes()
            assertTrue("Expected stripped title '海边来信'", titleMatches.isNotEmpty())
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.DETAIL)
            DetailScreenContent(
                title = "海边来信",
                code = "SSIS-888",
                date = "2024-06-15",
                genres = listOf("剧情", "恋爱", "单体作品"),
                duration = "1 小时 52 分钟",
                communityRating = 8.8,
                playButtonText = "播放  00:24:59",
                progressFraction = 0.36f,
                canPlay = true,
                showWatchTogether = true,
                isFavorite = true,
                overview = "海边小镇的一封旧信牵出跨越十年的约定，夏末潮汐声里重逢的两人重新翻开尘封日记。",
                stills = sampleStillsFromTwenty(),
                cast = sampleDetailCast(),
                infoTable = sampleDetailInfoTable(),
                similarItems = sampleDetailSimilar(),
            )
        }
    }

    @Test
    fun capture03DetailMid() = captureScreen("03_detail_mid") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.DETAIL)
            DetailScreenContent(
                title = "海边来信",
                code = "SSIS-888",
                date = "2024-06-15",
                genres = listOf("剧情", "恋爱"),
                duration = "1 小时 52 分钟",
                communityRating = 8.8,
                playButtonText = "播放  00:24:59",
                progressFraction = 0.36f,
                canPlay = true,
                showWatchTogether = true,
                isFavorite = true,
                overview = "海边小镇的一封旧信牵出跨越十年的约定，夏末潮汐声里重逢的两人重新翻开尘封日记，在老车站与灯塔之间找回失落的记忆与温度。",
                stills = sampleStillsFromTwenty(),
                cast = sampleDetailCast(),
                infoTable = sampleDetailInfoTable(),
                similarItems = sampleDetailSimilar(),
                forceScrolledHeader = true,
                initialFirstVisibleItemIndex = 2,
            )
        }
    }

    @Test
    fun capture03DetailInfo() = captureScreen("03_detail_info") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.DETAIL)
            DetailScreenContent(
                title = "海边来信",
                code = "SSIS-888",
                date = "2024-06-15",
                genres = listOf("剧情", "恋爱"),
                duration = "1 小时 52 分钟",
                communityRating = 8.8,
                playButtonText = "播放  00:24:59",
                progressFraction = 0.36f,
                canPlay = true,
                showWatchTogether = true,
                isFavorite = true,
                overview = "海边小镇的一封旧信牵出跨越十年的约定。",
                stills = sampleStillsFromTwenty(),
                cast = sampleDetailCast(),
                infoTable = sampleDetailInfoTable(),
                similarItems = sampleDetailSimilar(),
                forceScrolledHeader = true,
                initialFirstVisibleItemIndex = 5,
            )
        }
    }

    @Test
    fun capture03DetailScrolled() = captureScreen("03_detail_scrolled") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.DETAIL)
            DetailScreenContent(
                title = "海边来信",
                logoFallbackPreview = { compact ->
                    Text(
                        text = "海 边 来 信",
                        style = if (compact) LgTheme.type.headline else LgTheme.type.displayMedium,
                        color = Color.White,
                    )
                },
                code = "SSIS-888",
                date = "2024-06-15",
                genres = listOf("剧情", "恋爱"),
                duration = "1 小时 52 分钟",
                communityRating = 8.8,
                playButtonText = "播放  00:24:59",
                progressFraction = 0.36f,
                canPlay = true,
                showWatchTogether = true,
                isFavorite = true,
                overview = "海边小镇的一封旧信牵出跨越十年的约定。",
                cast = sampleDetailCast(),
                stills = sampleStillsFromTwenty(),
                infoTable = sampleDetailInfoTable(),
                similarItems = sampleDetailSimilar(),
                forceScrolledHeader = true,
                initialFirstVisibleItemIndex = 3,
            )
        }
    }

    @Test
    fun capture03bDetailMinimal() = captureScreen("03b_detail_minimal") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.DETAIL)
            DetailScreenContent(
                title = "极简影片示例",
                date = "2024",
                duration = "48 分钟",
                playButtonText = "播放",
                canPlay = true,
                showWatchTogether = false,
                overview = "",
            )
        }
    }

    @Test
    fun capture04Series() = captureScreen("04_series") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.SERIES)
            SeriesScreenContent(
                title = "示例番剧",
                metaLine = "2024 · 共 12 集",
                primaryTitle = "继续播放 第 5 集",
                primarySubtitle = "剩余 18 分钟",
                overview = "雨夜电车与跨越时空的夏末物语。",
                seasons = listOf(1 to "第 1 季", 2 to "第 2 季"),
                selectedSeason = 1,
                episodes = (1..8).map { idx ->
                    SeriesEpisodeCellUi(
                        id = "ep$idx",
                        numberText = idx.toString(),
                        isCurrent = idx == 5,
                        isWatched = idx < 5,
                        progressFraction = if (idx == 5) 0.45f else 0f,
                    )
                },
            )
        }
    }

    @Test
    fun capture05ServerSheet() = captureScreen("05_server_sheet") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.HOME)
            HomeScreenContent(
                serverName = "流光画廊",
                serverInitial = "流",
                serverAvatarColor = LgColors.Dark.galleryAvatar,
                resumeItems = sampleResume(),
                libraries = sampleLibraries(),
                categoryRows = sampleRows(),
            )
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .lgGlassSurface(
                        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                        fillColor = LgTheme.colors.glassSheetBg,
                        borderColor = Color.White.copy(alpha = 0.18f),
                        topHighlightColor = Color.White.copy(alpha = 0.12f),
                        backdrop = LocalLgBackdrop.current,
                        fallbackFillColor = LgGlassFallbackSheetFill,
                        api31BackdropColor = LgGlassApi31SheetBackdrop,
                    ),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(LgColors.sheetHandleColor),
                    )
                }
                ServerSwitchSheetContent(
                    servers = listOf(
                        ServerSheetItemUi("gallery", "流光画廊", "8分钟前 · 电影 12,846 部 · 剧集 2,391 部", "流", LgColors.Dark.galleryAvatar, true),
                        ServerSheetItemUi("other", "家庭影音服", "2小时前 · 电影 3,420 部 · 剧集 518 部", "E", LgColors.Dark.otherServerAvatar, false),
                    ),
                    hasGallery = true,
                    onSelectServer = {},
                    onManageServers = {},
                    onAddOtherServer = {},
                )
            }
        }
    }

    @Test
    fun capture06SettingsAndVerifyHazeClipping() = captureScreen(
        baseName = "06_settings",
        afterRender = {
            val blurredNodes = composeRule.onAllNodes(
                SemanticsMatcher.expectValue(LgGlassBlurClippedKey, true),
                useUnmergedTree = true,
            ).fetchSemanticsNodes()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                assertTrue("Expected 1..8 backdrop nodes on API 31+, got ${blurredNodes.size}", blurredNodes.size in 1..8)
            } else {
                assertEquals(0, blurredNodes.size)
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.SETTINGS)
            SettingsScreenContent(
                versionName = BuildConfig.VERSION_NAME,
                serverStatusLine = "8分钟前 · 电影 12,846 部 · 剧集 2,391 部",
                serverCountText = "2 台",
                serverOnline = true,
                routeSummaryText = "主线路 · 42 ms",
                cacheSummaryText = "155 MB",
                updateSummaryText = "已是最新",
            )
            LgBottomBar(
                items = galleryTabs,
                selectedId = "settings",
                onSelect = {},
                warmTint = true,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    @Test
    fun capture07AllLibraries() = captureScreen("07_all_libraries") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.HOME)
            AllLibrariesScreenContent(libraries = sampleLibraries())
        }
    }

    @Test
    fun capture09Search() = captureScreen("09_search") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.HOME)
            SearchScreenContent(
                query = "海边",
                recentSearches = listOf("海边", "剧情", "4K"),
                results = listOf(
                    SearchResultCardUi("s1", "海边来信", "2024", null),
                    SearchResultCardUi("s2", "午后的车站", "2023", null),
                ),
            )
        }
    }

    @Test
    fun capture10Favorites() = captureScreen("10_favorites") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.HOME)
            FavoritesScreenContent(
                selectedTab = 0,
                mediaItems = listOf(
                    FavoriteCardUi(id = "f1", title = "海边来信", year = "2024"),
                    FavoriteCardUi(id = "f2", title = "城市夜色", year = "2024"),
                ),
            )
        }
    }

    @Test
    fun capture14LinesLine2() = captureScreen("14_lines_line2") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.SETTINGS)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .lgGlassSurface(
                        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                        fillColor = LgTheme.colors.glassSheetBg,
                        borderColor = Color.White.copy(alpha = 0.18f),
                        topHighlightColor = Color.White.copy(alpha = 0.12f),
                        backdrop = LocalLgBackdrop.current,
                        fallbackFillColor = LgGlassFallbackSheetFill,
                        api31BackdropColor = LgGlassApi31SheetBackdrop,
                    ),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(LgColors.sheetHandleColor),
                    )
                }
                Text(
                    text = "线路",
                    style = LgTheme.type.title3,
                    color = LgTheme.colors.label,
                    modifier = Modifier.padding(horizontal = LgSpacing.pageHorizontal, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))
                RoutePickerSheetContent(
                    isGallery = true,
                    autoSelected = false,
                    routes = listOf(
                        RouteOptionUi(0, "主线路", "42 ms", isSelected = true),
                        RouteOptionUi(1, "白线", "28 ms", isSelected = false),
                    ),
                )
            }
        }
    }

    @Test
    fun capture14bLinesMainOnly() = captureScreen("14b_lines_main_only") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.SETTINGS)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .lgGlassSurface(
                        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                        fillColor = LgTheme.colors.glassSheetBg,
                        borderColor = Color.White.copy(alpha = 0.18f),
                        topHighlightColor = Color.White.copy(alpha = 0.12f),
                        backdrop = LocalLgBackdrop.current,
                        fallbackFillColor = LgGlassFallbackSheetFill,
                        api31BackdropColor = LgGlassApi31SheetBackdrop,
                    ),
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 36.dp, height = 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(LgColors.sheetHandleColor),
                    )
                }
                Text(
                    text = "线路",
                    style = LgTheme.type.title3,
                    color = LgTheme.colors.label,
                    modifier = Modifier.padding(horizontal = LgSpacing.pageHorizontal, vertical = 4.dp),
                )
                Spacer(modifier = Modifier.height(6.dp))
                RoutePickerSheetContent(
                    isGallery = true,
                    autoSelected = false,
                    routes = listOf(RouteOptionUi(0, "主线路", "42 ms", isSelected = true)),
                )
            }
        }
    }

    @Test
    fun capture15GenreList() = captureScreen("15_genre_list") {
        CategoryGridPreviewContent(
            title = "剧情",
            items = listOf(
                CategoryPosterCardUi("g1", "海边来信"),
                CategoryPosterCardUi("g2", "城市夜色"),
                CategoryPosterCardUi("g3", "午后的车站"),
                CategoryPosterCardUi("g4", "雨季"),
                CategoryPosterCardUi("g5", "旧照片"),
                CategoryPosterCardUi("g6", "夏末"),
            ),
        )
    }

    @Test
    fun capture16PhotoViewer() = captureScreen("16_photo_viewer", enableBackdropOnApi31Plus = false) {
        DetailPhotoViewerContent(stills = sampleStillsFromTwenty(), initialIndex = 2)
    }

    @Test
    fun capture17HomeLandscapeRow() {
        val landscapeItems = listOf(
            EmbyItem(id = "h1", name = "横版作品 A", primaryImageAspectRatio = 1.78),
            EmbyItem(id = "h2", name = "横版作品 B", primaryImageAspectRatio = 1.78),
            EmbyItem(id = "h3", name = "横版作品 C", primaryImageAspectRatio = 1.78),
        )
        val portraitItems = listOf(
            EmbyItem(id = "v1", name = "竖版作品 A", primaryImageAspectRatio = 0.67),
            EmbyItem(id = "v2", name = "竖版作品 B", primaryImageAspectRatio = 0.67),
            EmbyItem(id = "v3", name = "竖版作品 C", primaryImageAspectRatio = 0.67),
        )
        assertTrue(CardLayoutPolicy.shouldUseLandscape(landscapeItems))
        assertFalse(CardLayoutPolicy.shouldUseLandscape(portraitItems))

        captureScreen("17_home_landscape_row") {
            Box(modifier = Modifier.fillMaxSize()) {
                LgAmbientBackdrop(preset = LgAmbientPreset.HOME)
                HomeScreenContent(
                    serverName = "流光画廊",
                    serverInitial = "流",
                    serverAvatarColor = LgColors.Dark.galleryAvatar,
                    resumeItems = emptyList(),
                    libraries = emptyList(),
                    categoryRows = listOf(
                        HomeCategoryRowUi(
                            viewId = "land",
                            viewName = "流光横版",
                            isLandscape = CardLayoutPolicy.shouldUseLandscape(landscapeItems),
                            items = landscapeItems.map {
                                HomePosterCardUi(it.id, it.name, "2024", "4K", placeholderColor = LgColors.toneNavy)
                            },
                        ),
                        HomeCategoryRowUi(
                            viewId = "port",
                            viewName = "流光竖版",
                            isLandscape = CardLayoutPolicy.shouldUseLandscape(portraitItems),
                            items = portraitItems.map {
                                HomePosterCardUi(it.id, it.name, "2024", null, placeholderColor = LgColors.toneIris)
                            },
                        ),
                    ),
                )
            }
        }
    }

    @Test
    fun capture18PlayerControls() = captureScreen(
        "18_player_controls",
        enableBackdropOnApi31Plus = false,
        afterRender = { composeRule.onNodeWithContentDescription("切换横屏").assertIsDisplayed() },
    ) {
        Box(modifier = Modifier.fillMaxSize().background(LgColors.toneNavy)) {
            PlayerGlassControlsOverlay(
                title = "海边来信",
                isPlaying = true,
                positionSec = 1425f,
                durationSec = 3600f,
                bufferedSec = 1980f,
                isSeeking = true,
                showEpisodesButton = true,
            )
        }
    }

    @Test
    fun capture18bPlayerAspectToast() = captureScreen("18b_player_aspect_toast", enableBackdropOnApi31Plus = false) {
        Box(modifier = Modifier.fillMaxSize().background(LgColors.toneNavy)) {
            PlayerGlassControlsOverlay(
                title = "海边来信",
                isPlaying = true,
                positionSec = 1425f,
                durationSec = 3600f,
                bufferedSec = 1980f,
                aspectToastLabel = "填满屏幕",
            )
        }
    }

    @Test
    fun capture19PlayerSubtitleSheet() = captureScreen("19_player_subtitle_sheet", enableBackdropOnApi31Plus = false) {
        Box(modifier = Modifier.fillMaxSize().background(LgColors.toneNavy)) {
            PlayerTrackGlassSheetContent(
                title = "选择字幕",
                options = listOf(
                    PlayerTrackOptionUi(-1, "关闭字幕", selected = false),
                    PlayerTrackOptionUi(1, "简体中文（内封）", "chi · ASS", selected = true),
                    PlayerTrackOptionUi(2, "日本語", "jpn · SRT", selected = false),
                ),
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    @Test
    fun capture20WatchPartyOverlay() = captureScreen("20_watch_party_overlay", enableBackdropOnApi31Plus = false) {
        val snap = WatchRoomSnapshot(
            roomCode = "422170",
            you = RoomMember("u1", "房主", null),
            hostUserId = "u1",
            members = listOf(
                RoomMember("u1", "房主", null),
                RoomMember("u2", "小鹿", null),
            ),
        )
        Box(modifier = Modifier.fillMaxSize().background(LgColors.toneSlate)) {
            WatchPartyTopPill(
                snapshot = snap,
                chatExpanded = true,
                hasUnreadChat = false,
                onClickMembers = {},
                onToggleChat = {},
                modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
            )
            WatchPartyChatPanel(
                messages = listOf(
                    ChatDisplayMessage(1L, "u1", "房主", null, "大家准备好了吗？", 0L),
                    ChatDisplayMessage(2L, "u2", "小鹿", null, "准备好了，画质很清晰！", 0L),
                ),
                onSend = {},
                onClose = {},
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }
    }

    @Test
    fun capture21UpdateDialogAndEmptyState() = captureScreen("21_update_dialog_and_states") {
        Box(modifier = Modifier.fillMaxSize()) {
            LgAmbientBackdrop(preset = LgAmbientPreset.HOME)
            LgEmptyState(
                title = "暂无内容",
                description = "下拉刷新或切换其他媒体库",
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 80.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                LgGlassDialogCard(
                    title = "发现新版本 0.2.1.4",
                    confirmText = "更新",
                    onConfirm = {},
                    dismissText = "以后再说",
                ) {
                    Text(
                        text = "全界面液态玻璃、播放页玻璃控件与详情页滚动顶栏升级。",
                        style = LgTheme.type.callout,
                        color = LgTheme.colors.label2,
                    )
                }
            }
        }
    }

    @Test
    fun capture08IconCloseUp() = captureScreen("08_icon", enableBackdropOnApi31Plus = false) {
        Box(
            modifier = Modifier.fillMaxSize().background(LgColors.Dark.bg),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_lg_brand_icon),
                contentDescription = "LGplayer Icon",
                modifier = Modifier.size(192.dp),
            )
        }
    }
}
