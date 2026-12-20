package com.liuguang.player.player

import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.liuguang.player.data.ExternalSubtitleSpec
import com.liuguang.player.data.SubtitleSelector
import com.liuguang.player.data.TrackOption
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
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
        note = "字幕为简易显示",
        hwdec = "mediacodec",
        vo = "mediacodec_embed",
    ),
    HW_COPY(
        id = "hw_copy",
        label = "硬解（兼容）",
        note = null,
        hwdec = "mediacodec-copy",
        vo = "gpu",
    ),
    SW(
        id = "sw",
        label = "软解",
        note = null,
        hwdec = "no",
        vo = "gpu",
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

class PlayerController(
    context: Context,
    initialDecodeMode: DecodeMode = DecodeMode.HW_EMBED,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    private var mpv: MPVLib? = null
    private var released = false
    private var surfaceAttached = false
    private var attachedSurface: Surface? = null
    private var currentDecodeMode: DecodeMode = initialDecodeMode
    private var lastLoadedUrl: String? = null
    private var lastAuthHeader: String = ""
    private var pendingExternalSubs: List<ExternalSubtitleSpec> = emptyList()
    private var fileLoadedOnceForCurrentMedia = false
    @Volatile
    private var prerollFileLoadedFlag = false
    @Volatile
    private var pendingRestoreReadaheadAfterRestart = false
    @Volatile
    private var customMaxCacheEnabled = false
    private var defaultSubApplied = false
    private var startupItemId: String = ""
    private var stateListener: ((PlayerState) -> Unit)? = null

    private val _state = MutableStateFlow(PlayerState(decodeMode = initialDecodeMode))
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val eventObserver = object : MPVLib.EventObserver {
        override fun event(eventId: Int) {
            when (eventId) {
                MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                    prerollFileLoadedFlag = true
                    recordFileLoadedTiming()
                    onFileLoaded()
                }
                MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                    restoreReadaheadIfDeferred()
                    recordFirstFrameTiming()
                    updateState { it.copy(isReady = true, isBuffering = false, errorMessage = null) }
                }
            }
        }

        override fun eventEndFile(reason: Int, error: Int) {
            if (reason == MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_EOF) {
                updateState {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        eofSeq = it.eofSeq + 1,
                    )
                }
            } else if (reason == MPVLib.MpvEndFileReason.MPV_END_FILE_REASON_ERROR) {
                Log.w(TAG, "mpv end_file error=$error")
                updateState {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        lastEndFileError = error,
                        errorMessage = "播放失败，请重试",
                    )
                }
            }
        }

        override fun eventProperty(property: String, value: Double) {
            when (property) {
                "time-pos" -> {
                    if (value.isFinite() && value >= 0.0) {
                        updateState { it.copy(positionSec = value) }
                    }
                }
                "duration" -> {
                    if (value.isFinite() && value >= 0.0) {
                        updateState { it.copy(durationSec = value) }
                    }
                }
                "video-params/aspect" -> {
                    if (value.isFinite() && value > 0.0) {
                        updateState { it.copy(videoAspect = value) }
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            when (property) {
                "pause" -> {
                    updateState { it.copy(isPlaying = !value) }
                }
                "paused-for-cache" -> {
                    updateState { it.copy(isBuffering = value) }
                }
            }
        }

        override fun eventProperty(property: String, value: Long) {
            when (property) {
                "track-list/count" -> {
                    refreshTracksAndMaybeApplyDefaultSub()
                }
                "video-params/w" -> {
                    if (value > 0L) {
                        updateState { it.copy(videoWidth = value.toInt()) }
                    }
                }
                "video-params/h" -> {
                    if (value > 0L) {
                        updateState { it.copy(videoHeight = value.toInt()) }
                    }
                }
            }
        }

        override fun eventProperty(property: String, value: String) {
            when (property) {
                "sub-text" -> {
                    updateState { it.copy(overlaySubtitleText = value.trim()) }
                }
            }
        }
    }

    private val logObserver = object : MPVLib.LogObserver {
        override fun logMessage(prefix: String, level: Int, text: String) {
            if (
                currentDecodeMode == DecodeMode.HW_EMBED &&
                DecodeFallbackPolicy.isVoInitErrorLog(
                    prefix = prefix,
                    level = level,
                    text = text,
                    errorLevelThreshold = MPVLib.MpvLogLevel.MPV_LOG_LEVEL_ERROR,
                )
            ) {
                Log.w(TAG, "mpv vo error detected prefix=$prefix level=$level")
                updateState { it.copy(voInitErrorDetected = true) }
            }
        }
    }

    init {
        initMpv()
    }

    private fun ensureCaBundleFile(): File? {
        return try {
            val outFile = File(appContext.filesDir, CA_ASSET_NAME)
            appContext.assets.open(CA_ASSET_NAME).use { input ->
                val bytes = input.readBytes()
                if (!outFile.exists() || outFile.length() != bytes.size.toLong()) {
                    outFile.writeBytes(bytes)
                }
            }
            outFile
        } catch (e: Exception) {
            Log.w(TAG, "prepare cacert.pem failed: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun initMpv() {
        val instance = MPVLib.create(appContext)
        if (instance == null) {
            updateState { it.copy(isBuffering = false, errorMessage = "播放器内核初始化失败") }
            return
        }
        mpv = instance
        instance.requestLogMessages("warn")

        // Performance defaults (applied before init/loadfile)
        instance.setOptionString("profile", "fast")
        instance.setOptionString("scale", "bilinear")
        instance.setOptionString("dscale", "bilinear")
        instance.setOptionString("cscale", "bilinear")
        instance.setOptionString("deband", "no")
        instance.setOptionString("interpolation", "no")
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("framedrop", "vo")
        instance.setOptionString("vd-lavc-dr", "yes")

        // Startup optimization: lighter initial readahead & faster MKV/MP4 probing (connection reuse handled by LocalStreamProxy)
        instance.setOptionString("demuxer-readahead-secs", PlaybackReadaheadPolicy.NORMAL_READAHEAD_SECS)
        instance.setOptionString("demuxer-lavf-probesize", "2097152")
        instance.setOptionString("demuxer-lavf-analyzeduration", "1.5")
        instance.setOptionString("cache-pause-initial", "no")

        // Core video & audio options for Android SurfaceView
        instance.setOptionString("vo", "null")
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("hwdec", currentDecodeMode.hwdec)
        instance.setOptionString("hwdec-codecs", "all")
        instance.setOptionString("ao", "audiotrack,opensles")
        instance.setOptionString("audio-pitch-correction", "yes")

        // Strict TLS verification using bundled Mozilla CA store
        instance.setOptionString("tls-verify", "yes")
        val caFile = ensureCaBundleFile()
        if (caFile != null) {
            instance.setOptionString("tls-ca-file", caFile.absolutePath)
        }

        instance.setOptionString("cache", "yes")
        instance.setOptionString("cache-on-disk", "no")
        val cacheDir = ensureFreshDiskCacheDir(appContext)
        if (cacheDir != null) {
            instance.setOptionString("demuxer-cache-dir", cacheDir.absolutePath)
        }
        instance.setOptionString("demuxer-max-bytes", "64MiB")
        instance.setOptionString("demuxer-max-back-bytes", "32MiB")
        instance.setOptionString("stream-buffer-size", "1MiB")
        instance.setOptionString("network-timeout", "20")
        instance.setOptionString("sub-auto", "no")
        instance.setOptionString("sub-font", "Droid Sans Fallback")
        instance.setOptionString("sub-scale-with-window", "yes")
        instance.setOptionString("sub-back-color", "#00000000")
        instance.setOptionString("keep-open", "yes")
        instance.setOptionString("save-position-on-quit", "no")
        instance.setOptionString("force-window", "no")

        instance.init()
        instance.addObserver(eventObserver)
        instance.addLogObserver(logObserver)

        instance.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        instance.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
        instance.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        instance.observeProperty("paused-for-cache", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
        instance.observeProperty("track-list/count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("sub-text", MPVLib.MpvFormat.MPV_FORMAT_STRING)
        instance.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64)
        instance.observeProperty("video-params/aspect", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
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
                )
            )
        }
        Log.i(STARTUP_TAG, "item_id=$itemId stage=tap ms=0 warm_mpv=$warmMpv")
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
                )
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
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            if (surfaceAttached && attachedSurface === surface) return
            if (surfaceAttached && attachedSurface !== surface) {
                try {
                    instance.setPropertyString("vo", "null")
                    instance.setOptionString("force-window", "no")
                    instance.detachSurface()
                } catch (e: Exception) {
                    Log.w(TAG, "detach previous surface error: ${e.javaClass.simpleName}")
                } finally {
                    surfaceAttached = false
                    attachedSurface = null
                }
            }
            try {
                instance.attachSurface(surface)
                instance.setOptionString("force-window", "yes")
                instance.setPropertyString("vo", currentDecodeMode.vo)
                attachedSurface = surface
                surfaceAttached = true
            } catch (e: Exception) {
                Log.w(TAG, "attachSurface error: ${e.javaClass.simpleName}")
            }
        }
    }

    fun setSurfaceSize(width: Int, height: Int, surface: Surface? = null) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released || !surfaceAttached) return
            if (surface != null && attachedSurface !== surface) return
            if (width > 0 && height > 0) {
                try {
                    instance.setPropertyString("android-surface-size", "${width}x${height}")
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Safety net for PiP / floating window in FILL mode: if an OEM WindowManager clamps the
     * SurfaceView dimensions to the container bounds, setting panscan=1.0 prevents mpv (gpu VO)
     * from letterboxing/pillarboxing and revealing corner watermarks.
     */
    fun setMiniWindowFillPanscan(enabled: Boolean) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                instance.setPropertyString("panscan", if (enabled) "1.0" else "0.0")
            } catch (_: Exception) {
            }
        }
    }

    fun detachSurface(surface: Surface? = null) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released || !surfaceAttached) return
            if (surface != null && attachedSurface !== surface) return
            try {
                instance.setPropertyString("vo", "null")
                instance.setOptionString("force-window", "no")
                instance.detachSurface()
            } catch (e: Exception) {
                Log.w(TAG, "detachSurface error: ${e.javaClass.simpleName}")
            } finally {
                surfaceAttached = false
                attachedSurface = null
            }
        }
    }

    fun loadMedia(
        url: String,
        startPositionSec: Double,
        externalSubtitles: List<ExternalSubtitleSpec>,
        authHeader: String,
    ) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            lastLoadedUrl = url
            lastAuthHeader = authHeader
            pendingExternalSubs = externalSubtitles
            fileLoadedOnceForCurrentMedia = false
            defaultSubApplied = false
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
                    instance.setOptionString(
                        "http-header-fields",
                        "X-Emby-Authorization: $authHeader",
                    )
                }
                val initialReadahead = PlaybackReadaheadPolicy.initialReadaheadSecs(startPositionSec)
                instance.setPropertyString("demuxer-readahead-secs", initialReadahead)
                pendingRestoreReadaheadAfterRestart = startPositionSec > 0.0 || customMaxCacheEnabled
                if (startPositionSec > 1.0) {
                    instance.setOptionString("start", "+${startPositionSec.toLong()}")
                } else {
                    instance.setOptionString("start", "none")
                }
                instance.setPropertyBoolean("pause", false)
                recordLoadfileTiming()
                instance.command(arrayOf("loadfile", url, "replace"))
            } catch (e: Exception) {
                Log.w(TAG, "loadMedia error: ${e.javaClass.simpleName}")
                updateState { it.copy(isBuffering = false, errorMessage = "加载媒体失败") }
            }
        }
    }

    /**
     * Supplies external subtitles downloaded asynchronously (local paths).
     * If file-loaded already fired, attaches them immediately; otherwise they will be
     * attached right after MPV_EVENT_FILE_LOADED.
     */
    fun attachExternalSubtitles(subtitles: List<ExternalSubtitleSpec>) {
        if (subtitles.isEmpty()) return
        val attachNow: Boolean
        synchronized(lock) {
            pendingExternalSubs = subtitles
            attachNow = fileLoadedOnceForCurrentMedia && !released && mpv != null
        }
        if (attachNow) {
            addSubtitlesToMpv(subtitles)
            refreshTracksAndMaybeApplyDefaultSub()
        }
    }

    fun switchDecodeMode(mode: DecodeMode) {
        val resumeSec = currentPosition()
        val urlToReload: String?
        val subsToReload: List<ExternalSubtitleSpec>
        val authToReload: String
        synchronized(lock) {
            if (currentDecodeMode == mode) return
            currentDecodeMode = mode
            updateState { it.copy(decodeMode = mode, overlaySubtitleText = "") }
            val instance = mpv ?: return
            if (released) return
            try {
                if (surfaceAttached) {
                    instance.setPropertyString("vo", "null")
                }
                instance.setPropertyString("hwdec", mode.hwdec)
                if (surfaceAttached) {
                    instance.setPropertyString("vo", mode.vo)
                }
            } catch (e: Exception) {
                Log.w(TAG, "switchDecodeMode prop error: ${e.javaClass.simpleName}")
            }
            urlToReload = lastLoadedUrl
            subsToReload = pendingExternalSubs
            authToReload = lastAuthHeader
        }
        if (!urlToReload.isNullOrBlank()) {
            loadMedia(
                url = urlToReload,
                startPositionSec = resumeSec,
                externalSubtitles = subsToReload,
                authHeader = authToReload,
            )
        }
    }

    fun startPrerollPaused(url: String, startPositionSec: Double) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            prerollFileLoadedFlag = false
            pendingRestoreReadaheadAfterRestart = startPositionSec > 0.0 || customMaxCacheEnabled
            try {
                instance.setPropertyString("vo", "null")
                instance.setPropertyString(
                    "demuxer-readahead-secs",
                    PlaybackReadaheadPolicy.initialReadaheadSecs(startPositionSec),
                )
                instance.setOptionString("start", if (startPositionSec > 1.0) "+${startPositionSec.toLong()}" else "none")
                instance.setPropertyBoolean("pause", true)
                instance.command(arrayOf("loadfile", url, "replace"))
            } catch (_: Exception) {
            }
        }
    }

    /**
     * 0.3.2 按网络类型动态配置播放器最大缓存（150M ~ 4G）：
     * 开启时使用磁盘缓存目录（cache-on-disk=yes），避免大缓存撑爆内存，并在退出播放后彻底清除。
     */
    fun applyPlaybackCachePolicy(enabled: Boolean, maxCacheMb: Int) {
        synchronized(lock) {
            customMaxCacheEnabled = enabled
            val instance = mpv ?: return
            if (released) return
            try {
                if (enabled && maxCacheMb > 0) {
                    val dir = ensureFreshDiskCacheDir(appContext)
                    if (dir != null) {
                        instance.setPropertyString("demuxer-cache-dir", dir.absolutePath)
                    }
                    val backMb = (maxCacheMb / 4).coerceIn(32, 512)
                    instance.setPropertyString("cache-on-disk", "yes")
                    instance.setPropertyString("demuxer-max-bytes", "${maxCacheMb}MiB")
                    instance.setPropertyString("demuxer-max-back-bytes", "${backMb}MiB")
                    pendingRestoreReadaheadAfterRestart = true
                    Log.i(TAG, "applyPlaybackCachePolicy: enabled=true max=${maxCacheMb}MiB back=${backMb}MiB")
                } else {
                    instance.setPropertyString("cache-on-disk", "no")
                    instance.setPropertyString("demuxer-max-bytes", "64MiB")
                    instance.setPropertyString("demuxer-max-back-bytes", "32MiB")
                    Log.i(TAG, "applyPlaybackCachePolicy: enabled=false (default 64MiB)")
                }
            } catch (e: Exception) {
                Log.w(TAG, "applyPlaybackCachePolicy failed", e)
            }
        }
    }

    private fun restoreReadaheadIfDeferred() {
        if (!pendingRestoreReadaheadAfterRestart) return
        pendingRestoreReadaheadAfterRestart = false
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                val targetSecs = if (customMaxCacheEnabled) {
                    "3600"
                } else {
                    PlaybackReadaheadPolicy.NORMAL_READAHEAD_SECS
                }
                instance.setPropertyString("demuxer-readahead-secs", targetSecs)
                Log.i(STARTUP_TAG, "item_id=$startupItemId stage=resume-readahead-restored secs=$targetSecs")
            } catch (_: Exception) {
            }
        }
    }

    fun isPrerollFileLoaded(): Boolean = prerollFileLoadedFlag

    fun stopPlayback() {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            prerollFileLoadedFlag = false
            try {
                instance.command(arrayOf("stop"))
            } catch (_: Exception) {
            }
        }
    }

    fun readCacheSpeedBytesPerSec(): Double {
        synchronized(lock) {
            val instance = mpv
            if (instance == null || released) return 0.0
            return (safeDouble(instance, "cache-speed") ?: 0.0).coerceAtLeast(0.0)
        }
    }

    /**
     * 读取 mpv 当前前向已缓冲到的绝对时间点（秒），用于播放进度条实时展示缓存进度。
     * 优先读取 demuxer-cache-time，未就绪时回退 time-pos + demuxer-cache-duration。
     */
    fun readBufferedEndSec(): Double {
        synchronized(lock) {
            val instance = mpv
            if (instance == null || released) return 0.0
            val cacheTime = safeDouble(instance, "demuxer-cache-time")
            if (cacheTime != null && cacheTime > 0.0) {
                return cacheTime
            }
            val pos = (safeDouble(instance, "time-pos") ?: _state.value.positionSec).coerceAtLeast(0.0)
            val cacheDur = (safeDouble(instance, "demuxer-cache-duration") ?: 0.0).coerceAtLeast(0.0)
            return pos + cacheDur
        }
    }

    fun readDiagnostics(): PlayerDiagnostics {
        synchronized(lock) {
            val instance = mpv
            if (instance == null || released) return PlayerDiagnostics()
            val pssMb = Debug.getPss() / 1024.0
            val (fwMb, bwMb) = parseCacheStateMb(safeString(instance, "demuxer-cache-state"))
            return PlayerDiagnostics(
                hwdecCurrent = safeString(instance, "hwdec-current").orEmpty().ifBlank { "no" },
                videoCodec = safeString(instance, "video-codec").orEmpty().ifBlank { "-" },
                width = safeInt(instance, "video-params/w") ?: 0,
                height = safeInt(instance, "video-params/h") ?: 0,
                containerFps = safeDouble(instance, "container-fps") ?: 0.0,
                estimatedVfFps = safeDouble(instance, "estimated-vf-fps") ?: 0.0,
                avsync = safeDouble(instance, "avsync") ?: 0.0,
                currentAo = safeString(instance, "current-ao").orEmpty().ifBlank { "-" },
                audioSampleRate = safeInt(instance, "audio-params/samplerate") ?: 0,
                frameDropCount = safeInt(instance, "frame-drop-count") ?: 0,
                decoderFrameDropCount = safeInt(instance, "decoder-frame-drop-count") ?: 0,
                cacheDurationSec = safeDouble(instance, "demuxer-cache-duration") ?: 0.0,
                cacheSpeedBytesPerSec = safeDouble(instance, "cache-speed") ?: 0.0,
                pssMb = pssMb,
                forwardCacheMb = fwMb,
                backwardCacheMb = bwMb,
            )
        }
    }

    private fun parseCacheStateMb(rawJson: String?): Pair<Double, Double> {
        if (rawJson.isNullOrBlank()) return 0.0 to 0.0
        return try {
            val obj = Json.parseToJsonElement(rawJson).jsonObject
            val fw = obj["fw-bytes"]?.jsonPrimitive?.longOrNull ?: 0L
            val total = obj["total-bytes"]?.jsonPrimitive?.longOrNull ?: fw
            val bw = max(0L, total - fw)
            (fw / (1024.0 * 1024.0)) to (bw / (1024.0 * 1024.0))
        } catch (_: Exception) {
            0.0 to 0.0
        }
    }

    // --- Public playback control API (reserved for Step 2 watch-together sync) ---

    fun play() {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                instance.setPropertyBoolean("pause", false)
            } catch (_: Exception) {
            }
        }
    }

    fun pause() {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                instance.setPropertyBoolean("pause", true)
            } catch (_: Exception) {
            }
        }
    }

    fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.25, 4.0)
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                instance.setPropertyDouble("speed", clamped)
                updateState { it.copy(playbackSpeed = clamped) }
            } catch (_: Exception) {
            }
        }
    }

    fun applySpeedBoostOptions(
        boostActive: Boolean,
        framedropDecoder: Boolean,
        displayDesync: Boolean,
    ) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                if (boostActive) {
                    // MediaCodec 硬解下 framedrop=decoder+vo 会触发 AVDISCARD_NONREF 导致解码停顿成慢动作，
                    // 仅软解模式允许 decoder+vo，硬解一律保持 framedrop=vo。
                    if (framedropDecoder && currentDecodeMode == DecodeMode.SW) {
                        instance.setPropertyString("framedrop", "decoder+vo")
                    } else {
                        instance.setPropertyString("framedrop", "vo")
                    }
                    if (displayDesync) {
                        instance.setPropertyString("video-sync", "display-desync")
                    }
                } else {
                    instance.setPropertyString("framedrop", "vo")
                    instance.setPropertyString("video-sync", "audio")
                }
            } catch (_: Exception) {
            }
        }
    }

    fun readAudioPts(): Double {
        synchronized(lock) {
            val instance = mpv
            if (instance == null || released) return currentPosition()
            val pts = safeDouble(instance, "audio-pts")
            return if (pts != null && pts.isFinite() && pts > 0.0) pts else currentPosition()
        }
    }

    fun seekTo(seconds: Double) {
        seekTo(seconds, exact = true)
    }

    fun seekTo(seconds: Double, exact: Boolean) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            val target = max(0.0, seconds)
            val mode = if (exact) "absolute+exact" else "absolute+keyframes"
            try {
                instance.command(arrayOf("seek", target.toString(), mode))
                updateState { it.copy(positionSec = target) }
            } catch (_: Exception) {
            }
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
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                if (trackId == null) {
                    instance.setPropertyString("sid", "no")
                    updateState { it.copy(overlaySubtitleText = "") }
                } else {
                    instance.setPropertyInt("sid", trackId)
                }
            } catch (_: Exception) {
            }
        }
        refreshTracksOnly()
    }

    fun selectAudioTrack(trackId: Int) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            try {
                instance.setPropertyInt("aid", trackId)
            } catch (_: Exception) {
            }
        }
        refreshTracksOnly()
    }

    private fun onFileLoaded() {
        val extSubs: List<ExternalSubtitleSpec>
        synchronized(lock) {
            if (released || mpv == null) return
            fileLoadedOnceForCurrentMedia = true
            extSubs = pendingExternalSubs
        }
        if (extSubs.isNotEmpty()) {
            addSubtitlesToMpv(extSubs)
        }
        refreshTracksAndMaybeApplyDefaultSub()
    }

    private fun addSubtitlesToMpv(extSubs: List<ExternalSubtitleSpec>) {
        synchronized(lock) {
            val instance = mpv ?: return
            if (released) return
            for (sub in extSubs) {
                try {
                    val cmd = mutableListOf("sub-add", sub.url, "auto", sub.title)
                    if (!sub.language.isNullOrBlank()) {
                        cmd.add(sub.language)
                    }
                    instance.command(cmd.toTypedArray())
                } catch (e: Exception) {
                    Log.w(TAG, "sub-add failed: ${e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun refreshTracksAndMaybeApplyDefaultSub() {
        val (subs, audios, selectedSub, selectedAudio) = readTracksFromMpv()
        var finalSelectedSub = selectedSub
        if (!defaultSubApplied && subs.isNotEmpty()) {
            defaultSubApplied = true
            val preferred = SubtitleSelector.selectDefaultChineseSubtitle(subs)
            if (preferred != null) {
                synchronized(lock) {
                    val instance = mpv
                    if (instance != null && !released) {
                        try {
                            instance.setPropertyInt("sid", preferred.id)
                            finalSelectedSub = preferred.id
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }
        val updatedSubs = subs.map { it.copy(isSelected = it.id == finalSelectedSub) }
        updateState {
            it.copy(
                isReady = true,
                subtitleTracks = updatedSubs,
                audioTracks = audios,
                selectedSubtitleId = finalSelectedSub,
                selectedAudioId = selectedAudio,
            )
        }
    }

    private fun refreshTracksOnly() {
        val (subs, audios, selectedSub, selectedAudio) = readTracksFromMpv()
        updateState {
            it.copy(
                subtitleTracks = subs,
                audioTracks = audios,
                selectedSubtitleId = selectedSub,
                selectedAudioId = selectedAudio,
            )
        }
    }

    private data class TrackSnapshot(
        val subs: List<TrackOption>,
        val audios: List<TrackOption>,
        val selectedSubId: Int?,
        val selectedAudioId: Int?,
    )

    private fun readTracksFromMpv(): TrackSnapshot {
        synchronized(lock) {
            val instance = mpv ?: return TrackSnapshot(emptyList(), emptyList(), null, null)
            if (released) return TrackSnapshot(emptyList(), emptyList(), null, null)

            val count = try {
                instance.getPropertyInt("track-list/count") ?: 0
            } catch (_: Exception) {
                0
            }
            val subs = mutableListOf<TrackOption>()
            val audios = mutableListOf<TrackOption>()
            var selectedSub: Int? = null
            var selectedAudio: Int? = null

            for (i in 0 until count) {
                val type = safeString(instance, "track-list/$i/type") ?: continue
                val id = safeInt(instance, "track-list/$i/id") ?: continue
                val title = safeString(instance, "track-list/$i/title").orEmpty()
                val lang = safeString(instance, "track-list/$i/lang")
                val isExternal = safeBool(instance, "track-list/$i/external")
                val isSelected = safeBool(instance, "track-list/$i/selected")
                val codec = safeString(instance, "track-list/$i/codec")

                val displayTitle = title.ifBlank {
                    when {
                        !lang.isNullOrBlank() && !codec.isNullOrBlank() ->
                            "${lang.uppercase()} (${codec.uppercase()})"
                        !lang.isNullOrBlank() -> lang.uppercase()
                        !codec.isNullOrBlank() -> codec.uppercase()
                        else -> "轨道 #$id"
                    }
                }
                val option = TrackOption(
                    id = id,
                    title = displayTitle,
                    language = lang,
                    isExternal = isExternal,
                    isSelected = isSelected,
                    codec = codec,
                )
                when (type) {
                    "sub" -> {
                        subs.add(option)
                        if (isSelected) selectedSub = id
                    }
                    "audio" -> {
                        audios.add(option)
                        if (isSelected) selectedAudio = id
                    }
                }
            }
            return TrackSnapshot(subs, audios, selectedSub, selectedAudio)
        }
    }

    private fun safeString(instance: MPVLib, prop: String): String? =
        try {
            instance.getPropertyString(prop)
        } catch (_: Exception) {
            null
        }

    private fun safeInt(instance: MPVLib, prop: String): Int? =
        try {
            instance.getPropertyInt(prop)
        } catch (_: Exception) {
            null
        }

    private fun safeDouble(instance: MPVLib, prop: String): Double? =
        try {
            instance.getPropertyDouble(prop)
        } catch (_: Exception) {
            null
        }

    private fun safeBool(instance: MPVLib, prop: String): Boolean =
        try {
            instance.getPropertyBoolean(prop) == true
        } catch (_: Exception) {
            false
        }

    private fun updateState(transform: (PlayerState) -> PlayerState) {
        val next = transform(_state.value)
        _state.value = next
        val listener = stateListener ?: return
        mainHandler.post { listener(next) }
    }

    fun release() {
        synchronized(lock) {
            if (released) return
            released = true
            stateListener = null
            val instance = mpv
            mpv = null
            if (instance != null) {
                try {
                    instance.removeObserver(eventObserver)
                    instance.removeLogObserver(logObserver)
                } catch (_: Exception) {
                }
                if (surfaceAttached) {
                    try {
                        instance.setPropertyString("vo", "null")
                        instance.detachSurface()
                    } catch (_: Exception) {
                    }
                    surfaceAttached = false
                }
                try {
                    instance.destroy()
                } catch (_: Exception) {
                }
            }
        }
        // 0.3.2 退出播放后立即清除本次播放器磁盘缓存
        clearDiskCache(appContext)
    }

    companion object {
        private const val TAG = "PlayerController"
        private const val STARTUP_TAG = "LgStartup"
        private const val CA_ASSET_NAME = "cacert.pem"
        private const val MPV_DISK_CACHE_DIR = "mpv-play-cache"

        fun ensureFreshDiskCacheDir(context: Context): File? = try {
            val dir = File(context.applicationContext.cacheDir, MPV_DISK_CACHE_DIR)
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
                val dir = File(context.applicationContext.cacheDir, MPV_DISK_CACHE_DIR)
                if (dir.exists()) {
                    dir.deleteRecursively()
                }
            } catch (_: Exception) {
            }
        }
    }
}
