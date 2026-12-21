package com.liuguang.player

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.liuguang.player.ui.theme.tabularNums
import com.liuguang.player.data.CardLayoutPolicy
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.player.VideoAspectMode
import com.liuguang.player.ui.detail.DetailCodeStripper
import com.liuguang.player.ui.detail.DetailMetaLineFormatter
import com.liuguang.player.ui.detail.DetailMetaParts
import com.liuguang.player.ui.detail.DetailOverviewSanitizer
import com.liuguang.player.ui.settings.SettingsScreenContent
import com.liuguang.player.ui.theme.LgTheme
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

/**
 * LGplayer 0.2.1.4 单测与交互测试：
 * - 横竖版卡片判定（全横 / 全竖 / 混合多数横 / 混合多数竖）；
 * - 番号只出现一次（片名与简介开头去番号）；
 * - 详情页元信息单行与 ★ 不换行空格；
 * - 播放页画面比例 6 档循环；
 * - 设置页全部 8 行逐一 performClick 断言均有响应，无“点了没反应”。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h844dp-xxhdpi", application = LiuguangApp::class)
class Release0214Test {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Test
    fun cardLayoutPolicy_allLandscape_allPortrait_andMixed() {
        val allLandscape = listOf(
            EmbyItem(id = "1", name = "A", primaryImageAspectRatio = 1.78),
            EmbyItem(id = "2", name = "B", primaryImageAspectRatio = 1.50),
            EmbyItem(id = "3", name = "C", primaryImageAspectRatio = 1.25),
        )
        assertTrue(CardLayoutPolicy.shouldUseLandscape(allLandscape))

        val allPortrait = listOf(
            EmbyItem(id = "1", name = "A", primaryImageAspectRatio = 0.67),
            EmbyItem(id = "2", name = "B", primaryImageAspectRatio = 0.72),
            EmbyItem(id = "3", name = "C", primaryImageAspectRatio = 0.80),
        )
        assertFalse(CardLayoutPolicy.shouldUseLandscape(allPortrait))

        val mixedMostlyLandscape = listOf(
            EmbyItem(id = "1", name = "A", primaryImageAspectRatio = 1.78),
            EmbyItem(id = "2", name = "B", primaryImageAspectRatio = 1.40),
            EmbyItem(id = "3", name = "C", primaryImageAspectRatio = 0.67),
        )
        assertTrue(CardLayoutPolicy.shouldUseLandscape(mixedMostlyLandscape))

        val mixedMostlyPortrait = listOf(
            EmbyItem(id = "1", name = "A", primaryImageAspectRatio = 1.78),
            EmbyItem(id = "2", name = "B", primaryImageAspectRatio = 0.67),
            EmbyItem(id = "3", name = "C", primaryImageAspectRatio = 0.70),
        )
        assertFalse(CardLayoutPolicy.shouldUseLandscape(mixedMostlyPortrait))
    }

    @Test
    fun codeStripper_removesDuplicateLeadingCodeFromTitleAndOverview() {
        assertEquals(
            "海边来信",
            DetailCodeStripper.stripLeadingCode("IPZZ-266 海边来信", code = "IPZZ-266", keepOriginalIfBlank = true),
        )
        assertEquals(
            "IPZZ-266",
            DetailCodeStripper.stripLeadingCode("IPZZ-266", code = "IPZZ-266", keepOriginalIfBlank = true),
        )
        assertEquals(
            "夏日海边的秘密约定",
            DetailOverviewSanitizer.clean("IPZZ-266 夏日海边的秘密约定 发行日期：2024-06-15。片商：IdeaPocket。", code = "IPZZ-266"),
        )
        assertEquals(
            "",
            DetailOverviewSanitizer.clean("IPZZ-266 发行日期：2024-06-15。", code = "IPZZ-266"),
        )
    }

    @Test
    fun metaLineFormatter_neverDropsCodeAndUsesRealWidthAt230dp() {
        val rating = DetailMetaLineFormatter.formatRating(9.1)
        assertEquals("★\u00A09.1", rating)

        val withCode = DetailMetaParts(
            code = "IPZZ-266",
            date = "2024-05-14",
            duration = "3 小时 30 分",
            rating = rating,
        )
        assertEquals(
            listOf(
                "IPZZ-266 · 2024-05-14 · 3 小时 30 分 · ★\u00A09.1",
                "IPZZ-266 · 2024-05-14 · ★\u00A09.1",
                "IPZZ-266 · 2024-05-14",
                "IPZZ-266",
            ),
            DetailMetaLineFormatter.candidates(withCode),
        )

        val withoutCode = DetailMetaParts(
            code = null,
            date = "2024-05-14",
            duration = "1 小时 52 分",
            rating = rating,
        )
        assertEquals(
            listOf(
                "2024-05-14 · 1 小时 52 分 · ★\u00A09.1",
                "2024-05-14 · ★\u00A09.1",
                "2024-05-14",
            ),
            DetailMetaLineFormatter.candidates(withoutCode),
        )

        // 极窄预算下番号也绝不被丢
        assertEquals("IPZZ-266", DetailMetaLineFormatter.buildSingleLine(withCode, maxChars = 5))

        // 真实 230dp 宽度 TextMeasurer 实测：至少显示「番号 · 日期」，绝不丢番号
        var measuredLine = ""
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            controller.get().setContent {
                LgTheme {
                    val style = LgTheme.type.footnote.tabularNums()
                    val measurer = rememberTextMeasurer()
                    BoxWithConstraints(modifier = Modifier.width(230.dp)) {
                        val maxPx = constraints.maxWidth
                        measuredLine = DetailMetaLineFormatter.selectFittingLine(
                            DetailMetaLineFormatter.candidates(withCode),
                        ) { candidate ->
                            measurer.measure(
                                text = candidate,
                                style = style,
                                maxLines = 1,
                                softWrap = false,
                            ).size.width <= maxPx
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertTrue("Expected code in meta line, got: $measuredLine", measuredLine.contains("IPZZ-266"))
            assertTrue("Expected date in 230dp meta line, got: $measuredLine", measuredLine.contains("2024-05-14"))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun videoAspectMode_cyclesThroughAllSixModes() {
        var mode = VideoAspectMode.FIT
        val visited = mutableListOf(mode.label)
        repeat(6) {
            mode = mode.next()
            visited.add(mode.label)
        }
        assertEquals(
            listOf("适应屏幕", "填满屏幕", "拉伸铺满", "16:9", "4:3", "原始大小", "适应屏幕"),
            visited,
        )
    }

    @Test
    fun settingsScreen_everySingleRowIsClickableAndTriggersAction() {
        val clicked = mutableListOf<String>()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            controller.get().setContent {
                LgTheme {
                    SettingsScreenContent(
                        versionName = BuildConfig.VERSION_NAME,
                        serverStatusLine = "8分钟前 · 电影 12,846 部 · 剧集 2,391 部",
                        onSwitchServer = { clicked.add("切换服务器") },
                        onSpeedVisibility = { visible -> if (!visible) clicked.add("显示播放网速") },
                        onProxyChange = { enabled -> if (!enabled) clicked.add("本地播放代理") },
                        onClickDecode = { clicked.add("视频解码") },
                        onClickSubtitle = { clicked.add("字幕偏好") },
                        onClickSpeed = { clicked.add("长按倍速") },
                        onClickDoubleTapSeek = { clicked.add("双击快进 / 快退") },
                        onClickPlayerMaxCache = { clicked.add("播放缓存上限") },
                        onClickServers = { clicked.add("服务器管理") },
                        onClickRoute = { clicked.add("播放线路") },
                        onClickCache = { clicked.add("缓存管理") },
                        onClickUpdate = { clicked.add("检查更新") },
                        onClickDiagnostics = { clicked.add("运行诊断") },
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            // 设置页顶部已移除搜索按钮与服务器卡右侧 ⇄
            composeRule.onNodeWithContentDescription("搜索").assertDoesNotExist()
            composeRule.onNodeWithText("⇄").assertDoesNotExist()

            // 服务器卡片整行仍可点击切换
            composeRule.onNodeWithText("流光画廊").performClick()
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()

            val expectedRows = listOf(
                "视频解码",
                "字幕偏好",
                "长按倍速",
                "双击快进 / 快退",
                "播放缓存上限",
                "服务器管理",
                "播放线路",
                "显示播放网速",
                "本地播放代理",
                "缓存管理",
                "检查更新",
                "运行诊断",
            )
            expectedRows.forEach { label ->
                composeRule.onNodeWithText(label).performScrollTo().performClick()
                shadowOf(Looper.getMainLooper()).idle()
                composeRule.waitForIdle()
            }
            assertEquals(listOf("切换服务器") + expectedRows, clicked)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
