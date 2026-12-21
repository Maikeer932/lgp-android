package com.liuguang.player.data

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.liuguang.player.LiuguangApp
import java.time.OffsetDateTime
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject

object ServerActivityStore {
    private val revision = mutableIntStateOf(0)
    private val loading = mutableSetOf<String>()
    private val fetchedAt = mutableMapOf<String, Long>()
    private fun prefs(context: Context) = context.getSharedPreferences("server_activity", Context.MODE_PRIVATE)
    internal fun key(s: ServerProfile) = "${s.id.length}:${s.id}:${s.userId}"

    @Composable
    fun rememberActivityTimeNow(): Long {
        val lifecycleOwner = LocalLifecycleOwner.current
        var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var isResumed by remember(lifecycleOwner) {
            mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
        }
        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> {
                        nowMillis = System.currentTimeMillis()
                        isResumed = true
                    }
                    Lifecycle.Event.ON_PAUSE -> isResumed = false
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
        LaunchedEffect(isResumed) {
            if (!isResumed) return@LaunchedEffect
            while (true) {
                val current = System.currentTimeMillis()
                nowMillis = current
                val waitMs = 60_000L - (current % 60_000L)
                delay(waitMs.coerceIn(1_000L, 60_000L))
            }
        }
        return nowMillis
    }

    fun subtitle(
        context: Context,
        server: ServerProfile,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        if (!server.hasValidSession) return "未登录"
        revision.intValue // Compose 订阅主线程刷新
        val k = key(server)
        val store = prefs(context)
        val watch = store.getLong("$k.watch", 0L)
        val movies = store.getLong("$k.movies", -1L)
        val series = store.getLong("$k.series", -1L)
        return format(watch, movies, series, nowMillis)
    }

    internal fun format(
        watch: Long,
        movieCount: Long,
        seriesCount: Long,
        nowMillis: Long = System.currentTimeMillis(),
    ): String {
        val time = if (watch > 0L) {
            val elapsedSeconds = ((nowMillis - watch) / 1000L).coerceAtLeast(0L)
            when {
                elapsedSeconds < 60L -> "刚刚"
                elapsedSeconds < 3_600L -> "${elapsedSeconds / 60L}分钟前"
                elapsedSeconds < 86_400L -> "${elapsedSeconds / 3_600L}小时前"
                else -> "${elapsedSeconds / 86_400L}天前"
            }
        } else {
            "暂无观看记录"
        }
        val films = if (movieCount >= 0L && seriesCount >= 0L) {
            String.format(Locale.US, "电影 %,d 部 · 剧集 %,d 部", movieCount, seriesCount)
        } else {
            "影片数待同步"
        }
        return "$time · $films"
    }

    internal fun parseCounts(json: JSONObject?): Pair<Long, Long>? {
        if (json == null) return null
        if (!json.has("MovieCount") || json.isNull("MovieCount")) return null
        if (!json.has("SeriesCount") || json.isNull("SeriesCount")) return null
        val movies = json.optLong("MovieCount", -1L)
        val series = json.optLong("SeriesCount", -1L)
        if (movies < 0L || series < 0L) return null
        return movies to series
    }

    internal fun recordCounts(
        context: Context,
        server: ServerProfile,
        movieCount: Long,
        seriesCount: Long,
    ) {
        if (!server.hasValidSession || movieCount < 0L || seriesCount < 0L) return
        val k = key(server)
        val store = prefs(context)
        if (store.getLong("$k.movies", -1L) == movieCount &&
            store.getLong("$k.series", -1L) == seriesCount
        ) {
            return
        }
        store.edit()
            .putLong("$k.movies", movieCount)
            .putLong("$k.series", seriesCount)
            .apply()
        revision.intValue++
    }

    fun watched(context: Context, server: ServerProfile, time: Long = System.currentTimeMillis()) {
        val k = key(server) + ".watch"
        val store = prefs(context)
        if (!server.hasValidSession || time <= store.getLong(k, 0)) return
        store.edit().putLong(k, time).apply()
        revision.intValue++
    }

    suspend fun refresh(context: Context, servers: List<ServerProfile>) = coroutineScope {
        val app = context.applicationContext as? LiuguangApp ?: return@coroutineScope
        val http = app.apiClient.okHttpClient.newBuilder().followRedirects(false)
            .callTimeout(5, TimeUnit.SECONDS).build()
        for (s in servers) {
            val k = key(s)
            if (!s.hasValidSession || System.currentTimeMillis() - (fetchedAt[k] ?: 0L) < 300_000 || !loading.add(k)) continue
            try {
                suspend fun fetch(path: String, query: Map<String, String>): JSONObject? = withContext(Dispatchers.IO) {
                    runCatching {
                        val url = (s.activeUrl.trimEnd('/') + path).toHttpUrl().newBuilder()
                        query.forEach { (name, value) -> url.addQueryParameter(name, value) }
                        val req = Request.Builder().url(url.build())
                            .header("X-Emby-Authorization", app.sessionStore.currentAuthHeader(s.accessToken))
                            .header("X-Emby-Token", s.accessToken).build()
                        http.newCall(req).execute().use { r ->
                            if (r.isSuccessful) JSONObject(r.body?.string().orEmpty()) else null
                        }
                    }.getOrNull()
                }
                val counts = async { fetch("/Items/Counts", mapOf("UserId" to s.userId)) }
                val history = async { fetch("/Users/${s.userId}/Items", mapOf(
                    "Recursive" to "true", "SortBy" to "DatePlayed", "SortOrder" to "Descending",
                    "IncludeItemTypes" to "Movie,Episode,Video", "EnableImages" to "false",
                    "EnableUserData" to "true", "Limit" to "1")) }
                val c = counts.await()
                parseCounts(c)?.let { (movies, series) ->
                    recordCounts(context, s, movies, series)
                }
                val h = history.await()
                val raw = h?.optJSONArray("Items")?.optJSONObject(0)?.optJSONObject("UserData")?.optString("LastPlayedDate")
                val time = raw?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }
                if (time != null && time <= System.currentTimeMillis()) watched(context, s, time)
                if (c != null && h != null) fetchedAt[k] = System.currentTimeMillis()
            } finally { loading.remove(k) }
        }
    }
}
