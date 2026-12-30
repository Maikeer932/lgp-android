package com.liuguang.player.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.extractor.DefaultExtractorsFactory
import com.liuguang.player.data.ExternalSubtitleSpec
import com.liuguang.player.data.SubtitleSelector
import com.liuguang.player.data.TrackOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.max

enum class DecodeMode(
    val id: String,
    val label: String,
    val note: String?,
    val hwdec: String,
    val vo: String,
) {
    HW_EMBED(
        id = "hw_embed",
        label = "硬解+（默认，更省电）",
        note = "Media3 原生硬解",
        hwdec = "media3-hw",
        vo = "surface",
    ),
    HW_COPY(
        id = "hw_copy",
        label = "硬解（兼容）",
        note = null,
        hwdec = "media3-hw",
        vo = "surface",
    ),
    SW(
        id = "sw",
        label = "软解",
        note = null,
        hwdec = "media3-sw",
        vo = "surface",
    );

    companion object {
        fun fromId(id: String?): DecodeMode =
            entries.firstOrNull { it.id == id } ?: HW_EMBED
    }
}

data class StartupTiming(
    val tapElapsedMs: Long = 0L,
    val playbackInfoOkMs: Long? = null,
    val loadfileMs: Long? = null,
    val fileLoadedMs: Long? = null,
    val firstFrameMs: Long? = null,
    val fromPrefetch: Boolean = false,
    val warmMpv: Boolean = false,
)

data class PlayerDiagnostics(
    val hwdecCurrent: String = "-",
    val videoCodec: String = "-",
    val width: Int = 0,
    val height: Int = 0,
    val containerFps: Double = 0.0,
    val estimatedVfFps: Double = 0.0,
    val avsync: Double = 0.0,
    val currentAo: String = "-",
    val audioSampleRate: Int = 0,
    val frameDropCount: Int = 0,
    val decoderFrameDropCount: Int = 0,
    val cacheDurationSec: Double = 0.0,
    val cacheSpeedBytesPerSec: Double = 0.0,
    val pssMb: Double = 0.0,
    val forwardCacheMb: Double = 0.0,
    val backwardCacheMb: Double = 0.0,
    val deviceModel: String = Build.MODEL ?: "Unknown",
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
)

data class PlayerState(
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val isReady: Boolean = false,
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val subtitleTracks: List<TrackOption> = emptyList(),
    val audioTracks: List<TrackOption> = emptyList(),
    val selectedSubtitleId: Int? = null,
    val selectedAudioId: Int? = null,
    val decodeMode: DecodeMode = DecodeMode.HW_EMBED,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val videoAspect: Double = 0.0,
    val playbackSpeed: Double = 1.0,
    val overlaySubtitleText: String = "",
    val startupTiming: StartupTiming = StartupTiming(),
    val lastEndFileError: Int? = null,
    val eofSeq: Int = 0,
    val voInitErrorDetected: Boolean = false,
    val errorMessage: String? = null,
)

