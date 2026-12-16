package com.liuguang.player.data

import kotlinx.serialization.Serializable
import java.net.URI

enum class QualityLimitOption(val mbps: Int, val label: String) {
    ORIGINAL(0, "原画"),
    MBPS_20(20, "20M"),
    MBPS_10(10, "10M"),
    MBPS_6(6, "6M"),
    MBPS_3(3, "3M");

    val bitrateBps: Long
        get() = if (mbps <= 0) 0L else mbps.toLong() * 1_000_000L

    companion object {
        fun fromMbps(mbps: Int): QualityLimitOption =
            entries.firstOrNull { it.mbps == mbps } ?: ORIGINAL
    }
}

@Serializable
data class ServerProfile(
    val id: String,
    val name: String,
    val serverName: String = "",
    val serverType: String = "emby",
    val serverVersion: String = "",
    val urls: List<String>,
    val activeUrlIndex: Int = 0,
    val lockedUrlIndex: Int? = null,
    val accessToken: String = "",
    val userId: String = "",
    val username: String = "",
    val maxBitrateMbps: Int = 0,
    val decodeModeId: String = "hw_embed",
    val decodeModeUserSelected: Boolean = false,
    val decodeAutoFallback: Boolean = false,
    val decodeAutoFallbackReason: String? = null,
    val lastFailedHwEmbedItemId: String? = null,
    val lastLatencyCheckMs: Long = 0L,
    val lastMeasuredLatencyMs: Map<String, Long> = emptyMap(),
    val iconUrl: String? = null,
) {
    val activeUrl: String
        get() {
            if (urls.isEmpty()) return ""
            val idx = (lockedUrlIndex ?: activeUrlIndex).coerceIn(0, urls.lastIndex)
            return urls[idx].trimEnd('/')
        }

    val displayName: String
        get() {
            val remark = name.trim()
            val srvName = serverName.trim()
            val cleanUser = username.trim()
            val validRemark = remark.takeIf { it.isNotBlank() && (cleanUser.isEmpty() || !it.equals(cleanUser, ignoreCase = true)) }
            if (!validRemark.isNullOrBlank()) return validRemark
            if (srvName.isNotBlank()) return srvName
            if (isGallery) return "流光画廊"
            return extractHost(activeUrl).ifBlank { remark.ifBlank { "Emby 服务器" } }
        }

    val isGallery: Boolean
        get() = isGalleryUrl(activeUrl) || urls.any { isGalleryUrl(it) }

    val hasValidSession: Boolean
        get() = accessToken.isNotBlank() && userId.isNotBlank() && activeUrl.isNotBlank()

    val activeUrlLatencyMs: Long?
        get() = lastMeasuredLatencyMs[activeUrl]

    // 画廊自家服一律原画直放；第三方 Emby 服支持按服保存画质上限（弱网/大码率转码兜底）
    val qualityLimit: QualityLimitOption
        get() = if (isGallery) QualityLimitOption.ORIGINAL else QualityLimitOption.fromMbps(maxBitrateMbps)

    companion object {
        const val GALLERY_SERVER_ID = "gallery"
        const val GALLERY_HOST = "jf.dqx99999.shop"
        const val GALLERY_BASE_URL = "https://jf.dqx99999.shop"
        const val GALLERY_LINE2_HOST = "line2.dqx99999.shop"
        const val GALLERY_LINE2_URL = "https://line2.dqx99999.shop"

        // 默认主线路，白线可在“线路”里一键切换；若需改为默认白线只改此常量
        const val DEFAULT_PREFER_LINE2 = false

        fun isGalleryUrl(rawUrl: String): Boolean {
            val host = extractHost(rawUrl)
            return host.equals(GALLERY_HOST, ignoreCase = true) ||
                host.equals(GALLERY_LINE2_HOST, ignoreCase = true)
        }

        fun isGalleryLine2Url(rawUrl: String): Boolean =
            extractHost(rawUrl).equals(GALLERY_LINE2_HOST, ignoreCase = true)

        fun galleryRouteDisplayName(rawUrl: String): String = when {
            extractHost(rawUrl).equals(GALLERY_HOST, ignoreCase = true) -> "主线路"
            extractHost(rawUrl).equals(GALLERY_LINE2_HOST, ignoreCase = true) -> "白线"
            else -> rawUrl
        }

        fun extractHost(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            return try {
                val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
                URI(withScheme).host.orEmpty().lowercase()
            } catch (_: Exception) {
                ""
            }
        }

        fun extractHostPortKey(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return ""
            return try {
                val withScheme = if (trimmed.contains("://")) trimmed else "https://$trimmed"
                val uri = URI(withScheme)
                val host = uri.host.orEmpty().lowercase()
                if (host.isBlank()) return ""
                val port = when {
                    uri.port > 0 -> uri.port
                    uri.scheme.equals("http", ignoreCase = true) -> 80
                    else -> 443
                }
                "$host:$port"
            } catch (_: Exception) {
                ""
            }
        }
    }
}

/**
 * Central feature gate distinguishing Liuguang Gallery-only features from generic Emby features.
 */
object GalleryFeatureGate {
    fun enableWatchParty(profile: ServerProfile?): Boolean = profile?.isGallery == true
    fun enableLgHeaders(profile: ServerProfile?): Boolean = profile?.isGallery == true
    fun enableDetailPlaybackPrefetch(profile: ServerProfile?): Boolean = profile?.isGallery == true
    fun enablePublicInfoPrewarm(profile: ServerProfile?): Boolean = profile?.isGallery == true
    fun enableResumePrefetchTrigger(profile: ServerProfile?): Boolean = profile?.isGallery == true
    fun enableTelegramProfile(profile: ServerProfile?): Boolean = profile?.isGallery == true
}

/**
 * 0.2.1.2 画廊白线资格与自动回退策略（可单测）。
 */
object GalleryRoutePolicy {
    const val ME_CACHE_TTL_MS = 24L * 60L * 60L * 1000L

    fun applyLine2Entitlement(profile: ServerProfile, hasLine2: Boolean): ServerProfile {
        if (!profile.isGallery) return profile
        return if (hasLine2) {
            val newUrls = listOf(ServerProfile.GALLERY_BASE_URL, ServerProfile.GALLERY_LINE2_URL)
            val defaultIdx = if (ServerProfile.DEFAULT_PREFER_LINE2) 1 else 0
            val keptLocked = profile.lockedUrlIndex?.coerceIn(0, newUrls.lastIndex)
            val nextActive = keptLocked ?: if (profile.urls.size >= 2) {
                profile.activeUrlIndex.coerceIn(0, newUrls.lastIndex)
            } else {
                defaultIdx
            }
            profile.copy(
                urls = newUrls,
                activeUrlIndex = nextActive,
                lockedUrlIndex = keptLocked,
            )
        } else {
            profile.copy(
                urls = listOf(ServerProfile.GALLERY_BASE_URL),
                activeUrlIndex = 0,
                lockedUrlIndex = null,
            )
        }
    }

    fun isLine2NotWhitelistedError(statusCode: Int, responseBody: String): Boolean =
        statusCode == 403 && responseBody.contains("line2_not_whitelisted", ignoreCase = true)

    fun fallbackToMainLine(profile: ServerProfile): ServerProfile {
        if (!profile.isGallery) return profile
        return profile.copy(
            urls = listOf(ServerProfile.GALLERY_BASE_URL),
            activeUrlIndex = 0,
            lockedUrlIndex = null,
        )
    }
}
