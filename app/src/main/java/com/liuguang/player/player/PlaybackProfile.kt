package com.liuguang.player.player

import com.liuguang.player.data.MediaSource
import com.liuguang.player.data.QualityLimitOption
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PlaybackInfoRequestBody(
    @SerialName("UserId") val userId: String,
    @SerialName("MaxStreamingBitrate") val maxStreamingBitrate: Long,
    @SerialName("AutoOpenLiveStream") val autoOpenLiveStream: Boolean = true,
    @SerialName("DeviceProfile") val deviceProfile: EmbyDeviceProfile,
)

@Serializable
data class EmbyDeviceProfile(
    @SerialName("Name") val name: String = "LiuguangPlayer",
    @SerialName("MaxStreamingBitrate") val maxStreamingBitrate: Long = DEFAULT_ORIGINAL_BITRATE,
    @SerialName("MaxStaticBitrate") val maxStaticBitrate: Long = DEFAULT_ORIGINAL_BITRATE,
    @SerialName("DirectPlayProfiles") val directPlayProfiles: List<DirectPlayProfile>,
    @SerialName("TranscodingProfiles") val transcodingProfiles: List<TranscodingProfile>,
    @SerialName("SubtitleProfiles") val subtitleProfiles: List<SubtitleProfile>,
) {
    companion object {
        const val DEFAULT_ORIGINAL_BITRATE = 140_000_000L

        /**
         * Declares libmpv's broad native playback capabilities so Emby/Jellyfin servers
         * prefer DirectPlay/DirectStream and never burn PGS/ASS/SRT subtitles into video.
         */
        fun forMpv(qualityLimit: QualityLimitOption = QualityLimitOption.ORIGINAL): EmbyDeviceProfile {
            val bitrate = if (qualityLimit.bitrateBps > 0L) qualityLimit.bitrateBps else DEFAULT_ORIGINAL_BITRATE
            return EmbyDeviceProfile(
                maxStreamingBitrate = bitrate,
                maxStaticBitrate = bitrate,
                directPlayProfiles = listOf(
                    DirectPlayProfile(
                        container = "mkv,mp4,mov,ts,m2ts,avi,webm,flv,m4v,wmv",
                        type = "Video",
                        videoCodec = "h264,hevc,h265,av1,vp9,vp8,mpeg4,mpeg2video",
                        audioCodec = "aac,ac3,eac3,dts,truehd,flac,opus,mp3,vorbis,pcm",
                    ),
                ),
                transcodingProfiles = listOf(
                    TranscodingProfile(
                        container = "ts",
                        type = "Video",
                        videoCodec = "h264",
                        audioCodec = "aac,ac3,mp3",
                        protocol = "hls",
                        context = "Streaming",
                    ),
                ),
                subtitleProfiles = listOf(
                    SubtitleProfile(format = "srt", method = "External"),
                    SubtitleProfile(format = "subrip", method = "External"),
                    SubtitleProfile(format = "ass", method = "External"),
                    SubtitleProfile(format = "ssa", method = "External"),
                    SubtitleProfile(format = "vtt", method = "External"),
                    SubtitleProfile(format = "srt", method = "Embed"),
                    SubtitleProfile(format = "subrip", method = "Embed"),
                    SubtitleProfile(format = "ass", method = "Embed"),
                    SubtitleProfile(format = "ssa", method = "Embed"),
                    SubtitleProfile(format = "pgs", method = "Embed"),
                    SubtitleProfile(format = "pgssub", method = "Embed"),
                    SubtitleProfile(format = "dvdsub", method = "Embed"),
                    SubtitleProfile(format = "dvbsub", method = "Embed"),
                    SubtitleProfile(format = "mov_text", method = "Embed"),
                ),
            )
        }
    }
}

@Serializable
data class DirectPlayProfile(
    @SerialName("Container") val container: String,
    @SerialName("Type") val type: String,
    @SerialName("VideoCodec") val videoCodec: String,
    @SerialName("AudioCodec") val audioCodec: String,
)

@Serializable
data class TranscodingProfile(
    @SerialName("Container") val container: String,
    @SerialName("Type") val type: String,
    @SerialName("VideoCodec") val videoCodec: String,
    @SerialName("AudioCodec") val audioCodec: String,
    @SerialName("Protocol") val protocol: String,
    @SerialName("Context") val context: String,
)

