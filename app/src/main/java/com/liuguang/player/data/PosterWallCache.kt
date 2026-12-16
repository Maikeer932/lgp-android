package com.liuguang.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class WallItemDto(
    val itemId: String = "",
    val imageTag: String = "",
    val posterUrl: String = "",
)

@Serializable
private data class WallResponseDto(
    val items: List<WallItemDto> = emptyList(),
)

/**
 * 0.2.1.2 欢迎页与登录页海报墙缓存（最多 24 张 Primary maxWidth=200）。
 * - 登录过的设备优先读本地缓存；
 * - 从未登录过的设备无鉴权拉取 GET https://jf.dqx99999.shop/lgroom/wall。
 */
class PosterWallCache(
    private val loadRaw: () -> String,
    private val saveRaw: (String) -> Unit,
) {
    fun loadUrls(): List<String> = loadRaw()
        .split("\n")
        .map { it.trim() }
        .filter { it.startsWith("http://") || it.startsWith("https://") }
        .distinct()
        .take(MAX_WALL_URLS)

    fun saveUrls(urls: List<String>) {
        val clean = urls
            .map { it.trim() }
            .filter { it.startsWith("http://") || it.startsWith("https://") }
            .distinct()
            .take(MAX_WALL_URLS)
        if (clean.isNotEmpty()) {
            saveRaw(clean.joinToString("\n"))
        }
    }

    companion object {
        const val MAX_WALL_URLS = 24
        private const val PREFS_NAME = "lg_poster_wall_cache"
        private const val KEY_URLS = "urls"
        private const val WALL_ENDPOINT = "https://jf.dqx99999.shop/lgroom/wall"

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun fromContext(context: Context): PosterWallCache {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return PosterWallCache(
                loadRaw = { prefs.getString(KEY_URLS, "").orEmpty() },
                saveRaw = { raw -> prefs.edit().putString(KEY_URLS, raw).apply() },
            )
        }

        suspend fun fetchPublicWallUrls(client: OkHttpClient): List<String> = withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(WALL_ENDPOINT).get().build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val body = resp.body?.string().orEmpty()
                    val parsed = json.decodeFromString(WallResponseDto.serializer(), body)
                    parsed.items
                        .mapNotNull { item ->
                            val direct = item.posterUrl.trim()
                            when {
                                direct.startsWith("https://") || direct.startsWith("http://") -> direct
                                item.itemId.isNotBlank() && item.imageTag.isNotBlank() ->
                                    "https://jf.dqx99999.shop/Items/${item.itemId}/Images/Primary?maxWidth=342&tag=${item.imageTag}"
                                else -> null
                            }
                        }
                        .distinct()
                        .take(MAX_WALL_URLS)
                }
            }.getOrDefault(emptyList())
        }
    }
}
