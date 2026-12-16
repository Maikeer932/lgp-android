package com.liuguang.player

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import com.liuguang.player.crash.CrashGuard
import com.liuguang.player.data.DetailMemoryCache
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.HomeCacheStore
import com.liuguang.player.data.ItemPreviewCache
import com.liuguang.player.data.RequestCounter
import com.liuguang.player.data.SeriesEpisodesMemoryCache
import com.liuguang.player.data.ServerCertTrustStore
import com.liuguang.player.data.SessionStore
import com.liuguang.player.player.LocalStreamProxy
import com.liuguang.player.player.PlaybackPrewarmer
import com.liuguang.player.player.ResumeByteCache
import com.liuguang.player.player.ShortTermRangeCache
import com.liuguang.player.ui.player.PlayerActivity
import com.liuguang.player.update.AppUpdateManager
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class LiuguangApp : Application(), ImageLoaderFactory {
    lateinit var sessionStore: SessionStore
        private set

    lateinit var requestCounter: RequestCounter
        private set

    lateinit var certTrustStore: ServerCertTrustStore
        private set

    lateinit var apiClient: EmbyApiClient
        private set

    lateinit var homeCacheStore: HomeCacheStore
        private set

    lateinit var detailMemoryCache: DetailMemoryCache
        private set

    lateinit var itemPreviewCache: ItemPreviewCache
        private set

    lateinit var seriesEpisodesMemoryCache: SeriesEpisodesMemoryCache
        private set

    val mainActivityRecreateCount = AtomicInteger(0)

    /**
     * Set to true when PlayerActivity finishes; HomeScreen consumes this flag to refresh ONLY
     * Resume (1 request) when returning from playback within the 30-minute cache window.
     */
    val pendingResumeRefreshAfterPlayback = AtomicBoolean(false)

    lateinit var resumeByteCache: ResumeByteCache
        private set

    lateinit var shortTermRangeCache: ShortTermRangeCache
        private set

    lateinit var localStreamProxy: LocalStreamProxy
        private set

    lateinit var playbackPrewarmer: PlaybackPrewarmer
        private set

    lateinit var updateManager: AppUpdateManager
        private set

    private val mainHandler = Handler(Looper.getMainLooper())
    private var startedActivityCount = 0
    private val stopProxyRunnable = Runnable {
        if (startedActivityCount == 0 && ::localStreamProxy.isInitialized) {
            localStreamProxy.stop()
        }
    }

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        sessionStore = SessionStore(this)
        runCatching { sessionStore.migrateAutoFallbackFor015() }
        requestCounter = RequestCounter()
        certTrustStore = ServerCertTrustStore.fromContext(this)
        apiClient = EmbyApiClient(
            sessionStore = sessionStore,
            requestCounter = requestCounter,
            certTrustStore = certTrustStore,
        )
        homeCacheStore = HomeCacheStore(this)
        detailMemoryCache = DetailMemoryCache(maxEntries = 20)
        itemPreviewCache = ItemPreviewCache(maxEntries = 50)
        seriesEpisodesMemoryCache = SeriesEpisodesMemoryCache(maxEntries = 10)
        resumeByteCache = ResumeByteCache(
            rootDir = File(cacheDir, "resume_cache"),
            maxItems = 3,
            maxTotalBytes = 150L * 1024L * 1024L,
        )
        shortTermRangeCache = ShortTermRangeCache(
            rootDir = File(cacheDir, "short_range_cache"),
        )
        localStreamProxy = LocalStreamProxy(
            baseClient = apiClient.okHttpClient,
            maxConcurrentRequests = 8,
            resumeByteCache = resumeByteCache,
            shortTermRangeCache = shortTermRangeCache,
        )
        playbackPrewarmer = PlaybackPrewarmer(this, apiClient, localStreamProxy)
        updateManager = AppUpdateManager(this, apiClient.okHttpClient, sessionStore)
        runCatching { updateManager.cleanupOldUpdateFiles() }

        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                startedActivityCount++
                mainHandler.removeCallbacks(stopProxyRunnable)
                if (activity is PlayerActivity) {
                    updateManager.setVideoPlaying(true)
                }
            }

            override fun onActivityStopped(activity: Activity) {
                startedActivityCount = (startedActivityCount - 1).coerceAtLeast(0)
                if (activity is PlayerActivity) {
                    updateManager.setVideoPlaying(false)
                }
                if (startedActivityCount == 0) {
                    mainHandler.removeCallbacks(stopProxyRunnable)
                    mainHandler.postDelayed(stopProxyRunnable, PROXY_IDLE_TIMEOUT_MS)
                }
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                CrashGuard.setCurrentActivity(activity.javaClass.simpleName)
            }
            override fun onActivityResumed(activity: Activity) {
                CrashGuard.setCurrentActivity(activity.javaClass.simpleName)
            }
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient { apiClient.okHttpClient }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(100L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()

    companion object {
        private const val PROXY_IDLE_TIMEOUT_MS = 5L * 60L * 1000L
    }
}