@Serializable
data class SubtitleProfile(
    @SerialName("Format") val format: String,
    @SerialName("Method") val method: String,
)

data class ResolvedStreamUrl(
    val url: String,
    val isTranscoding: Boolean,
    val baseTranscodingUrl: String? = null,
)

object PlaybackStreamResolver {
    /**
     * Resolves the playback URL for a [MediaSource]:
     * - If qualityLimit is set AND source bitrate exceeds it AND server provided a TranscodingUrl -> HLS transcode.
     * - Else if DirectPlay or DirectStream is allowed -> DirectStreamUrl or static /Videos/{itemId}/stream.
     * - Else if server provided TranscodingUrl -> HLS transcode.
     */
    fun resolve(
        baseUrl: String,
        itemId: String,
        mediaSource: MediaSource,
        playSessionId: String,
        token: String,
        qualityLimit: QualityLimitOption = QualityLimitOption.ORIGINAL,
        startTimeTicks: Long = 0L,
    ): ResolvedStreamUrl {
        val cleanBase = baseUrl.trimEnd('/')
        val transcodeRaw = mediaSource.transcodingUrl?.trim().orEmpty()
        val exceedsBitrateCap = shouldTranscodeForBitrateCap(mediaSource.bitrate, qualityLimit)

        val directAllowed = mediaSource.supportsDirectPlay || mediaSource.supportsDirectStream
        val mustTranscode = (!directAllowed && transcodeRaw.isNotEmpty()) ||
            (exceedsBitrateCap && transcodeRaw.isNotEmpty())

        if (mustTranscode) {
            val fullBase = resolveAbsoluteUrl(cleanBase, transcodeRaw, token)
            val withStart = if (startTimeTicks > 0L) {
                withStartTimeTicks(fullBase, startTimeTicks)
            } else {
                fullBase
            }
            return ResolvedStreamUrl(
                url = withStart,
                isTranscoding = true,
                baseTranscodingUrl = fullBase,
            )
        }

        val directRaw = mediaSource.directStreamUrl?.trim().orEmpty()
        if (directRaw.isNotEmpty()) {
            return ResolvedStreamUrl(
                url = resolveAbsoluteUrl(cleanBase, directRaw, token),
                isTranscoding = false,
            )
        }

        val sb = StringBuilder("$cleanBase/Videos/$itemId/stream?static=true&MediaSourceId=${mediaSource.id}")
        if (playSessionId.isNotBlank()) {
            sb.append("&PlaySessionId=").append(playSessionId)
        }
        if (token.isNotBlank()) {
            sb.append("&api_key=").append(token)
        }
        return ResolvedStreamUrl(
            url = sb.toString(),
            isTranscoding = false,
        )
    }

    fun shouldTranscodeForBitrateCap(
        sourceBitrateBps: Long?,
        qualityLimit: QualityLimitOption,
    ): Boolean {
        val capBps = qualityLimit.bitrateBps
        if (capBps <= 0L) return false
        val src = sourceBitrateBps ?: return false
        return src > capBps
    }

    /**
     * Replaces or appends StartTimeTicks on a transcoding HLS URL for seeking.
     */
    fun withStartTimeTicks(transcodingUrl: String, startTimeTicks: Long): String {
        val clamped = startTimeTicks.coerceAtLeast(0L)
        val regex = Regex("""([?&])StartTimeTicks=\d+""", RegexOption.IGNORE_CASE)
        if (regex.containsMatchIn(transcodingUrl)) {
            return regex.replace(transcodingUrl, "$1StartTimeTicks=$clamped")
        }
        val sep = if (transcodingUrl.contains('?')) '&' else '?'
        return "$transcodingUrl${sep}StartTimeTicks=$clamped"
    }

    private fun resolveAbsoluteUrl(cleanBase: String, raw: String, token: String): String {
        val full = if (raw.startsWith("http://", ignoreCase = true) ||
            raw.startsWith("https://", ignoreCase = true)
        ) {
            raw
        } else {
            "$cleanBase${if (raw.startsWith("/")) raw else "/$raw"}"
        }
        return if (full.contains("api_key=", ignoreCase = true) || token.isBlank()) {
            full
        } else {
            val sep = if (full.contains('?')) '&' else '?'
            "$full${sep}api_key=$token"
        }
    }
}
