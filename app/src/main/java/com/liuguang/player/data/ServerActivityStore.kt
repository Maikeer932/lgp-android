package com.liuguang.player.data

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import com.liuguang.player.LiuguangApp
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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

    fun subtitle(context: Context, server: ServerProfile): String {
        if (!server.hasValidSession) return "未登录"
        revision.intValue // Compose 订阅主线程刷新
        val k = key(server)
        val store = prefs(context)
        return format(store.getLong("$k.watch", 0), store.getLong("$k.count", -1))
    }

    internal fun format(watch: Long, count: Long): String {
        val time = if (watch > 0) {
            val t = Instant.ofEpochMilli(watch).atZone(ZoneId.systemDefault())
            val today = java.time.LocalDate.now()
            val pattern = when (t.toLocalDate()) {
                today -> "今天 HH:mm"
                today.minusDays(1) -> "昨天 HH:mm"
                else -> if (today.year == t.year) "M月d日" else "yyyy年M月d日"
            }
            "上次观看 " + t.format(DateTimeFormatter.ofPattern(pattern, Locale.CHINA))
        } else "暂无观看记录"
        val films = if (count < 0) "影片数待同步" else String.format(Locale.US, "%,d 部影片", count)
        return "$time · $films"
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
                val movies = c?.optInt("MovieCount", -1) ?: -1
                val series = c?.optInt("SeriesCount", -1) ?: -1
                if (movies >= 0 && series >= 0) {
                    prefs(context).edit().putLong("$k.count", movies.toLong() + series).apply()
                    revision.intValue++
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
