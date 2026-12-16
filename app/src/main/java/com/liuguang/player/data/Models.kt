package com.liuguang.player.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class AuthRequest(
    @SerialName("Username") val username: String,
    @SerialName("Pw") val pw: String,
)

@Serializable
data class AuthResponse(
    @SerialName("AccessToken") val accessToken: String = "",
    @SerialName("User") val user: EmbyUser = EmbyUser(),
)

@Serializable
data class EmbyUser(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
)

@Serializable
data class ItemsResponse(
    @SerialName("Items") val items: List<EmbyItem> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0,
)

@Serializable
data class LibraryItemCounts(
    @SerialName("MovieCount") val movieCount: Int = 0,
    @SerialName("SeriesCount") val seriesCount: Int = 0,
    @SerialName("EpisodeCount") val episodeCount: Int = 0,
)

data class LibraryProbeSnapshot(
    val movieCount: Int = 0,
    val seriesCount: Int = 0,
    val episodeCount: Int = 0,
    val latestItemId: String = "",
) {
    val fingerprint: String
        get() = "$movieCount:$seriesCount:$episodeCount:$latestItemId"
}

@Serializable
data class SystemPublicInfo(
    @SerialName("ServerName") val serverName: String = "",
    @SerialName("Version") val version: String = "",
    @SerialName("ProductName") val productName: String = "",
    @SerialName("Id") val id: String = "",
) {
    val detectedServerType: String
        get() = when {
            productName.contains("jellyfin", ignoreCase = true) -> "jellyfin"
            productName.contains("emby", ignoreCase = true) -> "emby"
            else -> "emby"
        }
}

@Serializable
data class EmbyChapter(
    @SerialName("StartPositionTicks") val startPositionTicks: Long = 0L,
    @SerialName("Name") val name: String? = null,
    @SerialName("MarkerType") val markerType: String? = null,
)

@Serializable
data class EmbyNameId(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
)

@Serializable
data class EmbyPerson(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Role") val role: String? = null,
    @SerialName("Type") val type: String? = null,
    @SerialName("PrimaryImageTag") val primaryImageTag: String? = null,
)

@Serializable
data class EmbyItem(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("OriginalTitle") val originalTitle: String? = null,
    @SerialName("Type") val type: String = "",
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("IsFolder") val isFolder: Boolean = false,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeriesPrimaryImageTag") val seriesPrimaryImageTag: String? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("PremiereDate") val premiereDate: String? = null,
    @SerialName("CommunityRating") val communityRating: Double? = null,
    @SerialName("CriticRating") val criticRating: Double? = null,
    @SerialName("OfficialRating") val officialRating: String? = null,
    @SerialName("PrimaryImageAspectRatio") val primaryImageAspectRatio: Double? = null,
    @SerialName("Overview") val overview: String? = null,
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("Studios") val studios: List<EmbyNameId> = emptyList(),
    @SerialName("People") val people: List<EmbyPerson> = emptyList(),
    @SerialName("Tags") val tags: List<String> = emptyList(),
    @SerialName("Taglines") val taglines: List<String> = emptyList(),
    @SerialName("ProviderIds") val providerIds: Map<String, String> = emptyMap(),
    @SerialName("UserData") val userData: UserData? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("MediaStreams") val mediaStreams: List<MediaStream> = emptyList(),
    @SerialName("Chapters") val chapters: List<EmbyChapter> = emptyList(),
) {
    val isPlayableMedia: Boolean
        get() = mediaSources.isNotEmpty() &&
            (type.equals("Movie", ignoreCase = true) ||
                type.equals("Episode", ignoreCase = true) ||
                type.equals("Video", ignoreCase = true))
}

@Serializable
data class UserData(
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long = 0L,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("IsFavorite") val isFavorite: Boolean = false,
)

@Serializable
data class SearchHintsResponse(
    @SerialName("SearchHints") val searchHints: List<SearchHint> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0,
)

