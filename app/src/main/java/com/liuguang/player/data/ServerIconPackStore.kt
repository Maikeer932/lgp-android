package com.liuguang.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI

@Serializable
data class ServerIconItem(
    val name: String = "",
    val url: String = "",
)

@Serializable
data class ServerIconPackSource(
    val url: String,
    val name: String = "",
    val icons: List<ServerIconItem> = emptyList(),
)

/**
 * 0.3.1 服务器多链接批量图标库解析与本地持久化：
 * 兼容 Emby / QuantumultX / Forward / SenPlayer / Clash 等常见图标库 JSON 及纯文本 URL 列表。
 */
object ServerIconPackParser {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class ParsedPack(
        val packName: String,
        val icons: List<ServerIconItem>,
    )

    fun parseWithTitle(rawBody: String, sourceUrl: String = ""): ParsedPack {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ParsedPack(defaultPackName(sourceUrl), emptyList())

        var detectedName: String? = null
        val fromJson = runCatching {
            val root = json.parseToJsonElement(trimmed)
            val listElement = when (root) {
                is JsonArray -> root
                is JsonObject -> {
                    detectedName = listOf("name", "title", "description")
                        .firstNotNullOfOrNull { k -> (root[k] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() } }
                    (root["icons"] as? JsonArray)
                        ?: (root["items"] as? JsonArray)
                        ?: (root["data"] as? JsonArray)
                        ?: (root["list"] as? JsonArray)
                }
                else -> null
            } ?: return@runCatching emptyList()

            listElement.mapNotNull { el ->
                when (el) {
                    is JsonPrimitive -> {
                        val u = el.content.trim()
                        if (isValidImageUrl(u)) ServerIconItem(name = extractFileName(u), url = u) else null
                    }
                    is JsonObject -> {
                        val url = listOf("url", "icon", "img", "image", "src", "link")
                            .firstNotNullOfOrNull { k -> (el[k] as? JsonPrimitive)?.content?.trim()?.takeIf(::isValidImageUrl) }
                            ?: return@mapNotNull null
                        val name = listOf("name", "title", "label")
                            .firstNotNullOfOrNull { k -> (el[k] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() } }
                            ?: extractFileName(url)
                        ServerIconItem(name = name, url = url)
                    }
                    else -> null
                }
            }
        }.getOrDefault(emptyList())

        if (fromJson.isNotEmpty()) {
            return ParsedPack(
                packName = detectedName ?: defaultPackName(sourceUrl),
                icons = fromJson.distinctBy { it.url }.take(MAX_ICONS_PER_PACK),
            )
        }

        val fromLines = trimmed
            .lineSequence()
            .map { it.trim().trim('"', '\'', ',') }
            .filter(::isValidImageUrl)
            .distinct()
            .take(MAX_ICONS_PER_PACK)
            .map { ServerIconItem(name = extractFileName(it), url = it) }
            .toList()
        return ParsedPack(
            packName = detectedName ?: defaultPackName(sourceUrl),
            icons = fromLines,
        )
    }

    fun parse(rawBody: String): List<ServerIconItem> = parseWithTitle(rawBody).icons

    private fun isValidImageUrl(raw: String): Boolean =
        raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)

    private fun extractFileName(url: String): String {
        val path = url.substringBefore("?").substringAfterLast('/')
        return runCatching { java.net.URLDecoder.decode(path, "UTF-8") }.getOrDefault(path)
            .substringBeforeLast('.')
            .take(28)
    }

    private fun defaultPackName(url: String): String {
        val clean = url.trim()
        if (clean.isEmpty()) return "图标库"
        val file = extractFileName(clean)
        if (file.isNotBlank()) return file.take(20)
        return runCatching { URI(clean).host.orEmpty() }.getOrDefault("").ifBlank { "图标库" }
    }

    const val MAX_ICONS_PER_PACK = 400
    const val MAX_TOTAL_ICONS = 1200
}

class ServerIconPackStore(
    private val loadPacksJson: () -> String,
    private val savePacksJson: (String) -> Unit,
    private val loadLegacyIconsJson: () -> String = { "" },
    private val loadLegacyPackUrl: () -> String = { "" },
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun loadPacks(): List<ServerIconPackSource> {
        val raw = loadPacksJson().trim()
        if (raw.isNotEmpty()) {
            val decoded = runCatching {
                json.decodeFromString(ListSerializer(ServerIconPackSource.serializer()), raw)
            }.getOrDefault(emptyList())
            if (decoded.isNotEmpty()) return decoded
        }
        // Migrate legacy single pack if present
        val legacyRaw = loadLegacyIconsJson().trim()
        if (legacyRaw.isNotEmpty()) {
            val legacyIcons = runCatching {
                json.decodeFromString(ListSerializer(ServerIconItem.serializer()), legacyRaw)
            }.getOrDefault(emptyList())
            if (legacyIcons.isNotEmpty()) {
                val legacyUrl = loadLegacyPackUrl().trim().ifBlank { "imported://legacy" }
                val migrated = listOf(ServerIconPackSource(url = legacyUrl, name = "已导入图标库", icons = legacyIcons))
                savePacks(migrated)
                return migrated
            }
        }
        return emptyList()
    }

    fun savePacks(packs: List<ServerIconPackSource>) {
        savePacksJson(json.encodeToString(ListSerializer(ServerIconPackSource.serializer()), packs))
    }

    fun mergedIcons(packs: List<ServerIconPackSource>): List<ServerIconItem> =
        packs.asSequence()
            .flatMap { it.icons.asSequence() }
            .distinctBy { it.url }
            .take(ServerIconPackParser.MAX_TOTAL_ICONS)
            .toList()

    fun removePack(url: String): List<ServerIconPackSource> {
        val updated = loadPacks().filterNot { it.url == url }
        savePacks(updated)
        return updated
    }

    suspend fun addOrRefreshPack(client: OkHttpClient, rawUrl: String): Pair<ServerIconPackSource, List<ServerIconPackSource>> =
        withContext(Dispatchers.IO) {
            val url = rawUrl.trim()
            require(url.startsWith("https://", true) || url.startsWith("http://", true)) {
                "请输入以 http:// 或 https:// 开头的图标库链接"
            }
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json, text/plain, */*")
                .get()
                .build()
            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("请求失败（HTTP ${resp.code}）")
                }
                resp.body?.string().orEmpty()
            }
            val parsed = ServerIconPackParser.parseWithTitle(body, url)
            if (parsed.icons.isEmpty()) {
                throw IllegalStateException("未在链接中解析到有效图标")
            }
            val newPack = ServerIconPackSource(
                url = url,
                name = parsed.packName,
                icons = parsed.icons,
            )
            val existing = loadPacks().filterNot { it.url == url }
            val updated = existing + newPack
            savePacks(updated)
            newPack to updated
        }

    companion object {
        private const val PREFS_NAME = "lg_server_icon_pack_store"
        private const val KEY_PACKS = "packs_json"
        private const val KEY_LEGACY_ICONS = "icons_json"
        private const val KEY_LEGACY_PACK_URL = "pack_url"

        fun fromContext(context: Context): ServerIconPackStore {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            return ServerIconPackStore(
                loadPacksJson = { prefs.getString(KEY_PACKS, "").orEmpty() },
                savePacksJson = { prefs.edit().putString(KEY_PACKS, it).apply() },
                loadLegacyIconsJson = { prefs.getString(KEY_LEGACY_ICONS, "").orEmpty() },
                loadLegacyPackUrl = { prefs.getString(KEY_LEGACY_PACK_URL, "").orEmpty() },
            )
        }
    }
}
