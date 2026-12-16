package com.liuguang.player

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import coil.Coil
import com.liuguang.player.crash.CrashGuard
import com.liuguang.player.update.UpdateUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * 纯 Android 基础 View 实现的安全模式页（0.2.0.1 第 3.1 步）。
 * 不依赖 Compose、LgTheme 或任何组件库，确保即使主界面崩溃也能在此检查更新、清理缓存或重试进入。
 */
class SafeModeActivity : Activity() {
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var collectJob: Job? = null
    private var pendingInstallApk: File? = null
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as LiuguangApp
        CrashGuard.uploadPendingCrashesAsync(this, app.apiClient.okHttpClient, app.sessionStore)

        val pad = dp(24)
        val gap = dp(12)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
            isFillViewport = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val titleView = TextView(this).apply {
            text = "安全模式"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
        }
        val descView = TextView(this).apply {
            text = "LGplayer 上次启动失败，已进入安全模式"
            setTextColor(Color.LTGRAY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, dp(8), 0, dp(16))
        }
        statusText = TextView(this).apply {
            text = "当前版本 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            setTextColor(Color.LTGRAY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, 0, 0, dp(20))
        }

        val checkUpdateBtn = Button(this).apply {
            text = "检查更新"
            setOnClickListener {
                val gallery = app.sessionStore.getGallerySession()
                if (gallery == null) {
                    statusText.text = "请先清除缓存后打开并登录"
                } else {
                    statusText.text = "正在检查更新..."
                    app.updateManager.checkForUpdate(manual = true)
                }
            }
        }

        val tryOpenBtn = Button(this).apply {
            text = "仍然尝试打开"
            setOnClickListener {
                CrashGuard.markStartupSucceeded(this@SafeModeActivity)
                launchMainActivity()
            }
        }

        val clearCacheOpenBtn = Button(this).apply {
            text = "清除缓存后打开"
            setOnClickListener {
                statusText.text = "正在清除缓存（保留登录信息）..."
                uiScope.launch {
                    withContext(Dispatchers.IO) {
                        clearCachesKeepLogin(app)
                    }
                    CrashGuard.markStartupSucceeded(this@SafeModeActivity)
                    launchMainActivity()
                }
            }
        }

        val btnParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            topMargin = gap
        }

        root.addView(titleView)
        root.addView(descView)
        root.addView(statusText)
        root.addView(checkUpdateBtn, btnParams)
        root.addView(tryOpenBtn, btnParams)
        root.addView(clearCacheOpenBtn, btnParams)
        scroll.addView(root)
        setContentView(scroll)

        collectJob = uiScope.launch {
            app.updateManager.state.collectLatest { st ->
                when (st) {
                    UpdateUiState.Idle -> Unit
                    UpdateUiState.Checking -> statusText.text = "正在检查更新..."
                    UpdateUiState.UpToDate -> statusText.text = "当前已是最新版本（v${BuildConfig.VERSION_NAME}）"
                    is UpdateUiState.Available -> {
                        statusText.text = "发现新版本 v${st.manifest.versionName}，正在开始下载..."
                        app.updateManager.startDownload(st.manifest, st.forceUpdate)
                    }
                    is UpdateUiState.Downloading -> {
                        val pct = if (st.totalBytes > 0L) {
                            ((st.downloadedBytes * 100L) / st.totalBytes).coerceIn(0L, 100L)
                        } else {
                            0L
                        }
                        val dlMb = st.downloadedBytes / (1024.0 * 1024.0)
                        statusText.text = String.format(Locale.US, "正在下载 v%s：%.1f MB (%d%%)", st.manifest.versionName, dlMb, pct)
                    }
                    is UpdateUiState.ReadyToInstall -> {
                        statusText.text = "新版本 v${st.manifest.versionName} 已就绪，正在拉起安装..."
                        requestInstallApk(st.apkFile)
                    }
                    is UpdateUiState.Error -> {
                        statusText.text = "更新失败：${st.message}"
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val pending = pendingInstallApk
        if (pending != null && pending.exists() && packageManager.canRequestPackageInstalls()) {
            pendingInstallApk = null
            launchSystemInstaller(pending)
        }
    }

    override fun onDestroy() {
        collectJob?.cancel()
        uiScope.cancel()
        super.onDestroy()
    }

    private fun clearCachesKeepLogin(app: LiuguangApp) {
        runCatching { Coil.imageLoader(this).diskCache?.clear() }
        runCatching { File(cacheDir, "image_cache").listFiles()?.forEach { it.deleteRecursively() } }
        runCatching { app.homeCacheStore.clear() }
        runCatching { app.detailMemoryCache.clear() }
        runCatching { app.itemPreviewCache.clear() }
        runCatching { app.seriesEpisodesMemoryCache.clear() }
        runCatching { app.resumeByteCache.clearAll() }
    }

    private fun launchMainActivity() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            putExtra(MainActivity.EXTRA_BYPASS_SAFE_MODE, true)
        }
        startActivity(intent)
        finish()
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

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()
}
