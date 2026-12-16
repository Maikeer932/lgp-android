package com.liuguang.player

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.liuguang.player.crash.CrashGuard
import com.liuguang.player.data.ServerProfile
import com.liuguang.player.ui.theme.LgJankTracker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 启动冒烟测试（Robolectric，在 CI testReleaseUnitTest 中运行）：
 * 验证 MainActivity 在无账号、已保存账号、诊断开关打开三种场景下均可安全启动至 RESUMED 不崩溃。
 * 说明：PlayerActivity 依赖 arm64-v8a 原生 libmpv.so，无法在 Linux x86_64 JVM Robolectric 中加载，故跳过。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = LiuguangApp::class)
class AppLaunchSmokeTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: LiuguangApp

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        app.sessionStore.clearSession()
        app.sessionStore.getServers().forEach { app.sessionStore.removeServer(it.id) }
        CrashGuard.markStartupSucceeded(app)
        LgJankTracker.setEnabled(false)
        LgJankTracker.reset()
    }

    @After
    fun tearDown() {
        CrashGuard.markStartupSucceeded(app)
        LgJankTracker.setEnabled(false)
        LgJankTracker.reset()
    }

    @Test
    fun coldLaunchWithoutAccountReachesResumedAndShowsWelcome() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            composeRule.onNodeWithText("登录流光画廊").assertIsDisplayed()
        }
    }

    @Test
    fun launchWithSavedServerReachesResumedWithoutCrash() {
        app.sessionStore.upsertServer(
            ServerProfile(
                id = "smoke-server",
                name = "测试服务器",
                serverName = "测试服务器",
                serverType = "emby",
                urls = listOf("http://127.0.0.1:1"),
                activeUrlIndex = 0,
                accessToken = "fake-token",
                userId = "fake-user",
                username = "tester",
            ),
            setActive = true,
        )

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }

    @Test
    fun launchWithJankDiagnosticsEnabledDoesNotCrash() {
        LgJankTracker.setEnabled(true)

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            shadowOf(Looper.getMainLooper()).idle()
            composeRule.waitForIdle()
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            composeRule.onNodeWithText("登录流光画廊").assertIsDisplayed()
        }
    }

    @Test
    fun launchWithTwoStartupCrashesEntersSafeModeAndShowsCheckUpdateButton() {
        CrashGuard.setStartupCrashCount(app, 2)

        ActivityScenario.launch(MainActivity::class.java).use {
            shadowOf(Looper.getMainLooper()).idle()
            val nextIntent = shadowOf(app).nextStartedActivity
            assertNotNull("Expected MainActivity to route into SafeModeActivity", nextIntent)
            assertEquals(SafeModeActivity::class.java.name, nextIntent.component?.className)
        }

        ActivityScenario.launch(SafeModeActivity::class.java).use { safeScenario ->
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(Lifecycle.State.RESUMED, safeScenario.state)
            var foundCheckUpdate = false
            safeScenario.onActivity { act ->
                foundCheckUpdate = findButtonByText(act.window.decorView, "检查更新") != null
            }
            assertTrue("SafeModeActivity should render 检查更新 button", foundCheckUpdate)
        }
    }

    private fun findButtonByText(view: View, label: String): Button? {
        if (view is Button && view.text?.toString() == label) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findButtonByText(view.getChildAt(i), label)
                if (found != null) return found
            }
        }
        return null
    }
}