@OptIn(UnstableApi::class)
class PlayerController(
    context: Context,
    initialDecodeMode: DecodeMode = DecodeMode.HW_EMBED,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var exoPlayer: ExoPlayer? = null
    private var bandwidthMeter: DefaultBandwidthMeter? = null
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
    private val httpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)

    @Volatile
    private var released = false
    private var attachedSurface: Surface? = null
    private var miniWindowFillCropping = false
    private var currentDecodeMode: DecodeMode = initialDecodeMode
    private var lastLoadedUrl: String? = null
    private var lastAuthHeader: String = ""
    private var pendingExternalSubs: List<ExternalSubtitleSpec> = emptyList()
    private var appliedExternalSubUrls: List<String> = emptyList()
    private var defaultSubApplied = false
    private var startupItemId: String = ""
    private var stateListener: ((PlayerState) -> Unit)? = null

    private data class TrackRef(
        val mediaTrackGroup: androidx.media3.common.TrackGroup,
        val trackIndex: Int,
    )

    private val subtitleTrackRefs = LinkedHashMap<Int, TrackRef>()
    private val audioTrackRefs = LinkedHashMap<Int, TrackRef>()

    @Volatile
    private var cachedDiagnostics: PlayerDiagnostics = PlayerDiagnostics()

    @Volatile
    private var cachedBufferedEndSec: Double = 0.0

    @Volatile
    private var cachedSpeedBytesPerSec: Double = 0.0

    private val _state = MutableStateFlow(PlayerState(decodeMode = initialDecodeMode))
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val positionTicker = object : Runnable {
        override fun run() {
            if (released) return
            val player = exoPlayer
            if (player != null) {
                pollPlayerMetricsOnMain(player)
            }
            mainHandler.postDelayed(this, POSITION_POLL_MS)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    updateState { it.copy(isBuffering = true) }
                }
                Player.STATE_READY -> {
                    recordFileLoadedTiming()
                    val player = exoPlayer
                    val dur = player?.duration?.takeIf { it != C.TIME_UNSET && it > 0L }?.let { it / 1000.0 }
                    updateState {
                        it.copy(
                            isReady = true,
                            isBuffering = false,
                            durationSec = dur ?: it.durationSec,
                            errorMessage = null,
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    updateState {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            eofSeq = it.eofSeq + 1,
                        )
                    }
                }
                Player.STATE_IDLE -> {
                    updateState { it.copy(isBuffering = false) }
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateState { it.copy(isPlaying = isPlaying) }
        }

        override fun onRenderedFirstFrame() {
            recordFirstFrameTiming()
            updateState { it.copy(isReady = true, isBuffering = false, errorMessage = null) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                val aspect = (videoSize.width.toDouble() * videoSize.pixelWidthHeightRatio.toDouble()) /
                    videoSize.height.toDouble()
                updateState {
                    it.copy(
                        videoWidth = videoSize.width,
                        videoHeight = videoSize.height,
                        videoAspect = if (aspect.isFinite() && aspect > 0.0) aspect else it.videoAspect,
                    )
                }
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            val text = cueGroup.cues
                .mapNotNull { it.text?.toString()?.trim() }
                .filter { it.isNotEmpty() }
                .joinToString("\n")
            if (text != _state.value.overlaySubtitleText) {
                updateState { it.copy(overlaySubtitleText = text) }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshTracksOnMain(tracks)
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.w(TAG, "media3 player error code=${error.errorCode} name=${error.errorCodeName}: ${error.message}")
            updateState {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    lastEndFileError = error.errorCode,
                    errorMessage = "播放失败，请重试",
                )
            }
        }
    }

    init {
        runOnMain {
            if (!released) {
                buildPlayerOnMain(currentDecodeMode)
                mainHandler.postDelayed(positionTicker, POSITION_POLL_MS)
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun buildPlayerOnMain(mode: DecodeMode) {
        releasePlayerInstanceOnMain()

        val renderersFactory = DefaultRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        if (mode == DecodeMode.SW) {
            renderersFactory.setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                val decoders = MediaCodecSelector.DEFAULT.getDecoderInfos(
                    mimeType,
                    requiresSecureDecoder,
                    requiresTunnelingDecoder,
                )
                if (MimeTypes.isVideo(mimeType)) {
                    val sw = decoders.filter { it.softwareOnly }
                    val hw = decoders.filterNot { it.softwareOnly }
                    sw + hw
                } else {
                    decoders
                }
            }
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 50_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000,
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val meter = DefaultBandwidthMeter.Builder(appContext).build()
        bandwidthMeter = meter

        val dataSourceFactory = DefaultDataSource.Factory(appContext, httpDataSourceFactory)
        val extractorsFactory = DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setBandwidthMeter(meter)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.videoScalingMode = if (miniWindowFillCropping) {
            C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
        } else {
            C.VIDEO_SCALING_MODE_SCALE_TO_FIT
        }
        player.addListener(playerListener)
        attachedSurface?.let { surface ->
            if (surface.isValid) {
                player.setVideoSurface(surface)
            }
        }
        exoPlayer = player
    }

    private fun releasePlayerInstanceOnMain() {
        val prev = exoPlayer
        exoPlayer = null
        if (prev != null) {
            try {
                prev.removeListener(playerListener)
                prev.clearVideoSurface()
                prev.release()
            } catch (e: Exception) {
                Log.w(TAG, "release previous ExoPlayer failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun pollPlayerMetricsOnMain(player: ExoPlayer) {
        val posMs = player.currentPosition.coerceAtLeast(0L)
        val durMs = player.duration
        val bufMs = player.bufferedPosition.coerceAtLeast(posMs)

        val posSec = posMs / 1000.0
        val durSec = if (durMs != C.TIME_UNSET && durMs > 0L) durMs / 1000.0 else _state.value.durationSec
        val bufEndSec = bufMs / 1000.0
        val cacheDurSec = (bufMs - posMs).coerceAtLeast(0L) / 1000.0
        val bitrateBps = bandwidthMeter?.bitrateEstimate ?: 0L
        val speedBytesPerSec = if (bitrateBps > 0L) bitrateBps / 8.0 else 0.0

        cachedBufferedEndSec = bufEndSec
        cachedSpeedBytesPerSec = speedBytesPerSec

        val vFmt = player.videoFormat
        val aFmt = player.audioFormat
        val vCounters = player.videoDecoderCounters
        val fps = vFmt?.frameRate?.takeIf { it > 0f }?.toDouble() ?: 0.0
        val activeSpeed = player.playbackParameters.speed.toDouble().coerceAtLeast(0.25)

        cachedDiagnostics = PlayerDiagnostics(
            hwdecCurrent = currentDecodeMode.hwdec,
            videoCodec = vFmt?.codecs?.takeIf { it.isNotBlank() } ?: vFmt?.sampleMimeType ?: "-",
            width = vFmt?.width?.takeIf { it > 0 } ?: _state.value.videoWidth,
            height = vFmt?.height?.takeIf { it > 0 } ?: _state.value.videoHeight,
            containerFps = fps,
            estimatedVfFps = fps * activeSpeed,
            avsync = 0.0,
            currentAo = aFmt?.sampleMimeType?.let { "audiotrack ($it)" } ?: "audiotrack (media3)",
            audioSampleRate = aFmt?.sampleRate?.takeIf { it > 0 } ?: 0,
            frameDropCount = vCounters?.droppedBufferCount ?: 0,
            decoderFrameDropCount = vCounters?.skippedOutputBufferCount ?: 0,
            cacheDurationSec = cacheDurSec,
            cacheSpeedBytesPerSec = speedBytesPerSec,
            pssMb = Debug.getPss() / 1024.0,
            forwardCacheMb = 0.0,
            backwardCacheMb = 0.0,
        )

        val cur = _state.value
        if (kotlin.math.abs(posSec - cur.positionSec) >= 0.05 || kotlin.math.abs(durSec - cur.durationSec) >= 0.5) {
            updateState { it.copy(positionSec = posSec, durationSec = durSec) }
        }
    }

    fun beginStartupTiming(
        itemId: String,
        tapElapsedMs: Long,
        warmMpv: Boolean,
    ) {
        startupItemId = itemId
        val base = if (tapElapsedMs > 0L) tapElapsedMs else SystemClock.elapsedRealtime()
        updateState {
            it.copy(
                startupTiming = StartupTiming(
                    tapElapsedMs = base,
                    warmMpv = warmMpv,
                ),
            )
        }
        Log.i(STARTUP_TAG, "item_id=$itemId stage=tap ms=0 warm_player=$warmMpv")
    }

    fun markPlaybackInfoOk(fromPrefetch: Boolean) {
        val cur = _state.value.startupTiming
        if (cur.tapElapsedMs <= 0L) return
        val delta = max(0L, SystemClock.elapsedRealtime() - cur.tapElapsedMs)
        updateState {
            it.copy(
                startupTiming = it.startupTiming.copy(
                    playbackInfoOkMs = delta,
                    fromPrefetch = fromPrefetch,
                ),
            )
        }
        Log.i(
            STARTUP_TAG,
            "item_id=$startupItemId stage=playbackinfo_ok ms=$delta prefetch=$fromPrefetch",
        )
    }

    private fun recordLoadfileTiming() {
        val cur = _state.value.startupTiming
        if (cur.tapElapsedMs <= 0L || cur.loadfileMs != null) return
        val delta = max(0L, SystemClock.elapsedRealtime() - cur.tapElapsedMs)
        updateState {
            it.copy(startupTiming = it.startupTiming.copy(loadfileMs = delta))
        }
        Log.i(STARTUP_TAG, "item_id=$startupItemId stage=loadfile ms=$delta")
    }

    private fun recordFileLoadedTiming() {
        val cur = _state.value.startupTiming
        if (cur.tapElapsedMs <= 0L || cur.fileLoadedMs != null) return
        val delta = max(0L, SystemClock.elapsedRealtime() - cur.tapElapsedMs)
        updateState {
            it.copy(startupTiming = it.startupTiming.copy(fileLoadedMs = delta))
        }
        Log.i(STARTUP_TAG, "item_id=$startupItemId stage=file-loaded ms=$delta")
    }

    private fun recordFirstFrameTiming() {
        val cur = _state.value.startupTiming
        if (cur.tapElapsedMs <= 0L || cur.firstFrameMs != null) return
        val delta = max(0L, SystemClock.elapsedRealtime() - cur.tapElapsedMs)
        updateState {
            it.copy(startupTiming = it.startupTiming.copy(firstFrameMs = delta))
        }
        Log.i(
            STARTUP_TAG,
            "item_id=$startupItemId stage=playback-restart ms=$delta pb=${cur.playbackInfoOkMs} load=${cur.loadfileMs} loaded=${cur.fileLoadedMs}",
        )
    }

    fun attachSurface(surface: Surface) {
        runOnMain {
            if (released) return@runOnMain
            attachedSurface = surface
            val player = exoPlayer ?: return@runOnMain
            if (surface.isValid) {
                player.setVideoSurface(surface)
            }
        }
    }

    fun setSurfaceSize(width: Int, height: Int, surface: Surface? = null) {
        // ExoPlayer automatically adapts to the attached SurfaceView dimensions.
    }

    fun setMiniWindowFillPanscan(enabled: Boolean) {
        runOnMain {
            miniWindowFillCropping = enabled
            exoPlayer?.videoScalingMode = if (enabled) {
                C.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING
            } else {
                C.VIDEO_SCALING_MODE_SCALE_TO_FIT
            }
        }
    }

    fun detachSurface(surface: Surface? = null) {
        runOnMain {
            if (surface != null && attachedSurface !== surface) return@runOnMain
            attachedSurface = null
            if (surface != null) {
                exoPlayer?.clearVideoSurface(surface)
            } else {
                exoPlayer?.clearVideoSurface()
            }
        }
    }

    fun loadMedia(
        url: String,
        startPositionSec: Double,
        externalSubtitles: List<ExternalSubtitleSpec>,
        authHeader: String,
    ) {
        runOnMain {
            if (released) return@runOnMain
            val player = exoPlayer ?: run {
                buildPlayerOnMain(currentDecodeMode)
                exoPlayer
            } ?: return@runOnMain

            lastLoadedUrl = url
            lastAuthHeader = authHeader
            pendingExternalSubs = externalSubtitles
            appliedExternalSubUrls = externalSubtitles.map { it.url }
            defaultSubApplied = false
            subtitleTrackRefs.clear()
            audioTrackRefs.clear()

            updateState {
                it.copy(
                    isBuffering = true,
                    isReady = false,
                    lastEndFileError = null,
                    voInitErrorDetected = false,
                    errorMessage = null,
                    overlaySubtitleText = "",
                    positionSec = max(0.0, startPositionSec),
                    subtitleTracks = emptyList(),
                    audioTracks = emptyList(),
                    selectedSubtitleId = null,
                    selectedAudioId = null,
                )
            }

            try {
                if (authHeader.isNotBlank()) {
                    httpDataSourceFactory.setDefaultRequestProperties(
                        mapOf("X-Emby-Authorization" to authHeader),
                    )
                } else {
                    httpDataSourceFactory.setDefaultRequestProperties(emptyMap())
                }

                // Clear any previous manual track overrides when loading a new media item
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()

                val mediaItem = buildMediaItem(url, externalSubtitles)
                val startMs = if (startPositionSec > 1.0) (startPositionSec * 1000.0).toLong() else 0L
                recordLoadfileTiming()
                player.setMediaItem(mediaItem, startMs)
                player.prepare()
                player.playWhenReady = true
            } catch (e: Exception) {
                Log.w(TAG, "loadMedia error: ${e.javaClass.simpleName}: ${e.message}")
                updateState { it.copy(isBuffering = false, errorMessage = "加载媒体失败") }
            }
        }
    }

    fun attachExternalSubtitles(subtitles: List<ExternalSubtitleSpec>) {
        if (subtitles.isEmpty()) return
        runOnMain {
            if (released) return@runOnMain
            val player = exoPlayer ?: return@runOnMain
            val url = lastLoadedUrl ?: return@runOnMain
            val newUrls = subtitles.map { it.url }
            if (newUrls == appliedExternalSubUrls) return@runOnMain

            pendingExternalSubs = subtitles
            appliedExternalSubUrls = newUrls
            defaultSubApplied = false
            val resumeMs = player.currentPosition.coerceAtLeast(0L)
            val wasPlaying = player.playWhenReady
            val currentSpeed = player.playbackParameters
            try {
                val mediaItem = buildMediaItem(url, subtitles)
                player.setMediaItem(mediaItem, resumeMs)
                player.playbackParameters = currentSpeed
                player.prepare()
                player.playWhenReady = wasPlaying
            } catch (e: Exception) {
                Log.w(TAG, "attachExternalSubtitles failed: ${e.javaClass.simpleName}")
            }
        }
    }

    fun switchDecodeMode(mode: DecodeMode) {
        runOnMain {
            if (released || currentDecodeMode == mode) return@runOnMain
            val resumeSec = (exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L) / 1000.0
            val savedSpeed = exoPlayer?.playbackParameters?.speed?.toDouble() ?: _state.value.playbackSpeed
            currentDecodeMode = mode
            updateState { it.copy(decodeMode = mode, overlaySubtitleText = "") }
            buildPlayerOnMain(mode)
            exoPlayer?.setPlaybackParameters(PlaybackParameters(savedSpeed.toFloat()))
            val url = lastLoadedUrl
            if (!url.isNullOrBlank()) {
                loadMedia(
                    url = url,
                    startPositionSec = resumeSec,
                    externalSubtitles = pendingExternalSubs,
                    authHeader = lastAuthHeader,
                )
            }
        }
    }

    fun startPrerollPaused(url: String, startPositionSec: Double) {
        // Prewarming is handled at the byte level by LocalStreamProxy; no-op here.
    }

    fun stopPlayback() {
        runOnMain {
            if (released) return@runOnMain
            exoPlayer?.stop()
            exoPlayer?.clearMediaItems()
        }
    }

    fun applyPlaybackCachePolicy(enabled: Boolean, maxCacheMb: Int) {
        // Media3 manages streaming memory buffers via DefaultLoadControl;
        // byte-level read-ahead caching is handled by LocalStreamProxy.
    }

    fun readBufferedEndSec(): Double = cachedBufferedEndSec

    fun readCacheSpeedBytesPerSec(): Double = cachedSpeedBytesPerSec

    fun readDiagnostics(): PlayerDiagnostics = cachedDiagnostics

    // --- Public playback control API ---

    fun play() {
        runOnMain {
            if (released) return@runOnMain
            exoPlayer?.playWhenReady = true
        }
    }

    fun pause() {
        runOnMain {
            if (released) return@runOnMain
            exoPlayer?.playWhenReady = false
        }
    }

    fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.25, 4.0)
        updateState { it.copy(playbackSpeed = clamped) }
        runOnMain {
            if (released) return@runOnMain
            exoPlayer?.setPlaybackParameters(PlaybackParameters(clamped.toFloat()))
        }
    }

    fun applySpeedBoostOptions(
        boostActive: Boolean,
        framedropDecoder: Boolean,
        displayDesync: Boolean,
    ) {
        // Media3 MediaCodecVideoRenderer automatically raises MediaCodec KEY_OPERATING_RATE
        // and drops late output buffers on speed changes; no extra mpv options needed.
    }

    fun readAudioPts(): Double = currentPosition()

    fun seekTo(seconds: Double) {
        seekTo(seconds, exact = true)
    }

    fun seekTo(seconds: Double, exact: Boolean) {
        val targetSec = max(0.0, seconds)
        val targetMs = (targetSec * 1000.0).toLong()
        updateState { it.copy(positionSec = targetSec) }
        runOnMain {
            if (released) return@runOnMain
            val player = exoPlayer ?: return@runOnMain
            player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC)
            player.seekTo(targetMs)
        }
    }

    fun seekTo(seconds: Long) {
        seekTo(seconds.toDouble(), exact = true)
    }

    fun seekBy(deltaSeconds: Double) {
        val current = currentPosition()
        val duration = duration()
        val target = if (duration > 0.0) {
            (current + deltaSeconds).coerceIn(0.0, duration)
        } else {
            max(0.0, current + deltaSeconds)
        }
        seekTo(target, exact = true)
    }

    fun currentPosition(): Double = _state.value.positionSec

    fun duration(): Double = _state.value.durationSec

    fun isPlaying(): Boolean = _state.value.isPlaying

    fun setOnStateChanged(listener: ((PlayerState) -> Unit)?) {
        stateListener = listener
    }

    // --- Track selection ---

    fun selectSubtitle(trackId: Int?) {
        runOnMain {
            if (released) return@runOnMain
            val player = exoPlayer ?: return@runOnMain
            if (trackId == null) {
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .build()
                updateState { it.copy(overlaySubtitleText = "", selectedSubtitleId = null) }
            } else {
                val ref = subtitleTrackRefs[trackId] ?: return@runOnMain
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .setOverrideForType(TrackSelectionOverride(ref.mediaTrackGroup, ref.trackIndex))
                    .build()
            }
        }
    }

    fun selectAudioTrack(trackId: Int) {
        runOnMain {
            if (released) return@runOnMain
            val player = exoPlayer ?: return@runOnMain
            val ref = audioTrackRefs[trackId] ?: return@runOnMain
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .setOverrideForType(TrackSelectionOverride(ref.mediaTrackGroup, ref.trackIndex))
                .build()
        }
    }

    private fun refreshTracksOnMain(tracks: Tracks) {
        val subs = mutableListOf<TrackOption>()
        val audios = mutableListOf<TrackOption>()
        subtitleTrackRefs.clear()
        audioTrackRefs.clear()

        var nextSubId = 1
        var nextAudioId = 1
        var selectedSubId: Int? = null
        var selectedAudioId: Int? = null

        for (group in tracks.groups) {
            when (group.type) {
                C.TRACK_TYPE_TEXT -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val id = nextSubId++
                        val isSelected = group.isTrackSelected(i)
                        val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                        val codec = shortCodecName(fmt.sampleMimeType)
                        val label = fmt.label?.takeIf { it.isNotBlank() } ?: buildTrackLabel(lang, codec, id)
                        val isExt = (fmt.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0 &&
                            pendingExternalSubs.any { it.title == fmt.label }
                        subtitleTrackRefs[id] = TrackRef(group.mediaTrackGroup, i)
                        subs.add(
                            TrackOption(
                                id = id,
                                title = label,
                                language = lang,
                                isExternal = isExt,
                                isSelected = isSelected,
                                codec = codec,
                            ),
                        )
                        if (isSelected) selectedSubId = id
                    }
                }
                C.TRACK_TYPE_AUDIO -> {
                    for (i in 0 until group.length) {
                        val fmt = group.getTrackFormat(i)
                        val id = nextAudioId++
                        val isSelected = group.isTrackSelected(i)
                        val lang = fmt.language?.takeIf { it.isNotBlank() && it != "und" }
                        val codec = shortCodecName(fmt.sampleMimeType)
                        val label = fmt.label?.takeIf { it.isNotBlank() } ?: buildTrackLabel(lang, codec, id)
                        audioTrackRefs[id] = TrackRef(group.mediaTrackGroup, i)
                        audios.add(
                            TrackOption(
                                id = id,
                                title = label,
                                language = lang,
                                isExternal = false,
                                isSelected = isSelected,
                                codec = codec,
                            ),
                        )
                        if (isSelected) selectedAudioId = id
                    }
                }
            }
        }

        var finalSelectedSub = selectedSubId
        if (!defaultSubApplied && subs.isNotEmpty()) {
            defaultSubApplied = true
            val preferred = SubtitleSelector.selectDefaultChineseSubtitle(subs)
            if (preferred != null && preferred.id != selectedSubId) {
                val ref = subtitleTrackRefs[preferred.id]
                val player = exoPlayer
                if (ref != null && player != null) {
                    player.trackSelectionParameters = player.trackSelectionParameters
                        .buildUpon()
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        .setOverrideForType(TrackSelectionOverride(ref.mediaTrackGroup, ref.trackIndex))
                        .build()
                    finalSelectedSub = preferred.id
                }
            }
        }

        val updatedSubs = subs.map { it.copy(isSelected = it.id == finalSelectedSub) }
        updateState {
            it.copy(
                subtitleTracks = updatedSubs,
                audioTracks = audios,
                selectedSubtitleId = finalSelectedSub,
                selectedAudioId = selectedAudioId,
            )
        }
    }

    private fun buildMediaItem(
        url: String,
        externalSubtitles: List<ExternalSubtitleSpec>,
    ): MediaItem {
        val builder = MediaItem.Builder().setUri(Uri.parse(url))
        if (externalSubtitles.isNotEmpty()) {
            val subConfigs = externalSubtitles.mapNotNull { sub ->
                val raw = sub.url.trim()
                if (raw.isEmpty()) return@mapNotNull null
                val uri = if (raw.startsWith("http://") || raw.startsWith("https://")) {
                    Uri.parse(raw)
                } else {
                    Uri.fromFile(File(raw))
                }
                MediaItem.SubtitleConfiguration.Builder(uri)
                    .setMimeType(guessSubtitleMimeType(raw))
                    .setLabel(sub.title)
                    .apply {
                        if (!sub.language.isNullOrBlank()) {
                            setLanguage(sub.language)
                        }
                    }
                    .build()
            }
            builder.setSubtitleConfigurations(subConfigs)
        }
        return builder.build()
    }

    private fun guessSubtitleMimeType(pathOrUrl: String): String {
        val clean = pathOrUrl.substringBefore("?").lowercase()
        return when {
            clean.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            clean.endsWith(".ass") || clean.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            clean.endsWith(".ttml") || clean.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun shortCodecName(mimeType: String?): String? {
        if (mimeType.isNullOrBlank()) return null
        val sub = mimeType.substringAfter('/', mimeType).lowercase()
        return when (sub) {
            "x-subrip" -> "srt"
            "x-ssa" -> "ass"
            "vtt" -> "vtt"
            "pgs" -> "pgs"
            "mp4a-latm" -> "aac"
            "eac3-joc" -> "eac3"
            "vnd.dts" -> "dts"
            "vnd.dts.hd" -> "dts-hd"
            else -> sub
        }
    }

    private fun buildTrackLabel(lang: String?, codec: String?, id: Int): String = when {
        !lang.isNullOrBlank() && !codec.isNullOrBlank() -> "${lang.uppercase()} (${codec.uppercase()})"
        !lang.isNullOrBlank() -> lang.uppercase()
        !codec.isNullOrBlank() -> codec.uppercase()
        else -> "轨道 #$id"
    }

    private fun updateState(transform: (PlayerState) -> PlayerState) {
        val next = transform(_state.value)
        _state.value = next
        val listener = stateListener ?: return
        mainHandler.post { listener(next) }
    }

    fun release() {
        released = true
        stateListener = null
        mainHandler.removeCallbacks(positionTicker)
        runOnMain {
            attachedSurface = null
            releasePlayerInstanceOnMain()
        }
        clearDiskCache(appContext)
    }

    companion object {
        private const val TAG = "PlayerController"
        private const val STARTUP_TAG = "LgStartup"
        private const val POSITION_POLL_MS = 250L
        private const val PLAY_CACHE_DIR = "mpv-play-cache"

        fun ensureFreshDiskCacheDir(context: Context): File? = try {
            val dir = File(context.applicationContext.cacheDir, PLAY_CACHE_DIR)
            if (dir.exists()) {
                dir.deleteRecursively()
            }
            dir.mkdirs()
            dir
        } catch (_: Exception) {
            null
        }

        fun clearDiskCache(context: Context) {
            try {
                val dir = File(context.applicationContext.cacheDir, PLAY_CACHE_DIR)
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
            } catch (_: Exception) {
            }
        }
    }
}
