package com.liuguang.player.data

import android.content.Context
import android.os.Build
import com.liuguang.player.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

data class UserSession(
    val accessToken: String,
    val userId: String,
    val username: String,
)

class SessionStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    private val _serversFlow = MutableStateFlow<List<ServerProfile>>(emptyList())
    val serversFlow: StateFlow<List<ServerProfile>> = _serversFlow.asStateFlow()

    private val _activeServerFlow = MutableStateFlow<ServerProfile?>(null)
    val activeServerFlow: StateFlow<ServerProfile?> = _activeServerFlow.asStateFlow()

    private val _categorySortFlow = MutableStateFlow(CategorySortOption.DATE_CREATED to true)
    val categorySortFlow: StateFlow<Pair<CategorySortOption, Boolean>> = _categorySortFlow.asStateFlow()

    init {
        migrateLegacySessionIfNeeded()
        reloadFlows()
        _categorySortFlow.value = getCategorySortOption() to isCategorySortDescending()
    }

    val deviceId: String
        get() {
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (!existing.isNullOrBlank()) return existing
            val created = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, created).apply()
            return created
        }

    val deviceName: String
        get() = listOfNotNull(Build.MANUFACTURER, Build.MODEL)
            .joinToString(" ")
            .trim()
            .ifBlank { "Android" }

    val appVersion: String
        get() = BuildConfig.VERSION_NAME

    // --- Multi-server management ---

    fun getServers(): List<ServerProfile> = _serversFlow.value

    fun getActiveServer(): ServerProfile? = _activeServerFlow.value

    fun hasAnySavedServer(): Boolean = _serversFlow.value.any { it.hasValidSession }

    fun getGalleryServer(): ServerProfile? =
        _serversFlow.value.firstOrNull { it.isGallery && it.hasValidSession }

    fun getGallerySession(): UserSession? =
        getGalleryServer()?.let {
            UserSession(accessToken = it.accessToken, userId = it.userId, username = it.username)
        }

    fun getServerById(id: String): ServerProfile? =
        _serversFlow.value.firstOrNull { it.id == id }

    fun upsertServer(profile: ServerProfile, setActive: Boolean = true) {
        val current = _serversFlow.value.toMutableList()
        val idx = current.indexOfFirst { it.id == profile.id }
        if (idx >= 0) {
            current[idx] = profile
        } else {
            current.add(profile)
        }
        val activeId = if (setActive) profile.id else (prefs.getString(KEY_ACTIVE_SERVER_ID, null) ?: profile.id)
        persistServers(current, activeId)
    }

    fun setActiveServer(serverId: String): Boolean {
        val target = _serversFlow.value.firstOrNull { it.id == serverId } ?: return false
        prefs.edit().putString(KEY_ACTIVE_SERVER_ID, target.id).apply()
        _activeServerFlow.value = target
        return true
    }

    fun removeServer(serverId: String) {
        val current = _serversFlow.value.filterNot { it.id == serverId }
        val activeId = prefs.getString(KEY_ACTIVE_SERVER_ID, null)
        val nextActiveId = if (activeId == serverId) {
            current.firstOrNull()?.id
        } else {
            activeId
        }
        if (serverId == ServerProfile.GALLERY_SERVER_ID) {
            prefs.edit()
                .remove(KEY_TOKEN)
                .remove(KEY_USER_ID)
                .remove(KEY_USERNAME)
                .apply()
        }
        persistServers(current, nextActiveId)
    }

    fun updateServer(serverId: String, transform: (ServerProfile) -> ServerProfile) {
        val current = _serversFlow.value.toMutableList()
        val idx = current.indexOfFirst { it.id == serverId }
        if (idx < 0) return
        current[idx] = transform(current[idx])
        val activeId = prefs.getString(KEY_ACTIVE_SERVER_ID, null)
        persistServers(current, activeId)
    }

    // --- Legacy-compatible session API (operates on active server) ---

    fun getSession(): UserSession? {
        val active = getActiveServer() ?: return null
        if (!active.hasValidSession) return null
        return UserSession(
            accessToken = active.accessToken,
            userId = active.userId,
            username = active.username,
        )
    }

    /**
     * Saves a Liuguang Gallery session (used by LoginScreen) and switches active server to Gallery.
     */
    fun saveSession(session: UserSession) {
        val existing = getServerById(ServerProfile.GALLERY_SERVER_ID)
        val galleryProfile = (existing ?: ServerProfile(
            id = ServerProfile.GALLERY_SERVER_ID,
            name = "流光画廊",
            serverName = "流光画廊",
            serverType = "emby",
            urls = listOf(ServerProfile.GALLERY_BASE_URL),
        )).copy(
            accessToken = session.accessToken,
            userId = session.userId,
            username = session.username,
        )
        upsertServer(galleryProfile, setActive = true)
    }

    /**
     * Clears the currently active server's session (removes it from saved servers).
     */
    fun clearSession() {
        val active = getActiveServer() ?: return
        removeServer(active.id)
    }

    fun currentAuthHeader(tokenOverride: String? = null): String =
        EmbyAuthHeader.build(
            device = deviceName,
            deviceId = deviceId,
            version = appVersion,
            token = tokenOverride ?: getSession()?.accessToken,
        )

    // --- Per-server playback / decode settings ---

    fun getQualityLimit(): QualityLimitOption =
        getActiveServer()?.qualityLimit ?: QualityLimitOption.ORIGINAL

    fun setQualityLimit(option: QualityLimitOption) {
        val active = getActiveServer() ?: return
        updateServer(active.id) { it.copy(maxBitrateMbps = option.mbps) }
    }

    fun getDecodeModeId(): String {
        val active = getActiveServer()
        if (active != null) {
            if (!active.decodeModeUserSelected && !active.decodeAutoFallback) {
                return "hw_embed"
            }
            return active.decodeModeId.ifBlank { "hw_embed" }
        }
        val userSelected = prefs.getBoolean(KEY_DECODE_MODE_USER_SET, false)
        if (!userSelected && !prefs.getBoolean(KEY_DECODE_AUTO_FALLBACK, false)) {
            return "hw_embed"
        }
        return prefs.getString(KEY_DECODE_MODE, "hw_embed") ?: "hw_embed"
    }

    fun isDecodeModeUserSelected(): Boolean =
        getActiveServer()?.decodeModeUserSelected ?: prefs.getBoolean(KEY_DECODE_MODE_USER_SET, false)

    fun isDecodeModeAutoFallback(): Boolean {
        val active = getActiveServer()
        return if (active != null) {
            !active.decodeModeUserSelected && active.decodeAutoFallback
        } else {
            !prefs.getBoolean(KEY_DECODE_MODE_USER_SET, false) && prefs.getBoolean(KEY_DECODE_AUTO_FALLBACK, false)
        }
    }

    fun getDecodeAutoFallbackReason(): String? {
        val active = getActiveServer()
        return if (active != null) {
            if (!active.decodeModeUserSelected && active.decodeAutoFallback) active.decodeAutoFallbackReason else null
        } else {
            if (isDecodeModeAutoFallback()) prefs.getString(KEY_DECODE_AUTO_FALLBACK_REASON, null) else null
        }
    }

    fun saveDecodeModeId(modeId: String, userSelected: Boolean = true, fallbackReason: String? = null) {
        val active = getActiveServer()
        if (active != null) {
            updateServer(active.id) { s ->
                s.copy(
                    decodeModeId = modeId,
                    decodeModeUserSelected = userSelected,
                    decodeAutoFallback = !userSelected,
                    decodeAutoFallbackReason = if (userSelected) null else (fallbackReason ?: s.decodeAutoFallbackReason),
                    lastFailedHwEmbedItemId = if (userSelected) null else s.lastFailedHwEmbedItemId,
                )
            }
            return
        }
        val editor = prefs.edit()
            .putString(KEY_DECODE_MODE, modeId)
            .putBoolean(KEY_DECODE_MODE_USER_SET, userSelected)
            .putBoolean(KEY_DECODE_AUTO_FALLBACK, !userSelected)
        if (userSelected) {
            editor.remove(KEY_DECODE_AUTO_FALLBACK_REASON)
            editor.remove(KEY_LAST_FAILED_HW_EMBED_ITEM)
        } else if (!fallbackReason.isNullOrBlank()) {
            editor.putString(KEY_DECODE_AUTO_FALLBACK_REASON, fallbackReason)
        }
        editor.apply()
    }

    fun getLastFailedHwEmbedItemId(): String? =
        getActiveServer()?.lastFailedHwEmbedItemId ?: prefs.getString(KEY_LAST_FAILED_HW_EMBED_ITEM, null)

    fun setLastFailedHwEmbedItemId(itemId: String?) {
        val active = getActiveServer()
        if (active != null) {
            updateServer(active.id) { it.copy(lastFailedHwEmbedItemId = itemId?.takeIf { s -> s.isNotBlank() }) }
            return
        }
        val editor = prefs.edit()
        if (itemId.isNullOrBlank()) {
            editor.remove(KEY_LAST_FAILED_HW_EMBED_ITEM)
        } else {
            editor.putString(KEY_LAST_FAILED_HW_EMBED_ITEM, itemId)
        }
        editor.apply()
    }

    /**
     * One-time migration on 0.1.5 first launch: clears legacy auto-fallback memory left by
     * 0.1.3 / 0.1.4's false-positive 3s timer, while preserving explicit user selections.
     */
    fun migrateAutoFallbackFor015() {
        if (prefs.getBoolean(KEY_FALLBACK_MIGRATED_015, false)) return
        val editor = prefs.edit().putBoolean(KEY_FALLBACK_MIGRATED_015, true)
        if (!prefs.getBoolean(KEY_DECODE_MODE_USER_SET, false)) {
            editor.remove(KEY_DECODE_AUTO_FALLBACK)
            editor.remove(KEY_DECODE_AUTO_FALLBACK_REASON)
            editor.remove(KEY_DECODE_MODE)
            editor.remove(KEY_LAST_FAILED_HW_EMBED_ITEM)
        }
        editor.apply()
    }

    // --- Global UI / player preferences ---

    fun isPlaybackSpeedVisible(): Boolean = prefs.getBoolean(KEY_SHOW_PLAYBACK_SPEED, true)

    fun setPlaybackSpeedVisible(visible: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_PLAYBACK_SPEED, visible).apply()
    }

    fun isLocalProxyEnabled(): Boolean =
        prefs.getBoolean(KEY_LOCAL_PROXY_ENABLED, true)

    fun setLocalProxyEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCAL_PROXY_ENABLED, enabled).apply()
    }

    fun isDiagnosticsEnabled(): Boolean =
        prefs.getBoolean(KEY_DIAGNOSTICS_ENABLED, false)

    fun setDiagnosticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DIAGNOSTICS_ENABLED, enabled).apply()
    }

    fun getVideoAspectModeId(): String =
        prefs.getString(KEY_VIDEO_ASPECT_MODE, "fit") ?: "fit"

    fun setVideoAspectModeId(modeId: String) {
        prefs.edit().putString(KEY_VIDEO_ASPECT_MODE, modeId).apply()
    }

    fun getLastUpdateCheckMs(): Long =
        prefs.getLong(KEY_LAST_UPDATE_CHECK_MS, 0L)

    fun setLastUpdateCheckMs(ms: Long) {
        prefs.edit().putLong(KEY_LAST_UPDATE_CHECK_MS, ms).apply()
    }

    // 0.5.7 改回默认关：Android MediaCodec 硬解下 decoder+vo 丢帧会导致解码管线卡顿成慢动作；仅软解模式生效
    fun isSpeedFramedropDecoderEnabled(): Boolean =
        prefs.getBoolean(KEY_SPEED_FRAMEDROP_DECODER, false)

    fun setSpeedFramedropDecoderEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SPEED_FRAMEDROP_DECODER, enabled).apply()
    }

    fun isSpeedDisplayDesyncEnabled(): Boolean =
        prefs.getBoolean(KEY_SPEED_DISPLAY_DESYNC, false)

    fun setSpeedDisplayDesyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SPEED_DISPLAY_DESYNC, enabled).apply()
    }

    fun getDoubleTapSeekSeconds(): Int {
        val raw = prefs.getInt(KEY_DOUBLE_TAP_SEEK_SECONDS, DEFAULT_DOUBLE_TAP_SEEK_SECONDS)
        return if (raw in ALLOWED_DOUBLE_TAP_SEEK_SECONDS) raw else DEFAULT_DOUBLE_TAP_SEEK_SECONDS
    }

    fun setDoubleTapSeekSeconds(seconds: Int) {
        val clean = if (seconds in ALLOWED_DOUBLE_TAP_SEEK_SECONDS) seconds else DEFAULT_DOUBLE_TAP_SEEK_SECONDS
        prefs.edit().putInt(KEY_DOUBLE_TAP_SEEK_SECONDS, clean).apply()
    }

    fun isPlayerMaxCacheEnabled(): Boolean =
        prefs.getBoolean(KEY_PLAYER_MAX_CACHE_ENABLED, false)

    fun setPlayerMaxCacheEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_PLAYER_MAX_CACHE_ENABLED, enabled).apply()
    }

    fun getPlayerMaxCacheWifiMb(): Int {
        val raw = prefs.getInt(KEY_PLAYER_MAX_CACHE_WIFI_MB, DEFAULT_PLAYER_MAX_CACHE_WIFI_MB)
        return if (raw in ALLOWED_PLAYER_MAX_CACHE_MB) raw else DEFAULT_PLAYER_MAX_CACHE_WIFI_MB
    }

    fun setPlayerMaxCacheWifiMb(mb: Int) {
        val clean = if (mb in ALLOWED_PLAYER_MAX_CACHE_MB) mb else DEFAULT_PLAYER_MAX_CACHE_WIFI_MB
        prefs.edit().putInt(KEY_PLAYER_MAX_CACHE_WIFI_MB, clean).apply()
    }

    fun getPlayerMaxCacheMobileMb(): Int {
        val raw = prefs.getInt(KEY_PLAYER_MAX_CACHE_MOBILE_MB, DEFAULT_PLAYER_MAX_CACHE_MOBILE_MB)
        return if (raw in ALLOWED_PLAYER_MAX_CACHE_MB) raw else DEFAULT_PLAYER_MAX_CACHE_MOBILE_MB
    }

    fun setPlayerMaxCacheMobileMb(mb: Int) {
        val clean = if (mb in ALLOWED_PLAYER_MAX_CACHE_MB) mb else DEFAULT_PLAYER_MAX_CACHE_MOBILE_MB
        prefs.edit().putInt(KEY_PLAYER_MAX_CACHE_MOBILE_MB, clean).apply()
    }

    fun getCategorySortOption(): CategorySortOption {
        val name = prefs.getString(KEY_CATEGORY_SORT_OPTION, null)
        return CategorySortOption.entries.firstOrNull { it.name == name } ?: CategorySortOption.DATE_CREATED
    }

    fun isCategorySortDescending(): Boolean =
        prefs.getBoolean(KEY_CATEGORY_SORT_DESCENDING, getCategorySortOption().defaultDescending)

    fun setCategorySort(option: CategorySortOption, descending: Boolean) {
        prefs.edit()
            .putString(KEY_CATEGORY_SORT_OPTION, option.name)
            .putBoolean(KEY_CATEGORY_SORT_DESCENDING, descending)
            .apply()
        _categorySortFlow.value = option to descending
    }

    private fun migrateLegacySessionIfNeeded() {
        val rawServers = prefs.getString(KEY_SERVERS_JSON, null)
        if (!rawServers.isNullOrBlank()) return
        val legacyToken = prefs.getString(KEY_TOKEN, null)
        val legacyUserId = prefs.getString(KEY_USER_ID, null)
        if (legacyToken.isNullOrBlank() || legacyUserId.isNullOrBlank()) return
        val legacyUsername = prefs.getString(KEY_USERNAME, "") ?: ""
        val gallery = ServerProfile(
            id = ServerProfile.GALLERY_SERVER_ID,
            name = "流光画廊",
            serverName = "流光画廊",
            serverType = "emby",
            urls = listOf(ServerProfile.GALLERY_BASE_URL),
            accessToken = legacyToken,
            userId = legacyUserId,
            username = legacyUsername,
            decodeModeId = prefs.getString(KEY_DECODE_MODE, "hw_embed") ?: "hw_embed",
            decodeModeUserSelected = prefs.getBoolean(KEY_DECODE_MODE_USER_SET, false),
            decodeAutoFallback = prefs.getBoolean(KEY_DECODE_AUTO_FALLBACK, false),
            decodeAutoFallbackReason = prefs.getString(KEY_DECODE_AUTO_FALLBACK_REASON, null),
            lastFailedHwEmbedItemId = prefs.getString(KEY_LAST_FAILED_HW_EMBED_ITEM, null),
        )
        prefs.edit()
            .putString(KEY_SERVERS_JSON, json.encodeToString(listOf(gallery)))
            .putString(KEY_ACTIVE_SERVER_ID, gallery.id)
            .apply()
    }

    private fun reloadFlows() {
        val raw = prefs.getString(KEY_SERVERS_JSON, null)
        val parsed = if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString<List<ServerProfile>>(raw) }.getOrDefault(emptyList())
        }
        val activeId = prefs.getString(KEY_ACTIVE_SERVER_ID, null)
        val active = parsed.firstOrNull { it.id == activeId } ?: parsed.firstOrNull()
        _serversFlow.value = parsed
        _activeServerFlow.value = active
    }

    private fun persistServers(servers: List<ServerProfile>, activeId: String?) {
        val resolvedActive = servers.firstOrNull { it.id == activeId } ?: servers.firstOrNull()
        val editor = prefs.edit().putString(KEY_SERVERS_JSON, json.encodeToString(servers))
        if (resolvedActive != null) {
            editor.putString(KEY_ACTIVE_SERVER_ID, resolvedActive.id)
        } else {
            editor.remove(KEY_ACTIVE_SERVER_ID)
        }
        editor.apply()
        _serversFlow.value = servers
        _activeServerFlow.value = resolvedActive
    }

    companion object {
        private const val PREFS_NAME = "liuguang_player_session"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_SERVERS_JSON = "servers_json_v1"
        private const val KEY_ACTIVE_SERVER_ID = "active_server_id"
        private const val KEY_TOKEN = "access_token"
        private const val KEY_USER_ID = "user_id"
        private const val KEY_USERNAME = "username"
        private const val KEY_DECODE_MODE = "decode_mode"
        private const val KEY_DECODE_MODE_USER_SET = "decode_mode_user_set"
        private const val KEY_DECODE_AUTO_FALLBACK = "decode_auto_fallback"
        private const val KEY_DECODE_AUTO_FALLBACK_REASON = "decode_auto_fallback_reason"
        private const val KEY_LAST_FAILED_HW_EMBED_ITEM = "last_failed_hw_embed_item"
        private const val KEY_FALLBACK_MIGRATED_015 = "fallback_migrated_015"
        private const val KEY_SHOW_PLAYBACK_SPEED = "show_playback_speed"
        private const val KEY_LOCAL_PROXY_ENABLED = "local_proxy_enabled"
        private const val KEY_DIAGNOSTICS_ENABLED = "diagnostics_enabled"
        private const val KEY_VIDEO_ASPECT_MODE = "video_aspect_mode"
        private const val KEY_LAST_UPDATE_CHECK_MS = "last_update_check_ms"
        private const val KEY_SPEED_FRAMEDROP_DECODER = "speed_framedrop_decoder"
        private const val KEY_SPEED_DISPLAY_DESYNC = "speed_display_desync"
        private const val KEY_DOUBLE_TAP_SEEK_SECONDS = "double_tap_seek_seconds"
        private const val KEY_PLAYER_MAX_CACHE_ENABLED = "player_max_cache_enabled"
        private const val KEY_PLAYER_MAX_CACHE_WIFI_MB = "player_max_cache_wifi_mb"
        private const val KEY_PLAYER_MAX_CACHE_MOBILE_MB = "player_max_cache_mobile_mb"
        private const val KEY_CATEGORY_SORT_OPTION = "category_sort_option"
        private const val KEY_CATEGORY_SORT_DESCENDING = "category_sort_descending"
        const val DEFAULT_DOUBLE_TAP_SEEK_SECONDS = 10
        val ALLOWED_DOUBLE_TAP_SEEK_SECONDS = listOf(3, 5, 10)
        const val DEFAULT_PLAYER_MAX_CACHE_WIFI_MB = 500
        const val DEFAULT_PLAYER_MAX_CACHE_MOBILE_MB = 150
        val ALLOWED_PLAYER_MAX_CACHE_MB = listOf(150, 300, 500, 1024, 2048, 4096)

        fun formatPlayerCacheMb(mb: Int): String = when {
            mb >= 1024 && mb % 1024 == 0 -> "${mb / 1024}G"
            else -> "${mb}M"
        }
    }
}