@Serializable
data class SearchHint(
    @SerialName("ItemId") val itemId: String = "",
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    @SerialName("Type") val type: String = "",
    @SerialName("IsFolder") val isFolder: Boolean = false,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("Series") val series: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("PrimaryImageTag") val primaryImageTag: String? = null,
) {
    val resolvedId: String get() = itemId.ifBlank { id }
}

@Serializable
data class PlaybackInfoResponse(
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("PlaySessionId") val playSessionId: String = "",
)

@Serializable
data class MediaSource(
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String? = null,
    @SerialName("Path") val path: String? = null,
    @SerialName("Container") val container: String? = null,
    @SerialName("Size") val size: Long? = null,
    @SerialName("Bitrate") val bitrate: Long? = null,
    @SerialName("SupportsDirectPlay") val supportsDirectPlay: Boolean = true,
    @SerialName("SupportsDirectStream") val supportsDirectStream: Boolean = true,
    @SerialName("SupportsTranscoding") val supportsTranscoding: Boolean = false,
    @SerialName("DirectStreamUrl") val directStreamUrl: String? = null,
    @SerialName("TranscodingUrl") val transcodingUrl: String? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("MediaStreams") val mediaStreams: List<MediaStream> = emptyList(),
) {
    fun displayLabel(index: Int = 0): String {
        val video = mediaStreams.firstOrNull { it.type.equals("Video", ignoreCase = true) }
        val res = when {
            (video?.width ?: 0) >= 3800 || (video?.height ?: 0) >= 2100 -> "4K"
            (video?.height ?: 0) >= 1000 -> "1080P"
            (video?.height ?: 0) >= 700 -> "720P"
            else -> null
        }
        val bitrateStr = bitrate?.takeIf { it > 0L }?.let {
            String.format(java.util.Locale.US, "%.1fM", it / 1_000_000.0)
        }
        val baseName = name?.trim().orEmpty().ifBlank {
            path?.substringAfterLast('/')?.substringAfterLast('\\')?.substringBeforeLast('.')?.trim().orEmpty()
        }
        val tags = listOfNotNull(
            res,
            video?.codec?.uppercase()?.takeIf { it.isNotBlank() },
            bitrateStr,
            container?.uppercase()?.takeIf { it.isNotBlank() },
        ).distinct()
        val suffix = tags.joinToString(" · ")
        return when {
            baseName.isNotBlank() && suffix.isNotBlank() -> "$baseName ($suffix)"
            baseName.isNotBlank() -> baseName
            suffix.isNotBlank() -> suffix
            else -> "版本 #${index + 1}"
        }
    }
}

@Serializable
data class MediaStream(
    @SerialName("Type") val type: String = "",
    @SerialName("Index") val index: Int = 0,
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Language") val language: String? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Height") val height: Int? = null,
    @SerialName("VideoRange") val videoRange: String? = null,
    @SerialName("VideoRangeType") val videoRangeType: String? = null,
    @SerialName("AverageFrameRate") val averageFrameRate: Double? = null,
    @SerialName("RealFrameRate") val realFrameRate: Double? = null,
    @SerialName("IsExternal") val isExternal: Boolean = false,
    @SerialName("IsDefault") val isDefault: Boolean = false,
    @SerialName("DeliveryUrl") val deliveryUrl: String? = null,
)

@Serializable
data class PlaybackReportRequest(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String,
    @SerialName("PlaySessionId") val playSessionId: String,
    @SerialName("PositionTicks") val positionTicks: Long,
    @SerialName("IsPaused") val isPaused: Boolean = false,
)

@Serializable
data class ErrorDetailResponse(
    @SerialName("detail") val detail: String? = null,
    @SerialName("Message") val message: String? = null,
    @SerialName("message") val lowerMessage: String? = null,
)

data class ExternalSubtitleSpec(
    val url: String,
    val title: String,
    val language: String?,
)
