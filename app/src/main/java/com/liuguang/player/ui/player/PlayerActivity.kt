package com.liuguang.player.ui.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.graphics.drawable.Icon as AndroidIcon
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.util.Rational
import android.view.HapticFeedbackConstants
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.res.painterResource
import com.liuguang.player.R
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgBottomSheet
import com.liuguang.player.ui.components.lg.LgEpisodePickerSection
import com.liuguang.player.ui.components.lg.LgSegmentedControl
import com.liuguang.player.ui.components.lg.LgSheetDetent
import com.liuguang.player.ui.components.lg.LgSwitch
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.tabularNums
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.liuguang.player.LiuguangApp
import com.liuguang.player.data.ApiException
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.EpisodeNavigation
import com.liuguang.player.data.MediaSource
import com.liuguang.player.data.PlaybackInfoReason
import com.liuguang.player.data.PlaybackReportRequest
import com.liuguang.player.data.QualityLimitOption
import com.liuguang.player.data.ServerProfile
import com.liuguang.player.data.ServerRouteSelector
import com.liuguang.player.data.TimeTicks
import com.liuguang.player.data.TrackOption
import com.liuguang.player.player.AutoNextEpisodePolicy
import com.liuguang.player.player.DecodeFallbackPolicy
import com.liuguang.player.player.LocalStreamProxy
import com.liuguang.player.player.DecodeMode
import com.liuguang.player.player.FallbackDecision
import com.liuguang.player.player.FloatingPlayerHolder
import com.liuguang.player.player.FloatingPlayerService
import com.liuguang.player.player.GestureDirection
import com.liuguang.player.player.Http403RetryPolicy
import com.liuguang.player.player.IntroRange
import com.liuguang.player.player.IntroSkipDetector
import com.liuguang.player.player.PipPolicy
import com.liuguang.player.player.PlaybackSpeedSession
import com.liuguang.player.player.PlaybackStarter
import com.liuguang.player.player.PlaybackStreamResolver
import com.liuguang.player.player.PlayerController
import com.liuguang.player.player.PlayerDiagnostics
import com.liuguang.player.player.PlayerGestureMath
import com.liuguang.player.player.ProgressReportPolicy
import com.liuguang.player.player.ProxyConnectionStats
import com.liuguang.player.player.SpeedMonitorSample
import com.liuguang.player.player.SpeedSyncGuard
import com.liuguang.player.player.StallDetector
import com.liuguang.player.player.StartupTiming
import com.liuguang.player.player.VideoAspectCalculator
import com.liuguang.player.player.VideoAspectMode
import com.liuguang.player.player.watchparty.ChatDisplayMessage
import com.liuguang.player.player.watchparty.MemberSyncInput
import com.liuguang.player.player.watchparty.MemberSyncPolicy
import com.liuguang.player.player.watchparty.WatchRoomClient
import com.liuguang.player.player.watchparty.WatchRoomSnapshot
import com.liuguang.player.player.watchparty.WatchRoomUiEvent
import com.liuguang.player.ui.components.NetworkErrorView
import com.liuguang.player.ui.theme.LiuguangTheme
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity() {
    private lateinit var app: LiuguangApp
    private lateinit var playerController: PlayerController
    private lateinit var playbackStarter: PlaybackStarter

    private var itemId: String = ""
    private var intentSeriesId: String? = null
    private var itemTitle: String = ""
    private val itemTitleState = mutableStateOf("")
    private var resumePositionTicks: Long = 0L
    private var tapElapsedMs: Long = 0L
    private var createWatchRoom: Boolean = false
    private var joinWatchRoomCode: String? = null
    private var pendingInitialPaused: Boolean = false
    private var pendingInitialSpeed: Double = 1.0
    private var appliedInitialRoomFlags: Boolean = false

    private var watchRoomClient: WatchRoomClient? = null
    private var watchEventsJob: Job? = null
    private var backgroundDisconnectJob: Job? = null
    private val watchPartyActiveState = mutableStateOf(false)
    private val chatMessagesState = mutableStateOf<List<ChatDisplayMessage>>(emptyList())
    private val floatingBubblesState = mutableStateOf<List<ChatDisplayMessage>>(emptyList())
    private val chatExpandedState = mutableStateOf(false)
    private val hasUnreadChatState = mutableStateOf(false)
    private val showMembersDialogState = mutableStateOf(false)
    private val showHostLeaveDialogState = mutableStateOf(false)
    private val watchPartyToastState = mutableStateOf<String?>(null)
    private val watchPartyToastSeq = mutableIntStateOf(0)
    private var lastMemberSeekAtMs: Long = 0L

    private var currentMediaSourceId: String = ""
    private var currentPlaySessionId: String = ""
    private var progressReportJob: Job? = null
    private var subtitleDownloadJob: Job? = null
    private var transcodeSeekJob: Job? = null
    private var playingReportedForCurrentStart = false
    private var stoppedReported = false
    private var retried403ForCurrentStart = false

    private val progressReportPolicy = ProgressReportPolicy()
    private val stallDetector = StallDetector()
    private val qualityLimitState = mutableStateOf(QualityLimitOption.ORIGINAL)
    private val availableMediaSourcesState = mutableStateOf<List<MediaSource>>(emptyList())
    private val selectedMediaSourceIdState = mutableStateOf<String?>(null)
    private val isTranscodingState = mutableStateOf(false)
    private var baseTranscodingUrl: String? = null
    private val stallPromptVisibleState = mutableStateOf(false)
    private val introRangeState = mutableStateOf<IntroRange?>(null)
    private val seriesEpisodesState = mutableStateOf<List<EmbyItem>>(emptyList())
    private val nextEpisodeState = mutableStateOf<EmbyItem?>(null)
    private val autoNextCancelledState = mutableStateOf(false)
    private var lastUserSeekAtMs: Long = 0L

    private val loadErrorState = mutableStateOf<String?>(null)
    private val reloadTrigger = mutableIntStateOf(0)
    private var pendingPlaybackInfoReason: PlaybackInfoReason = PlaybackInfoReason.START_PLAYBACK
    private val localProxyEnabledState = mutableStateOf(true)
    private val showDiagnosticsState = mutableStateOf(false)
    private val aspectModeState = mutableStateOf(VideoAspectMode.FIT)
    private val speedSession = PlaybackSpeedSession(1.0)
    private val speedSyncGuard = SpeedSyncGuard()
    private val baseSpeedState = mutableDoubleStateOf(1.0)
    private val speedFramedropDecoderState = mutableStateOf(false)
    private val speedDisplayDesyncState = mutableStateOf(false)
    private val fallbackBannerState = mutableStateOf<String?>(null)
    private val autoFallbackReasonState = mutableStateOf<String?>(null)
    private var autoFallbackTriggered = false
    private val isInPipModeState = mutableStateOf(false)
    private var pipSupported = false
    private var pipReceiverRegistered = false
    private var videoSourceRect: Rect? = null
    private var lastFullscreenAspect: Double = 0.0
    private var handedOffToFloating = false
    private val showOverlayPermissionDialogState = mutableStateOf(false)
    private lateinit var audioManager: AudioManager

    private val pipActionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != ACTION_PIP_CONTROL) return
            if (!::playerController.isInitialized || isRestrictedMemberNow()) return
            val stepSec = app.sessionStore.getDoubleTapSeekSeconds().toDouble()
            when (intent.getIntExtra(EXTRA_PIP_CONTROL_TYPE, -1)) {
                PIP_CONTROL_PLAY_PAUSE -> {
                    if (playerController.isPlaying()) {
                        playerController.pause()
                        emitHostState("pause", explicitPaused = true)
                    } else {
                        playerController.play()
                        emitHostState("play", explicitPaused = false)
                    }
                    updatePipParams()
                }
                PIP_CONTROL_SEEK_BACK -> {
                    val target = (playerController.currentPosition() - stepSec).coerceAtLeast(0.0)
                    performSeek(target, exact = false)
                    emitHostState("seek", explicitPos = target)
                }
                PIP_CONTROL_SEEK_FORWARD -> {
                    val dur = playerController.duration().coerceAtLeast(0.0)
                    val raw = (playerController.currentPosition() + stepSec).coerceAtLeast(0.0)
                    val target = if (dur > 0.0) raw.coerceAtMost(dur) else raw
                    performSeek(target, exact = false)
                    emitHostState("seek", explicitPos = target)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as LiuguangApp
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        pipSupported = packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
        playbackStarter = PlaybackStarter(app.apiClient)
        localProxyEnabledState.value = app.sessionStore.isLocalProxyEnabled()
        showDiagnosticsState.value = app.sessionStore.isDiagnosticsEnabled()
        aspectModeState.value = VideoAspectMode.fromId(app.sessionStore.getVideoAspectModeId())
        lastFullscreenAspect = computeRealFullscreenAspect()
        qualityLimitState.value = app.sessionStore.getQualityLimit()
        speedFramedropDecoderState.value = app.sessionStore.isSpeedFramedropDecoderEnabled()
        speedDisplayDesyncState.value = app.sessionStore.isSpeedDisplayDesyncEnabled()
        autoFallbackReasonState.value = app.sessionStore.getDecodeAutoFallbackReason()

        itemId = intent.getStringExtra(EXTRA_ITEM_ID).orEmpty()
        intentSeriesId = intent.getStringExtra(EXTRA_SERIES_ID)?.takeIf { it.isNotBlank() }
        itemTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        itemTitleState.value = itemTitle
        resumePositionTicks = intent.getLongExtra(EXTRA_RESUME_TICKS, 0L)
        tapElapsedMs = intent.getLongExtra(EXTRA_TAP_ELAPSED_MS, SystemClock.elapsedRealtime())
        createWatchRoom = intent.getBooleanExtra(EXTRA_CREATE_ROOM, false)
        joinWatchRoomCode = intent.getStringExtra(EXTRA_ROOM_CODE)?.takeIf { it.isNotBlank() }
        pendingInitialPaused = intent.getBooleanExtra(EXTRA_ROOM_INITIAL_PAUSED, false)
        pendingInitialSpeed = intent.getDoubleExtra(EXTRA_ROOM_INITIAL_SPEED, 1.0)

        if (itemId.isBlank()) {
            finish()
            return
        }

        val returningSession = FloatingPlayerHolder.takeReturning(itemId)
        if (returningSession == null && FloatingPlayerHolder.hasActive()) {
            FloatingPlayerService.stop(this)
        }

        if (returningSession != null) {
            playerController = returningSession.controller
            currentMediaSourceId = returningSession.mediaSourceId
            currentPlaySessionId = returningSession.playSessionId
            isTranscodingState.value = returningSession.isTranscoding
            playingReportedForCurrentStart = true
            stoppedReported = false
            val restoredSpeed = speedSession.setBaseSpeed(returningSession.baseSpeed)
            baseSpeedState.doubleValue = restoredSpeed
            aspectModeState.value = returningSession.aspectMode
            refreshLocalEpisodeAndIntroMetadata()
            startProgressReporter()
        } else {
            val initialMode = DecodeMode.fromId(app.sessionStore.getDecodeModeId())
            val warm = app.playbackPrewarmer.takeWarmController(itemId, initialMode)
            playerController = warm ?: PlayerController(this, initialDecodeMode = initialMode)
            val maxCacheEnabled = app.sessionStore.isPlayerMaxCacheEnabled()
            val maxCacheMb = if (isWifiOrEthernetNetwork()) {
                app.sessionStore.getPlayerMaxCacheWifiMb()
            } else {
                app.sessionStore.getPlayerMaxCacheMobileMb()
            }
            playerController.applyPlaybackCachePolicy(enabled = maxCacheEnabled, maxCacheMb = maxCacheMb)
            playerController.setSpeed(1.0)
            playerController.beginStartupTiming(
                itemId = itemId,
                tapElapsedMs = tapElapsedMs,
                warmMpv = warm != null,
            )

            initWatchPartyIfNeeded()

            // 0.2.7 提前在 setContent 之前启动拉流，与 Compose 首帧渲染并行减少起播延迟
            lifecycleScope.launch {
                startPlayback()
            }
        }

        setContent {
            LiuguangTheme {
                val roomSnapshotState = watchRoomClient?.snapshot?.collectAsState()
                val roomSnapshot = roomSnapshotState?.value ?: WatchRoomSnapshot()
                val inWatchParty = watchPartyActiveState.value && watchRoomClient != null

                BackHandler {
                    handleBackRequest()
                }

                PlayerScreen(
                    title = itemTitleState.value,
                    controller = playerController,
                    loadError = loadErrorState.value,
                    localProxyEnabled = localProxyEnabledState.value,
                    showDiagnostics = showDiagnosticsState.value,
                    aspectMode = aspectModeState.value,
                    baseSpeed = baseSpeedState.doubleValue,
                    isInPipMode = isInPipModeState.value,
                    pipSupported = pipSupported,
                    speedFramedropDecoder = speedFramedropDecoderState.value,
                    speedDisplayDesync = speedDisplayDesyncState.value,
                    fallbackBanner = fallbackBannerState.value,
                    autoFallbackReason = autoFallbackReasonState.value,
                    inWatchParty = inWatchParty,
                    roomSnapshot = roomSnapshot,
                    chatMessages = chatMessagesState.value,
                    floatingBubbles = floatingBubblesState.value,
                    chatExpanded = chatExpandedState.value,
                    hasUnreadChat = hasUnreadChatState.value,
                    showMembersDialog = showMembersDialogState.value,
                    showHostLeaveDialog = showHostLeaveDialogState.value,
                    watchPartyToast = watchPartyToastState.value,
                    watchPartyToastSeq = watchPartyToastSeq.intValue,
                    onClearWatchPartyToast = { watchPartyToastState.value = null },
                    onShowWatchPartyToast = { msg -> showWatchToast(msg) },
                    onToggleChatPanel = {
                        val next = !chatExpandedState.value
                        chatExpandedState.value = next
                        if (next) {
                            hasUnreadChatState.value = false
                            floatingBubblesState.value = emptyList()
                        }
                    },
                    onSendChat = { text -> watchRoomClient?.sendChat(text) },
                    onShowMembersDialog = { show -> showMembersDialogState.value = show },
                    onDismissHostLeaveDialog = { showHostLeaveDialogState.value = false },
                    onConfirmHostLeave = {
                        showHostLeaveDialogState.value = false
                        leaveWatchPartyAndFinish()
                    },
                    onEmitHostState = { reason, explicitPos, explicitPaused, explicitSpeed ->
                        emitHostState(reason, explicitPos, explicitPaused, explicitSpeed)
                    },
                    onSwitchItemFromHost = { newItemId, targetPosSec, targetPaused, targetSpeed ->
                        switchItemFromHost(newItemId, targetPosSec, targetPaused, targetSpeed)
                    },
                    onSelectBaseSpeed = { speed ->
                        if (isRestrictedMemberNow()) {
                            showWatchToast("进度跟随房主")
                            return@PlayerScreen
                        }
                        val active = speedSession.setBaseSpeed(speed)
                        baseSpeedState.doubleValue = speedSession.baseSpeed
                        playerController.setSpeed(active)
                        playerController.applySpeedBoostOptions(
                            boostActive = active > 1.01,
                            framedropDecoder = speedFramedropDecoderState.value,
                            displayDesync = speedDisplayDesyncState.value,
                        )
                        emitHostState("speed", explicitSpeed = active)
                    },
                    onToggleSpeedFramedropDecoder = { enabled ->
                        speedFramedropDecoderState.value = enabled
                        app.sessionStore.setSpeedFramedropDecoderEnabled(enabled)
                    },
                    onToggleSpeedDisplayDesync = { enabled ->
                        speedDisplayDesyncState.value = enabled
                        app.sessionStore.setSpeedDisplayDesyncEnabled(enabled)
                    },
                    onSelectAspectMode = { mode ->
                        aspectModeState.value = mode
                        app.sessionStore.setVideoAspectModeId(mode.id)
                        updatePipParams()
                    },
                    onToggleDiagnostics = { enabled ->
                        showDiagnosticsState.value = enabled
                        app.sessionStore.setDiagnosticsEnabled(enabled)
                    },
                    onSelectDecodeMode = { mode ->
                        autoFallbackReasonState.value = null
                        app.sessionStore.saveDecodeModeId(mode.id, userSelected = true)
                        playerController.switchDecodeMode(mode)
                    },
                    onToggleLocalProxy = { enabled ->
                        app.sessionStore.setLocalProxyEnabled(enabled)
                        localProxyEnabledState.value = enabled
                        resumePositionTicks = TimeTicks.secondsToTicks(playerController.currentPosition())
                        reloadTrigger.intValue++
                    },
                    onApplyFallbackDecision = { decision ->
                        if (decision.shouldFallback && !autoFallbackTriggered) {
                            autoFallbackTriggered = true
                            val reasonLabel = decision.reason?.label ?: "硬解失败"
                            autoFallbackReasonState.value = reasonLabel
                            if (decision.shouldPersist) {
                                app.sessionStore.saveDecodeModeId(
                                    modeId = DecodeMode.HW_COPY.id,
                                    userSelected = false,
                                    fallbackReason = reasonLabel,
                                )
                            } else {
                                app.sessionStore.setLastFailedHwEmbedItemId(decision.nextLastFailedItemId)
                            }
                            playerController.switchDecodeMode(DecodeMode.HW_COPY)
                            fallbackBannerState.value = "已切换到兼容解码（$reasonLabel）"
                        } else if (!decision.shouldFallback && decision.nextLastFailedItemId == null) {
                            app.sessionStore.setLastFailedHwEmbedItemId(null)
                        }
                    },
                    onClearFallbackBanner = { fallbackBannerState.value = null },
                    onEnterPip = { launchFloatingWindowOrPrompt() },
                    onUpdatePipParams = { updatePipParams() },
                    onRetry = {
                        loadErrorState.value = null
                        reloadTrigger.intValue++
                    },
                    onBack = { handleBackRequest() },
                )
            }
        }

        try {
            configureFullscreen()
        } catch (e: Throwable) {
            Log.w(TAG, "configureFullscreen failed", e)
        }
    }

    override fun onStart() {
        super.onStart()
        backgroundDisconnectJob?.cancel()
        backgroundDisconnectJob = null
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (handedOffToFloating) return
        val state = if (::playerController.isInitialized) playerController.state.value else null
        val isPlayingNow = state?.isPlaying == true
        val hasErrorNow = loadErrorState.value != null || state?.errorMessage != null
        if (isPlayingNow && !hasErrorNow && !isFinishing && !watchPartyActiveState.value && Settings.canDrawOverlays(this)) {
            handoffToFloatingWindow(moveToBack = false)
            return
        }
        val shouldAuto = PipPolicy.shouldAutoEnterPip(
            isPlaying = isPlayingNow,
            hasError = hasErrorNow,
            isFinishing = isFinishing,
            pipSupported = pipSupported,
        )
        if (shouldAuto && !isInPictureInPictureMode) {
            enterPipModeIfSupported()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration,
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            registerPipReceiver()
        } else {
            unregisterPipReceiver()
            try {
                configureFullscreen()
            } catch (e: Throwable) {
                Log.w(TAG, "configureFullscreen after PiP exit failed", e)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (handedOffToFloating) return
        if (::playerController.isInitialized && PipPolicy.shouldPauseOnActivityPause(isInPictureInPictureMode)) {
            playerController.pause()
            reportProgressOnPause()
        }
    }

    override fun onStop() {
        super.onStop()
        if (handedOffToFloating) return
        if (::playerController.isInitialized && PipPolicy.shouldPauseOnActivityStop(isInPictureInPictureMode, isFinishing)) {
            playerController.pause()
            reportProgressOnPause()
        }
        if (isFinishing) {
            reportStoppedOnce()
            watchRoomClient?.leaveAndClose()
            watchRoomClient = null
        } else if (watchPartyActiveState.value && watchRoomClient != null) {
            backgroundDisconnectJob?.cancel()
            backgroundDisconnectJob = lifecycleScope.launch {
                delay(BACKGROUND_KEEPALIVE_MS)
                watchRoomClient?.leaveAndClose()
                watchRoomClient = null
                watchPartyActiveState.value = false
            }
        }
    }

    override fun onDestroy() {
        unregisterPipReceiver()
        backgroundDisconnectJob?.cancel()
        watchEventsJob?.cancel()
        progressReportJob?.cancel()
        subtitleDownloadJob?.cancel()
        transcodeSeekJob?.cancel()
        if (!handedOffToFloating) {
            reportStoppedOnce()
            watchRoomClient?.leaveAndClose()
            watchRoomClient = null
            if (::playerController.isInitialized) {
                playerController.release()
            }
            PlayerController.clearDiskCache(this)
        }
        super.onDestroy()
    }

    private fun registerPipReceiver() {
        if (pipReceiverRegistered) return
        try {
            ContextCompat.registerReceiver(
                this,
                pipActionReceiver,
                IntentFilter(ACTION_PIP_CONTROL),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            pipReceiverRegistered = true
        } catch (e: Throwable) {
            Log.w(TAG, "registerPipReceiver failed", e)
        }
    }

    private fun unregisterPipReceiver() {
        if (!pipReceiverRegistered) return
        try {
            unregisterReceiver(pipActionReceiver)
        } catch (_: Throwable) {
        } finally {
            pipReceiverRegistered = false
        }
    }

    private fun buildPipPendingIntent(controlType: Int, requestCode: Int): PendingIntent {
        val intent = Intent(ACTION_PIP_CONTROL)
            .setPackage(packageName)
            .putExtra(EXTRA_PIP_CONTROL_TYPE, controlType)
        return PendingIntent.getBroadcast(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun computeRealFullscreenAspect(): Double {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val b = windowManager.maximumWindowMetrics.bounds
                if (b.width() > 0 && b.height() > 0) {
                    maxOf(b.width(), b.height()).toDouble() / minOf(b.width(), b.height()).toDouble()
                } else {
                    0.0
                }
            } else {
                val dm = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(dm)
                if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                    maxOf(dm.widthPixels, dm.heightPixels).toDouble() / minOf(dm.widthPixels, dm.heightPixels).toDouble()
                } else {
                    0.0
                }
            }
        } catch (_: Throwable) {
            val dm = resources.displayMetrics
            if (dm.widthPixels > 0 && dm.heightPixels > 0) {
                maxOf(dm.widthPixels, dm.heightPixels).toDouble() / minOf(dm.widthPixels, dm.heightPixels).toDouble()
            } else {
                0.0
            }
        }
    }

    private fun buildPipParams(): PictureInPictureParams {
        val state = if (::playerController.isInitialized) playerController.state.value else null
        val realAspect = maxOf(lastFullscreenAspect, computeRealFullscreenAspect())
        val (num, den) = PipPolicy.computeMiniWindowAspectRatio(
            aspectMode = aspectModeState.value,
            videoWidth = state?.videoWidth ?: 0,
            videoHeight = state?.videoHeight ?: 0,
            videoAspect = state?.videoAspect ?: 0.0,
            fullscreenAspect = realAspect,
        )
        val isPlaying = state?.isPlaying == true
        val actions = if (isRestrictedMemberNow()) {
            emptyList()
        } else {
            listOf(
                RemoteAction(
                    AndroidIcon.createWithResource(this, R.drawable.ic_replay_10),
                    "后退",
                    "后退",
                    buildPipPendingIntent(PIP_CONTROL_SEEK_BACK, REQ_PIP_SEEK_BACK),
                ),
                RemoteAction(
                    AndroidIcon.createWithResource(
                        this,
                        if (isPlaying) R.drawable.ic_pause else R.drawable.ic_lg_play_filled,
                    ),
                    if (isPlaying) "暂停" else "播放",
                    if (isPlaying) "暂停" else "播放",
                    buildPipPendingIntent(PIP_CONTROL_PLAY_PAUSE, REQ_PIP_PLAY_PAUSE),
                ),
                RemoteAction(
                    AndroidIcon.createWithResource(this, R.drawable.ic_forward_10),
                    "前进",
                    "前进",
                    buildPipPendingIntent(PIP_CONTROL_SEEK_FORWARD, REQ_PIP_SEEK_FORWARD),
                ),
            )
        }
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(num, den))
            .setActions(actions)
        videoSourceRect?.takeIf { it.width() > 0 && it.height() > 0 }?.let { rect ->
            builder.setSourceRectHint(rect)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val preferOverlay = !watchPartyActiveState.value && Settings.canDrawOverlays(this)
            val canAuto = !preferOverlay && PipPolicy.shouldAutoEnterPip(
                isPlaying = isPlaying,
                hasError = loadErrorState.value != null || state?.errorMessage != null,
                isFinishing = isFinishing,
                pipSupported = pipSupported,
            )
            builder.setAutoEnterEnabled(canAuto)
            builder.setSeamlessResizeEnabled(true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            builder.setExpandedAspectRatio(Rational(num, den))
        }
        return builder.build()
    }

    private fun updatePipParams() {
        if (!pipSupported || !::playerController.isInitialized || isFinishing || isDestroyed) return
        try {
            setPictureInPictureParams(buildPipParams())
        } catch (e: Throwable) {
            Log.w(TAG, "setPictureInPictureParams failed", e)
        }
    }

    private fun enterPipModeIfSupported() {
        if (!pipSupported || isInPictureInPictureMode || isFinishing || isDestroyed) return
        try {
            enterPictureInPictureMode(buildPipParams())
        } catch (e: Throwable) {
            Log.w(TAG, "enterPictureInPictureMode failed", e)
        }
    }

    private fun launchFloatingWindowOrPrompt() {
        if (!::playerController.isInitialized || isFinishing || isDestroyed) return
        if (watchPartyActiveState.value) {
            enterPipModeIfSupported()
            return
        }
        if (Settings.canDrawOverlays(this)) {
            handoffToFloatingWindow(moveToBack = true)
        } else {
            showOverlayPermissionDialogState.value = true
        }
    }

    private fun openOverlayPermissionSettings() {
        showOverlayPermissionDialogState.value = false
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName"),
            )
            startActivity(intent)
        } catch (e: Throwable) {
            Log.w(TAG, "openOverlayPermissionSettings failed", e)
            enterPipModeIfSupported()
        }
    }

    private fun handoffToFloatingWindow(moveToBack: Boolean) {
        if (handedOffToFloating || !::playerController.isInitialized || isFinishing || isDestroyed) return
        val capturedItemId = itemId
        val capturedSourceId = currentMediaSourceId
        val capturedSessionId = currentPlaySessionId
        val capturedTranscoding = isTranscodingState.value
        val capturedApp = app
        val floatingSession = FloatingPlayerHolder.FloatingSession(
            controller = playerController,
            itemId = capturedItemId,
            seriesId = intentSeriesId,
            title = itemTitleState.value,
            mediaSourceId = capturedSourceId,
            playSessionId = capturedSessionId,
            isTranscoding = capturedTranscoding,
            baseSpeed = speedSession.baseSpeed,
            doubleTapSeekSec = app.sessionStore.getDoubleTapSeekSeconds(),
            aspectMode = aspectModeState.value,
            fullscreenAspect = maxOf(lastFullscreenAspect, computeRealFullscreenAspect()),
            onReportProgress = { posSec, isPaused ->
                if (capturedSourceId.isNotBlank()) {
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        capturedApp.apiClient.reportPlayingProgress(
                            PlaybackReportRequest(
                                itemId = capturedItemId,
                                mediaSourceId = capturedSourceId,
                                playSessionId = capturedSessionId,
                                positionTicks = TimeTicks.secondsToTicks(posSec),
                                isPaused = isPaused,
                            ),
                        )
                    }
                }
            },
            onReportStopped = { posSec ->
                capturedApp.pendingResumeRefreshAfterPlayback.set(true)
                if (capturedSourceId.isNotBlank()) {
                    CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                        capturedApp.apiClient.reportPlayingStopped(
                            PlaybackReportRequest(
                                itemId = capturedItemId,
                                mediaSourceId = capturedSourceId,
                                playSessionId = capturedSessionId,
                                positionTicks = TimeTicks.secondsToTicks(posSec),
                                isPaused = true,
                            ),
                        )
                        if (capturedTranscoding && capturedSessionId.isNotBlank()) {
                            capturedApp.apiClient.stopActiveEncodings(capturedSessionId)
                        }
                    }
                }
            },
        )
        FloatingPlayerHolder.setActive(floatingSession)
        handedOffToFloating = true
        progressReportJob?.cancel()
        // Detach old Activity surface BEFORE starting FloatingPlayerService so old surfaceDestroyed
        // never races with or detaches the new floating SurfaceView.
        playerController.detachSurface()
        FloatingPlayerService.start(this)
        if (moveToBack) {
            moveTaskToBack(true)
        }
        finish()
    }

    private fun isWifiOrEthernetNetwork(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val active = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(active) ?: return true
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    private fun initWatchPartyIfNeeded() {
        if (!createWatchRoom && joinWatchRoomCode == null) return
        val client = WatchRoomClient(
            baseClient = app.apiClient.okHttpClient,
            tokenProvider = { app.sessionStore.getSession()?.accessToken.orEmpty() },
            authHeaderProvider = { app.sessionStore.currentAuthHeader() },
        )
        watchRoomClient = client
        watchPartyActiveState.value = true
        watchEventsJob?.cancel()
        watchEventsJob = lifecycleScope.launch {
            client.events.collect { event ->
                when (event) {
                    is WatchRoomUiEvent.ChatReceived -> {
                        val updated = (chatMessagesState.value + event.message).takeLast(MAX_MEMORY_CHAT)
                        chatMessagesState.value = updated
                        if (!chatExpandedState.value) {
                            hasUnreadChatState.value = true
                            floatingBubblesState.value = (floatingBubblesState.value + event.message).takeLast(3)
                            val msgId = event.message.id
                            launch {
                                delay(5_000L)
                                floatingBubblesState.value = floatingBubblesState.value.filterNot { it.id == msgId }
                            }
                        }
                    }
                    WatchRoomUiEvent.HostBecameSelf -> {
                        showWatchToast("你成为房主了")
                    }
                    is WatchRoomUiEvent.HostChanged -> {
                        showWatchToast("房主已交接给 ${event.newHostName}")
                    }
                    WatchRoomUiEvent.Replaced -> {
                        showWatchToast("你在另一台设备进入了房间")
                        watchPartyActiveState.value = false
                        watchRoomClient = null
                        chatExpandedState.value = false
                        showMembersDialogState.value = false
                        showHostLeaveDialogState.value = false
                    }
                    is WatchRoomUiEvent.RoomClosed -> {
                        showWatchToast("房间已解散")
                        watchPartyActiveState.value = false
                        watchRoomClient = null
                        chatExpandedState.value = false
                        showMembersDialogState.value = false
                        showHostLeaveDialogState.value = false
                    }
                    is WatchRoomUiEvent.AccessDenied -> {
                        showWatchToast(event.message.ifBlank { "暂时无法使用一起看" })
                        watchPartyActiveState.value = false
                        watchRoomClient = null
                        chatExpandedState.value = false
                        showMembersDialogState.value = false
                        showHostLeaveDialogState.value = false
                        if (event.upgradeRequired) {
                            app.updateManager.checkForUpdate(manual = false)
                        }
                    }
                    is WatchRoomUiEvent.ServerError -> {
                        if (event.message.isNotBlank()) {
                            showWatchToast(event.message)
                        }
                        if (event.code == "room_not_found") {
                            watchPartyActiveState.value = false
                            watchRoomClient = null
                        }
                    }
                }
            }
        }

        if (createWatchRoom) {
            val rawResumeSec = TimeTicks.ticksToSeconds(resumePositionTicks)
            val startSec = if (rawResumeSec > 3.0) rawResumeSec - 3.0 else 0.0
            client.connectAndCreate(
                itemId = itemId,
                positionSec = startSec,
                paused = false,
                speed = 1.0,
            )
        } else {
            val code = joinWatchRoomCode!!
            client.connectAndJoin(code)
        }
    }

    private fun isRestrictedMemberNow(): Boolean {
        val client = watchRoomClient ?: return false
        if (!watchPartyActiveState.value) return false
        return !client.snapshot.value.isHost
    }

    private fun emitHostState(
        reason: String,
        explicitPos: Double? = null,
        explicitPaused: Boolean? = null,
        explicitSpeed: Double? = null,
    ) {
        val client = watchRoomClient ?: return
        if (!watchPartyActiveState.value) return
        val snap = client.snapshot.value
        if (!snap.isHost || snap.roomCode.isNullOrBlank()) return
        val pos = explicitPos ?: if (::playerController.isInitialized) playerController.currentPosition() else 0.0
        val paused = explicitPaused ?: if (::playerController.isInitialized) !playerController.isPlaying() else false
        val speed = explicitSpeed ?: speedSession.activeSpeed
        client.sendState(
            itemId = itemId,
            positionSec = pos,
            paused = paused,
            speed = speed,
            reason = reason,
        )
    }

    private fun switchItemFromHost(
        newItemId: String,
        targetPosSec: Double,
        targetPaused: Boolean,
        targetSpeed: Double,
    ) {
        if (newItemId.isBlank() || newItemId == itemId) return
        itemId = newItemId
        resumePositionTicks = TimeTicks.secondsToTicks(targetPosSec)
        pendingInitialPaused = targetPaused
        pendingInitialSpeed = targetSpeed
        appliedInitialRoomFlags = false
        lastMemberSeekAtMs = SystemClock.elapsedRealtime()
        lifecycleScope.launch {
            val uid = app.sessionStore.getSession()?.userId
            if (!uid.isNullOrBlank()) {
                try {
                    val detail = app.apiClient.getItemDetail(uid, newItemId)
                    itemTitle = detail.name
                    itemTitleState.value = detail.name
                } catch (_: Exception) {
                }
            }
        }
        reloadTrigger.intValue++
    }

    private fun handleBackRequest() {
        val client = watchRoomClient
        if (watchPartyActiveState.value && client != null && client.snapshot.value.isHost) {
            showHostLeaveDialogState.value = true
            return
        }
        leaveWatchPartyAndFinish()
    }

    private fun leaveWatchPartyAndFinish() {
        watchRoomClient?.leaveAndClose()
        watchRoomClient = null
        watchPartyActiveState.value = false
        finish()
    }

    private fun showWatchToast(message: String) {
        watchPartyToastState.value = message
        watchPartyToastSeq.intValue++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
        }
    }

    private fun configureFullscreen() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun currentWindowBrightness(): Float {
        val attr = window.attributes.screenBrightness
        if (attr in 0.01f..1.0f) return attr
        return try {
            val sys = Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            (sys / 255f).coerceIn(0.01f, 1.0f)
        } catch (_: Exception) {
            0.5f
        }
    }

    private fun setWindowBrightness(fraction: Float): Int {
        val clamped = fraction.coerceIn(0.01f, 1.0f)
        window.attributes = window.attributes.apply {
            screenBrightness = clamped
        }
        return (clamped * 100f).roundToInt().coerceIn(1, 100)
    }

    private fun currentMediaVolumeFraction(): Float {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVol)
        return curVol.toFloat() / maxVol.toFloat()
    }

    private fun setMediaVolumeFraction(fraction: Float): Int {
        val clamped = fraction.coerceIn(0f, 1f)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val target = (clamped * maxVol).roundToInt().coerceIn(0, maxVol)
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (_: Exception) {
        }
        return (clamped * 100f).roundToInt().coerceIn(0, 100)
    }

    private suspend fun startPlayback(
        forceFreshPlaybackInfo: Boolean = false,
        reason: PlaybackInfoReason = pendingPlaybackInfoReason,
    ) {
        pendingPlaybackInfoReason = PlaybackInfoReason.START_PLAYBACK
        val session = app.sessionStore.getSession()
        if (session == null) {
            loadErrorState.value = "登录状态已失效，请重新登录"
            return
        }
        if (!forceFreshPlaybackInfo) {
            retried403ForCurrentStart = false
        }
        loadErrorState.value = null
        refreshLocalEpisodeAndIntroMetadata()
        stallDetector.resetForNewItem()
        stallPromptVisibleState.value = false
        autoNextCancelledState.value = false
        progressReportPolicy.reset()
        try {
            val currentGen = app.playbackPrewarmer.currentPlaybackGeneration()
            val forceFresh = forceFreshPlaybackInfo || qualityLimitState.value != QualityLimitOption.ORIGINAL
            val prefetched = if (forceFresh) {
                null
            } else {
                // Wait briefly if DetailScreen's prefetch for this item is currently in flight
                app.playbackPrewarmer.getOrAwaitPrefetched(session.userId, itemId, session.accessToken)
            }
            val resolved = playbackStarter.resolvePlaybackInfo(
                userId = session.userId,
                itemId = itemId,
                prefetched = prefetched,
                currentPlaybackGeneration = currentGen,
                forceFresh = forceFresh,
                reason = reason,
                startTimeTicks = resumePositionTicks,
            )
            // Mark real playback started on this device so any older prefetched PlaybackInfo is invalidated
            app.playbackPrewarmer.markPlaybackStarted()
            playerController.markPlaybackInfoOk(resolved.fromPrefetch)

            val info = resolved.info
            availableMediaSourcesState.value = info.mediaSources
            val preferredSourceId = selectedMediaSourceIdState.value
            val source = if (!preferredSourceId.isNullOrBlank()) {
                info.mediaSources.firstOrNull { it.id == preferredSourceId } ?: info.mediaSources.firstOrNull()
            } else {
                info.mediaSources.firstOrNull()
            }
            if (source == null) {
                loadErrorState.value = "未找到可用的播放源"
                return
            }
            selectedMediaSourceIdState.value = source.id
            currentMediaSourceId = source.id
            currentPlaySessionId = info.playSessionId
            playingReportedForCurrentStart = false
            stoppedReported = false
            progressReportJob?.cancel()
            transcodeSeekJob?.cancel()

            // Rewind 3 seconds on normal resume (clamped to >= 0); when joining a watch room, jump directly to projected pos
            val rawResumeSec = TimeTicks.ticksToSeconds(resumePositionTicks)
            val startSec = if (joinWatchRoomCode != null) {
                rawResumeSec.coerceAtLeast(0.0)
            } else if (rawResumeSec > 3.0) {
                rawResumeSec - 3.0
            } else {
                0.0
            }
            val startTicks = TimeTicks.secondsToTicks(startSec)

            val streamResolved = app.apiClient.resolvePlaybackStream(
                itemId = itemId,
                mediaSource = source,
                playSessionId = info.playSessionId,
                token = session.accessToken,
                qualityLimit = qualityLimitState.value,
                startTimeTicks = startTicks,
            )
            isTranscodingState.value = streamResolved.isTranscoding
            baseTranscodingUrl = streamResolved.baseTranscodingUrl

            val serverId = app.apiClient.activeServerId()
            val cacheItemKey = if (serverId == ServerProfile.GALLERY_SERVER_ID) itemId else "${serverId}_$itemId"
            val useProxy = localProxyEnabledState.value && !streamResolved.isTranscoding
            val effectiveUrl = if (useProxy) {
                app.localStreamProxy.prepareForPlayback(cacheItemKey, source.id, streamResolved.url)
                val sourceIdForRefresh = source.id
                val uidForRefresh = session.userId
                val tokenForRefresh = session.accessToken
                val headerTimeoutMs = if (app.apiClient.isActiveServerGallery()) {
                    LocalStreamProxy.DEFAULT_UPSTREAM_HEADER_TIMEOUT_MS
                } else {
                    LocalStreamProxy.THIRD_PARTY_HEADER_TIMEOUT_MS
                }
                app.localStreamProxy.registerStream(
                    itemId = cacheItemKey,
                    upstreamUrl = streamResolved.url,
                    mediaSourceId = source.id,
                    headerTimeoutMs = headerTimeoutMs,
                    urlRefresher = {
                        try {
                            kotlinx.coroutines.runBlocking {
                                val refreshedInfo = app.apiClient.getPlaybackInfo(uidForRefresh, itemId)
                                val refreshedSource = refreshedInfo.mediaSources.firstOrNull { it.id == sourceIdForRefresh }
                                    ?: refreshedInfo.mediaSources.firstOrNull()
                                    ?: return@runBlocking null
                                val refreshedResolved = app.apiClient.resolvePlaybackStream(
                                    itemId = itemId,
                                    mediaSource = refreshedSource,
                                    playSessionId = refreshedInfo.playSessionId,
                                    token = tokenForRefresh,
                                    qualityLimit = qualityLimitState.value,
                                    startTimeTicks = 0L,
                                )
                                currentPlaySessionId = refreshedInfo.playSessionId
                                refreshedResolved.url
                            }
                        } catch (_: Exception) {
                            null
                        }
                    },
                )
            } else {
                streamResolved.url
            }

            // Use pre-downloaded local external subtitles if ready; otherwise download in background
            val candidateSubs = resolved.localSubtitles
                ?: app.apiClient.buildExternalSubtitles(itemId, source, session.accessToken)
            val allLocal = candidateSubs.isNotEmpty() &&
                candidateSubs.all { !it.url.startsWith("http://") && !it.url.startsWith("https://") }

            playerController.loadMedia(
                url = effectiveUrl,
                startPositionSec = if (streamResolved.isTranscoding) 0.0 else startSec,
                externalSubtitles = if (allLocal) candidateSubs else emptyList(),
                authHeader = if (useProxy) "" else app.sessionStore.currentAuthHeader(),
            )

            if (candidateSubs.isNotEmpty() && !allLocal) {
                subtitleDownloadJob?.cancel()
                subtitleDownloadJob = lifecycleScope.launch {
                    val downloaded = app.playbackPrewarmer.downloadSubtitlesToCache(itemId, candidateSubs)
                    playerController.attachExternalSubtitles(downloaded)
                }
            }
        } catch (e: ApiException) {
            loadErrorState.value = if (e.statusCode == 403 && watchPartyActiveState.value) {
                "你的账号正在别处播放，先停掉那边再进房"
            } else {
                e.serverMessage
            }
        } catch (_: Exception) {
            loadErrorState.value = "网络异常，点击重试"
        }
    }

    private fun onFirstFrameRendered() {
        if (watchPartyActiveState.value && joinWatchRoomCode != null && !appliedInitialRoomFlags) {
            appliedInitialRoomFlags = true
            if (kotlin.math.abs(pendingInitialSpeed - 1.0) > 0.01) {
                playerController.setSpeed(pendingInitialSpeed)
            }
            if (pendingInitialPaused) {
                playerController.pause()
            }
        } else if (!isRestrictedMemberNow() && PipPolicy.isCustomFixedSpeed(speedSession.baseSpeed)) {
            val fixedSpd = speedSession.activeSpeed
            playerController.setSpeed(fixedSpd)
            playerController.applySpeedBoostOptions(
                boostActive = fixedSpd > 1.01,
                framedropDecoder = speedFramedropDecoderState.value,
                displayDesync = speedDisplayDesyncState.value,
            )
        }
        if (playingReportedForCurrentStart || currentMediaSourceId.isBlank()) return
        app.sessionStore.getActiveServer()?.let { com.liuguang.player.data.ServerActivityStore.watched(this, it) }
        playingReportedForCurrentStart = true
        emitHostState("play")
        val posTicks = TimeTicks.secondsToTicks(playerController.currentPosition())
        playbackStarter.reportStartNonBlocking(
            reportScope = lifecycleScope,
            report = PlaybackReportRequest(
                itemId = itemId,
                mediaSourceId = currentMediaSourceId,
                playSessionId = currentPlaySessionId,
                positionTicks = posTicks,
                isPaused = false,
            ),
            onError = { err ->
                Log.w(TAG, "reportPlayingStart item_id=$itemId failed: ${err.javaClass.simpleName}")
            },
        )
        startProgressReporter()
    }

    private fun refreshLocalEpisodeAndIntroMetadata() {
        val serverId = app.apiClient.activeServerId()
        val cachedDetail = app.detailMemoryCache.get(itemId, serverId)
        val cachedPreview = app.itemPreviewCache.get(itemId, serverId)
        introRangeState.value = cachedDetail?.chapters?.let { IntroSkipDetector.findIntroRange(it) }
        val seriesId = intentSeriesId
            ?: cachedDetail?.seriesId?.takeIf { it.isNotBlank() }
            ?: cachedPreview?.seriesId?.takeIf { it.isNotBlank() }
        if (seriesId != null) {
            val eps = app.seriesEpisodesMemoryCache.get(seriesId, serverId).orEmpty()
            seriesEpisodesState.value = eps
            nextEpisodeState.value = eps.takeIf { it.isNotEmpty() }?.let { EpisodeNavigation.findNextEpisode(it, itemId) }
        } else {
            seriesEpisodesState.value = emptyList()
            nextEpisodeState.value = null
        }
    }

    private fun performSeek(targetSec: Double, exact: Boolean) {
        lastUserSeekAtMs = SystemClock.elapsedRealtime()
        if (isTranscodingState.value && !baseTranscodingUrl.isNullOrBlank()) {
            val baseUrl = baseTranscodingUrl!!
            transcodeSeekJob?.cancel()
            transcodeSeekJob = lifecycleScope.launch {
                // Debounce 500ms in transcoding mode so rapid scrubbing doesn't spam server transcode restarts
                delay(500L)
                val ticks = TimeTicks.secondsToTicks(targetSec)
                val newUrl = PlaybackStreamResolver.withStartTimeTicks(baseUrl, ticks)
                playerController.loadMedia(
                    url = newUrl,
                    startPositionSec = 0.0,
                    externalSubtitles = emptyList(),
                    authHeader = app.sessionStore.currentAuthHeader(),
                )
                reportProgressEvent(isPaused = !playerController.isPlaying(), explicitPosSec = targetSec)
            }
        } else {
            playerController.seekTo(targetSec, exact = exact)
            reportProgressEvent(isPaused = !playerController.isPlaying(), explicitPosSec = targetSec)
        }
    }

    private fun switchQualityLimit(option: QualityLimitOption) {
        if (qualityLimitState.value == option) return
        qualityLimitState.value = option
        app.sessionStore.setQualityLimit(option)
        stallPromptVisibleState.value = false
        val posSec = playerController.currentPosition()
        resumePositionTicks = TimeTicks.secondsToTicks(posSec)
        val oldSession = currentPlaySessionId
        val wasTranscoding = isTranscodingState.value
        if (wasTranscoding && oldSession.isNotBlank()) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                app.apiClient.stopActiveEncodings(oldSession)
            }
        }
        pendingPlaybackInfoReason = PlaybackInfoReason.QUALITY_SWITCH
        reloadTrigger.intValue++
    }

    private fun switchToNextRoute() {
        val active = app.sessionStore.getActiveServer() ?: return
        val nextIdx = ServerRouteSelector.nextFailoverIndex(active.urls.size, active.activeUrlIndex, null) ?: return
        app.sessionStore.updateServer(active.id) { it.copy(activeUrlIndex = nextIdx) }
        stallPromptVisibleState.value = false
        resumePositionTicks = TimeTicks.secondsToTicks(playerController.currentPosition())
        reloadTrigger.intValue++
    }

    private fun playNextEpisodeNow() {
        val next = nextEpisodeState.value ?: return
        switchToEpisode(next, resetPosition = true)
    }

    private fun switchMediaSource(sourceId: String) {
        if (sourceId.isBlank() || sourceId == selectedMediaSourceIdState.value) return
        selectedMediaSourceIdState.value = sourceId
        val posSec = playerController.currentPosition()
        resumePositionTicks = TimeTicks.secondsToTicks(posSec)
        val oldSession = currentPlaySessionId
        val wasTranscoding = isTranscodingState.value
        if (wasTranscoding && oldSession.isNotBlank()) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                app.apiClient.stopActiveEncodings(oldSession)
            }
        }
        reloadTrigger.intValue++
    }

    private fun switchToEpisode(ep: EmbyItem, resetPosition: Boolean = false) {
        if (ep.id == itemId) return
        reportStoppedOnce()
        itemId = ep.id
        itemTitle = ep.name
        itemTitleState.value = ep.name
        selectedMediaSourceIdState.value = null
        availableMediaSourcesState.value = emptyList()
        resumePositionTicks = if (resetPosition) 0L else (ep.userData?.playbackPositionTicks ?: 0L)
        reloadTrigger.intValue++
    }

    private fun reportProgressOnPause() {
        reportProgressEvent(isPaused = true)
    }

    private fun reportProgressEvent(isPaused: Boolean, explicitPosSec: Double? = null) {
        if (!playingReportedForCurrentStart || currentMediaSourceId.isBlank()) return
        val nowMs = SystemClock.elapsedRealtime()
        if (!progressReportPolicy.shouldReportEvent(nowMs)) return
        val posSec = explicitPosSec ?: playerController.currentPosition()
        val report = PlaybackReportRequest(
            itemId = itemId,
            mediaSourceId = currentMediaSourceId,
            playSessionId = currentPlaySessionId,
            positionTicks = TimeTicks.secondsToTicks(posSec),
            isPaused = isPaused,
        )
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            app.apiClient.reportPlayingProgress(report)
        }
    }

    private fun startProgressReporter() {
        progressReportJob?.cancel()
        progressReportJob = lifecycleScope.launch {
            while (isActive) {
                delay(ProgressReportPolicy.PERIODIC_INTERVAL_MS)
                val nowMs = SystemClock.elapsedRealtime()
                if (!progressReportPolicy.shouldReportPeriodic(nowMs)) continue
                val posSec = playerController.currentPosition()
                if (posSec > 0.0 || playerController.isPlaying()) {
                    app.apiClient.reportPlayingProgress(
                        PlaybackReportRequest(
                            itemId = itemId,
                            mediaSourceId = currentMediaSourceId,
                            playSessionId = currentPlaySessionId,
                            positionTicks = TimeTicks.secondsToTicks(posSec),
                            isPaused = !playerController.isPlaying(),
                        )
                    )
                }
            }
        }
    }

    private fun reportStoppedOnce() {
        if (stoppedReported || currentMediaSourceId.isBlank()) return
        stoppedReported = true
        app.pendingResumeRefreshAfterPlayback.set(true)
        val posSec = if (::playerController.isInitialized) {
            playerController.currentPosition()
        } else {
            0.0
        }
        val sessionId = currentPlaySessionId
        val wasTranscoding = isTranscodingState.value
        val report = PlaybackReportRequest(
            itemId = itemId,
            mediaSourceId = currentMediaSourceId,
            playSessionId = sessionId,
            positionTicks = TimeTicks.secondsToTicks(posSec),
            isPaused = true,
        )
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            app.apiClient.reportPlayingStopped(report)
            if (wasTranscoding && sessionId.isNotBlank()) {
                app.apiClient.stopActiveEncodings(sessionId)
            }
        }
    }

    @Composable
    private fun PlayerScreen(
        title: String,
        controller: PlayerController,
        loadError: String?,
        localProxyEnabled: Boolean,
        showDiagnostics: Boolean,
        aspectMode: VideoAspectMode,
        baseSpeed: Double,
        isInPipMode: Boolean,
        pipSupported: Boolean,
        speedFramedropDecoder: Boolean,
        speedDisplayDesync: Boolean,
        fallbackBanner: String?,
        autoFallbackReason: String?,
        inWatchParty: Boolean,
        roomSnapshot: WatchRoomSnapshot,
        chatMessages: List<ChatDisplayMessage>,
        floatingBubbles: List<ChatDisplayMessage>,
        chatExpanded: Boolean,
        hasUnreadChat: Boolean,
        showMembersDialog: Boolean,
        showHostLeaveDialog: Boolean,
        watchPartyToast: String?,
        watchPartyToastSeq: Int,
        onClearWatchPartyToast: () -> Unit,
        onShowWatchPartyToast: (String) -> Unit,
        onToggleChatPanel: () -> Unit,
        onSendChat: (String) -> Unit,
        onShowMembersDialog: (Boolean) -> Unit,
        onDismissHostLeaveDialog: () -> Unit,
        onConfirmHostLeave: () -> Unit,
        onEmitHostState: (reason: String, explicitPos: Double?, explicitPaused: Boolean?, explicitSpeed: Double?) -> Unit,
        onSwitchItemFromHost: (newItemId: String, targetPosSec: Double, targetPaused: Boolean, targetSpeed: Double) -> Unit,
        onSelectBaseSpeed: (Double) -> Unit,
        onToggleSpeedFramedropDecoder: (Boolean) -> Unit,
        onToggleSpeedDisplayDesync: (Boolean) -> Unit,
        onSelectAspectMode: (VideoAspectMode) -> Unit,
        onToggleDiagnostics: (Boolean) -> Unit,
        onSelectDecodeMode: (DecodeMode) -> Unit,
        onToggleLocalProxy: (Boolean) -> Unit,
        onApplyFallbackDecision: (FallbackDecision) -> Unit,
        onClearFallbackBanner: () -> Unit,
        onEnterPip: () -> Unit,
        onUpdatePipParams: () -> Unit,
        onRetry: () -> Unit,
        onBack: () -> Unit,
    ) {
        val state by controller.state.collectAsState()
        val retryTick by reloadTrigger
        val isRestrictedMember = inWatchParty && !roomSnapshot.isHost
        val currentRestrictedMember by rememberUpdatedState(isRestrictedMember)

        // Watch party toast auto-dismiss
        LaunchedEffect(watchPartyToastSeq) {
            if (watchPartyToastSeq > 0) {
                delay(2_500L)
                onClearWatchPartyToast()
            }
        }

        // Host 1-second tick loop
        LaunchedEffect(inWatchParty, roomSnapshot.isHost, roomSnapshot.roomCode) {
            if (!inWatchParty || !roomSnapshot.isHost || roomSnapshot.roomCode.isNullOrBlank()) {
                return@LaunchedEffect
            }
            onEmitHostState("tick", null, null, null)
            while (isActive) {
                delay(1_000L)
                onEmitHostState("tick", null, null, null)
            }
        }

        // Member sync evaluation on every incoming room state or playback state change
        LaunchedEffect(
            inWatchParty,
            roomSnapshot.isHost,
            roomSnapshot.latestStateSeq,
            state.startupTiming.firstFrameMs,
            state.isBuffering,
        ) {
            if (!inWatchParty || roomSnapshot.isHost) return@LaunchedEffect
            val remote = roomSnapshot.latestState ?: return@LaunchedEffect
            val nowMs = SystemClock.elapsedRealtime()
            val action = MemberSyncPolicy.evaluate(
                MemberSyncInput(
                    remoteItemId = remote.itemId,
                    remotePositionSec = remote.positionSec,
                    remotePaused = remote.paused,
                    remoteSpeed = remote.speed,
                    remoteAgeMs = remote.ageMs,
                    stateReceivedAtMs = roomSnapshot.latestStateReceivedAtMs,
                    nowMs = nowMs,
                    localItemId = itemId,
                    localPositionSec = controller.currentPosition(),
                    localPaused = !state.isPlaying,
                    localSpeed = state.playbackSpeed,
                    firstFrameRendered = state.startupTiming.firstFrameMs != null,
                    isBuffering = state.isBuffering,
                    lastSeekAtMs = lastMemberSeekAtMs,
                )
            )
            if (action.switchToItemId != null) {
                onSwitchItemFromHost(
                    action.switchToItemId,
                    action.targetPositionSec,
                    action.setPaused ?: remote.paused,
                    action.setSpeed ?: remote.speed,
                )
                return@LaunchedEffect
            }
            action.setSpeed?.let { spd ->
                controller.setSpeed(spd)
            }
            action.setPaused?.let { shouldPause ->
                if (shouldPause) controller.pause() else controller.play()
            }
            action.seekToSec?.let { targetSec ->
                lastMemberSeekAtMs = nowMs
                controller.seekTo(targetSec, exact = true)
            }
        }

        LaunchedEffect(retryTick) {
            if (retryTick > 0) {
                controller.beginStartupTiming(
                    itemId = itemId,
                    tapElapsedMs = SystemClock.elapsedRealtime(),
                    warmMpv = true,
                )
                startPlayback()
            }
        }

        LaunchedEffect(state.startupTiming.firstFrameMs, state.decodeMode) {
            if (state.startupTiming.firstFrameMs != null) {
                onFirstFrameRendered()
                // Auto-fallback check #1: ONLY after first frame rendered, if hwdec-current is "no" or empty
                if (state.decodeMode == DecodeMode.HW_EMBED && !app.sessionStore.isDecodeModeUserSelected()) {
                    val diag = controller.readDiagnostics()
                    val decision = DecodeFallbackPolicy.evaluateAfterFirstFrame(
                        currentMode = state.decodeMode,
                        userManuallySelected = app.sessionStore.isDecodeModeUserSelected(),
                        firstFrameRendered = true,
                        hwdecCurrent = diag.hwdecCurrent,
                        itemId = itemId,
                        lastFailedItemId = app.sessionStore.getLastFailedHwEmbedItemId(),
                    )
                    onApplyFallbackDecision(decision)
                }
            }
        }

        // Auto-switch HW_EMBED -> HW_COPY (session-only) when a PGS/ASS complex subtitle is active
        LaunchedEffect(state.selectedSubtitleId, state.subtitleTracks, state.decodeMode) {
            val activeSubId = state.selectedSubtitleId ?: return@LaunchedEffect
            val activeSub = state.subtitleTracks.firstOrNull { it.id == activeSubId } ?: return@LaunchedEffect
            if (
                DecodeFallbackPolicy.shouldSwitchToGpuForSubtitle(
                    currentMode = state.decodeMode,
                    userManuallySelected = app.sessionStore.isDecodeModeUserSelected(),
                    selectedSubtitleCodec = activeSub.codec,
                )
            ) {
                controller.switchDecodeMode(DecodeMode.HW_COPY)
                val codecTag = activeSub.codec?.uppercase()?.takeIf { it.isNotBlank() } ?: "特效"
                fallbackBannerState.value = "检测到 $codecTag 字幕，已自动切换兼容渲染"
            }
        }

        // Auto-retry once on HTTP 403 stream error with a fresh PlaybackInfo
        LaunchedEffect(state.lastEndFileError) {
            val err = state.lastEndFileError ?: return@LaunchedEffect
            val lastHttp = app.localStreamProxy.lastUpstreamStatusForItem(itemId)
            if (Http403RetryPolicy.shouldRetryAfterEndFileError(lastHttp, retried403ForCurrentStart)) {
                retried403ForCurrentStart = true
                app.playbackPrewarmer.invalidatePrefetch()
                Log.i(TAG, "stream hit 403 (mpvErr=$err) for item_id=$itemId, retrying once with fresh PlaybackInfo")
                startPlayback(
                    forceFreshPlaybackInfo = true,
                    reason = PlaybackInfoReason.RETRY_403,
                )
            } else if (lastHttp == 403 && inWatchParty) {
                loadErrorState.value = "你的账号正在别处播放，先停掉那边再进房"
            }
        }

        // Auto-fallback check #2: genuine VO / mediacodec_embed init failure (error code or error log)
        LaunchedEffect(state.lastEndFileError, state.voInitErrorDetected, state.decodeMode) {
            val isVoErr = state.voInitErrorDetected ||
                state.lastEndFileError == MPVLib.MpvError.MPV_ERROR_VO_INIT_FAILED
            if (!isVoErr) return@LaunchedEffect
            val decision = DecodeFallbackPolicy.evaluateOnVoError(
                currentMode = state.decodeMode,
                userManuallySelected = app.sessionStore.isDecodeModeUserSelected(),
                itemId = itemId,
                lastFailedItemId = app.sessionStore.getLastFailedHwEmbedItemId(),
            )
            onApplyFallbackDecision(decision)
        }

        LaunchedEffect(fallbackBanner) {
            if (!fallbackBanner.isNullOrBlank()) {
                delay(4_000L)
                onClearFallbackBanner()
            }
        }

        // Stall detection: >= 3 non-seek buffering stalls in 60s while at Original quality
        var prevBuffering by remember { mutableStateOf(false) }
        LaunchedEffect(state.isBuffering) {
            val nowMs = SystemClock.elapsedRealtime()
            val afterFirstFrame = state.startupTiming.firstFrameMs != null
            val recentSeek = (nowMs - lastUserSeekAtMs) < 3_000L
            if (afterFirstFrame && !recentSeek && !prevBuffering && state.isBuffering) {
                val triggered = stallDetector.recordStall(
                    nowMs = nowMs,
                    isOriginalQuality = qualityLimitState.value == QualityLimitOption.ORIGINAL,
                )
                if (triggered) {
                    stallPromptVisibleState.value = true
                }
            }
            prevBuffering = state.isBuffering
        }

        // Auto-advance to next episode on EOF
        LaunchedEffect(state.eofSeq) {
            if (state.eofSeq > 0 && !inWatchParty) {
                val shouldAdvance = AutoNextEpisodePolicy.shouldAutoAdvanceOnEof(
                    hasNextEpisode = nextEpisodeState.value != null,
                    cancelledByUser = autoNextCancelledState.value,
                )
                if (shouldAdvance) {
                    playNextEpisodeNow()
                }
            }
        }

        var controlsVisible by remember { mutableStateOf(true) }
        var isLocked by remember { mutableStateOf(false) }
        var unlockButtonVisible by remember { mutableStateOf(false) }
        var showSubDialog by remember { mutableStateOf(false) }
        var showAudioDialog by remember { mutableStateOf(false) }
        var showSpeedDialog by remember { mutableStateOf(false) }
        var showEpisodesSheet by remember { mutableStateOf(false) }
        var diagnostics by remember { mutableStateOf(PlayerDiagnostics()) }
        var proxyStats by remember { mutableStateOf(ProxyConnectionStats()) }
        var isSeeking by remember { mutableStateOf(false) }
        var seekPreviewSec by remember { mutableFloatStateOf(0f) }

        // Gesture & HUD states
        var longPressSpeedText by remember { mutableStateOf<String?>(null) }
        var seekGesturePrimary by remember { mutableStateOf<String?>(null) }
        var seekGestureDelta by remember { mutableStateOf<String?>(null) }
        var levelHudText by remember { mutableStateOf<String?>(null) }
        var aspectToastText by remember { mutableStateOf<String?>(null) }
        var aspectToastSeq by remember { mutableIntStateOf(0) }
        var speedCatchUpCount by remember { mutableIntStateOf(0) }
        var speedTargetFps by remember { mutableDoubleStateOf(0.0) }

        val currentFramedropDecoder by rememberUpdatedState(speedFramedropDecoder)
        val currentDisplayDesync by rememberUpdatedState(speedDisplayDesync)

        // Speed-up A/V sync guard: polls every 500ms while speed > 1.0x
        LaunchedEffect(state.playbackSpeed > 1.01) {
            if (state.playbackSpeed <= 1.01) {
                speedTargetFps = 0.0
                return@LaunchedEffect
            }
            while (isActive) {
                delay(500L)
                val activeSpd = speedSession.activeSpeed
                if (activeSpd <= 1.01) break
                val diag = controller.readDiagnostics()
                val audioPts = controller.readAudioPts()
                val action = speedSyncGuard.evaluateTick(
                    SpeedMonitorSample(
                        avsyncSec = diag.avsync,
                        audioPtsSec = audioPts,
                        estimatedVfFps = diag.estimatedVfFps,
                        containerFps = diag.containerFps,
                        activeSpeed = activeSpd,
                        nowMs = SystemClock.elapsedRealtime(),
                    )
                )
                speedCatchUpCount = action.catchUpCount
                speedTargetFps = action.targetFps
                if (action.shouldCatchUpSeek) {
                    // 失控兜底才走到这：必须 exact，关键帧 seek 会先退回最近关键帧、跳得更远
                    controller.seekTo(action.catchUpTargetSec, exact = true)
                }
                if (action.downgradedSpeed != null) {
                    val newSpd = if (speedSession.isLongPressActive) {
                        speedSession.overrideLongPressSpeed(action.downgradedSpeed)
                    } else {
                        speedSession.setBaseSpeed(action.downgradedSpeed).also {
                            baseSpeedState.doubleValue = it
                        }
                    }
                    controller.setSpeed(newSpd)
                    if (!action.downgradeNotice.isNullOrBlank()) {
                        if (speedSession.isLongPressActive) {
                            longPressSpeedText = action.downgradeNotice
                        } else {
                            aspectToastText = action.downgradeNotice
                            aspectToastSeq++
                        }
                    }
                }
            }
        }

        LaunchedEffect(aspectToastSeq) {
            if (aspectToastSeq > 0) {
                delay(1_000L)
                aspectToastText = null
            }
        }

        LaunchedEffect(isLocked, unlockButtonVisible) {
            if (isLocked && unlockButtonVisible) {
                delay(3_000L)
                unlockButtonVisible = false
            }
        }

        LaunchedEffect(isInPipMode) {
            if (isInPipMode) {
                showSubDialog = false
                showAudioDialog = false
                showSpeedDialog = false
                showEpisodesSheet = false
            }
        }

        LaunchedEffect(
            state.isPlaying,
            state.videoWidth,
            state.videoHeight,
            state.videoAspect,
            loadError,
            state.errorMessage,
            isRestrictedMember,
        ) {
            if (pipSupported) {
                onUpdatePipParams()
            }
        }

        LaunchedEffect(
            controlsVisible,
            isLocked,
            state.isPlaying,
            isSeeking,
            showSubDialog,
            showAudioDialog,
            showSpeedDialog,
        ) {
            if (
                controlsVisible &&
                !isLocked &&
                state.isPlaying &&
                !isSeeking &&
                !showSubDialog &&
                !showAudioDialog &&
                !showSpeedDialog
            ) {
                delay(4_000L)
                controlsVisible = false
            }
        }

        // 0.3.1 每秒轻量采样实时下载网速（优先 mpv cache-speed，回退 LocalStreamProxy 实时吞吐率）
        // 0.4.16 同步采样 mpv 前向缓冲终点（秒），正常播放时进度条即可实时显示缓存段
        var liveNetSpeedBytesPerSec by remember { mutableDoubleStateOf(0.0) }
        var liveBufferedSec by remember { mutableDoubleStateOf(0.0) }
        val doubleTapSeekSec = remember { app.sessionStore.getDoubleTapSeekSeconds() }
        var lastTapTimeMs by remember { mutableLongStateOf(0L) }
        var lastTapX by remember { mutableFloatStateOf(0f) }
        var pendingSingleTapJob by remember { mutableStateOf<Job?>(null) }
        val tapScope = rememberCoroutineScope()

        LaunchedEffect(itemId, localProxyEnabled) {
            liveBufferedSec = 0.0
            var prevProxyBytes = app.localStreamProxy.totalUpstreamBytesRead
            while (isActive) {
                val mpvSpeed = controller.readCacheSpeedBytesPerSec()
                val curProxyBytes = app.localStreamProxy.totalUpstreamBytesRead
                val proxyDelta = (curProxyBytes - prevProxyBytes).coerceAtLeast(0L).toDouble()
                prevProxyBytes = curProxyBytes
                liveNetSpeedBytesPerSec = if (mpvSpeed > 1.0) mpvSpeed else proxyDelta
                liveBufferedSec = controller.readBufferedEndSec()
                delay(1_000L)
            }
        }

        LaunchedEffect(showDiagnostics, localProxyEnabled) {
            if (showDiagnostics) {
                while (isActive) {
                    diagnostics = controller.readDiagnostics()
                    proxyStats = app.localStreamProxy.getConnectionStats(itemId)
                    delay(1_000L)
                }
            }
        }

        val currentLocked by rememberUpdatedState(isLocked)
        val currentDurationSec by rememberUpdatedState(state.durationSec)
        // 0.4.18 连续快进/快退与双击轻防抖（140ms 内累加偏移，一次性发起 seek，减少废弃 Range 连接）
        var pendingSeekDeltaSec by remember { mutableDoubleStateOf(0.0) }
        var pendingSeekJob by remember { mutableStateOf<Job?>(null) }
        fun scheduleStepSeek(deltaSec: Double, showToast: Boolean = false) {
            pendingSeekDeltaSec += deltaSec
            val accumulated = pendingSeekDeltaSec
            if (showToast) {
                val absSec = kotlin.math.abs(accumulated).toInt().coerceAtLeast(1)
                aspectToastText = if (accumulated < 0) "« ${absSec} 秒" else "${absSec} 秒 »"
                aspectToastSeq++
            }
            pendingSeekJob?.cancel()
            pendingSeekJob = tapScope.launch {
                delay(140L)
                val totalDelta = pendingSeekDeltaSec
                pendingSeekDeltaSec = 0.0
                if (kotlin.math.abs(totalDelta) < 0.1) return@launch
                val maxDur = currentDurationSec.coerceAtLeast(0.0)
                val target = (controller.currentPosition() + totalDelta).let { raw ->
                    val nonNeg = raw.coerceAtLeast(0.0)
                    if (maxDur > 0.0) nonNeg.coerceAtMost(maxDur) else nonNeg
                }
                controller.seekTo(target, exact = false)
                onEmitHostState("seek", target, null, null)
            }
        }
        val density = LocalDensity.current
        val gestureThresholdPx = with(density) { 16.dp.toPx() }
        val longPressStepPx = with(density) { 56.dp.toPx() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clipToBounds(),
        ) {
            val containerWidthPx = constraints.maxWidth.coerceAtLeast(1)
            val containerHeightPx = constraints.maxHeight.coerceAtLeast(1)
            if (!isInPipMode && containerWidthPx > containerHeightPx) {
                lastFullscreenAspect = containerWidthPx.toDouble() / containerHeightPx.toDouble()
            }
            val effectiveAspectMode = if (isInPipMode) {
                PipPolicy.effectiveMiniWindowAspectMode(aspectMode)
            } else {
                aspectMode
            }
            LaunchedEffect(isInPipMode, effectiveAspectMode) {
                controller.setMiniWindowFillPanscan(isInPipMode && effectiveAspectMode == VideoAspectMode.FILL)
            }
            val surfaceSize = remember(
                isInPipMode,
                effectiveAspectMode,
                containerWidthPx,
                containerHeightPx,
                state.videoWidth,
                state.videoHeight,
                state.videoAspect,
                lastFullscreenAspect,
            ) {
                if (isInPipMode) {
                    VideoAspectCalculator.computeMiniWindowSurfaceSize(
                        mode = effectiveAspectMode,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        videoWidth = state.videoWidth,
                        videoHeight = state.videoHeight,
                        videoAspect = state.videoAspect,
                        fullscreenAspect = lastFullscreenAspect,
                    )
                } else {
                    VideoAspectCalculator.computeSurfaceSize(
                        mode = effectiveAspectMode,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        videoWidth = state.videoWidth,
                        videoHeight = state.videoHeight,
                        videoAspect = state.videoAspect,
                    )
                }
            }
            val surfaceWidthDp = with(density) { surfaceSize.widthPx.toDp() }
            val surfaceHeightDp = with(density) { surfaceSize.heightPx.toDp() }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds(),
                contentAlignment = Alignment.Center,
            ) {
                AndroidView(
                    modifier = Modifier
                        .requiredSize(surfaceWidthDp, surfaceHeightDp)
                        .onGloballyPositioned { coords ->
                        if (!isInPipMode) {
                            val b = coords.boundsInWindow()
                            if (b.width > 0f && b.height > 0f) {
                                videoSourceRect = Rect(
                                    b.left.roundToInt(),
                                    b.top.roundToInt(),
                                    b.right.roundToInt(),
                                    b.bottom.roundToInt(),
                                )
                            }
                        }
                    },
                    factory = { ctx ->
                        SurfaceView(ctx).apply {
                            keepScreenOn = true
                            holder.addCallback(object : SurfaceHolder.Callback {
                                override fun surfaceCreated(holder: SurfaceHolder) {
                                    controller.attachSurface(holder.surface)
                                }

                                override fun surfaceChanged(
                                    holder: SurfaceHolder,
                                    format: Int,
                                    width: Int,
                                    height: Int,
                                ) {
                                    controller.setSurfaceSize(width, height, holder.surface)
                                }

                                override fun surfaceDestroyed(holder: SurfaceHolder) {
                                    controller.detachSurface(holder.surface)
                                }
                            })
                        }
                    },
                )
            }

            // Unified gesture layer: tap, long-press speed (1.5x/2x/3x), horizontal seek,
            // left brightness, right volume, and screen-lock suppression (disabled in PiP)
            if (!isInPipMode) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(containerWidthPx, containerHeightPx) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position

                            if (currentLocked) {
                                // Locked: ignore all gestures; a tap only reveals the unlock button
                                var moved = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: event.changes.firstOrNull()
                                        ?: break
                                    val dx = change.position.x - downPos.x
                                    val dy = change.position.y - downPos.y
                                    if (kotlin.math.abs(dx) >= gestureThresholdPx || kotlin.math.abs(dy) >= gestureThresholdPx) {
                                        moved = true
                                    }
                                    if (!change.pressed) {
                                        if (!moved) {
                                            unlockButtonVisible = !unlockButtonVisible
                                        }
                                        break
                                    }
                                }
                                return@awaitEachGesture
                            }

                            var direction = GestureDirection.NONE
                            var longPressActive = false
                            var longPressAnchorX = downPos.x
                            var lastPos = downPos
                            val startPosSec = controller.currentPosition()
                            val startDuration = currentDurationSec
                            val startBrightness = currentWindowBrightness()
                            val startVolume = currentMediaVolumeFraction()
                            var lastSeekDelta = 0.0
                            var lastSeekTarget = startPosSec
                            val longPressDeadline = SystemClock.uptimeMillis() + LONG_PRESS_TIMEOUT_MS

                            try {
                                while (true) {
                                    if (direction == GestureDirection.NONE && !longPressActive) {
                                        val remaining = (longPressDeadline - SystemClock.uptimeMillis()).coerceAtLeast(1L)
                                        val event = withTimeoutOrNull(remaining) { awaitPointerEvent() }
                                        if (event == null) {
                                            // Long-press triggered
                                            if (currentRestrictedMember) {
                                                onShowWatchPartyToast("进度跟随房主")
                                                // Consume until release without changing speed
                                                while (true) {
                                                    val e = awaitPointerEvent()
                                                    val c = e.changes.firstOrNull { it.id == down.id }
                                                        ?: e.changes.firstOrNull()
                                                        ?: break
                                                    if (!c.pressed) break
                                                }
                                                break
                                            }
                                            longPressActive = true
                                            longPressAnchorX = lastPos.x
                                            speedSyncGuard.onLongPressStart()
                                            val startSpd = speedSyncGuard.initialLongPressSpeed()
                                            val spd = speedSession.startLongPress(startSpd)
                                            controller.applySpeedBoostOptions(
                                                boostActive = true,
                                                framedropDecoder = currentFramedropDecoder,
                                                displayDesync = currentDisplayDesync,
                                            )
                                            controller.setSpeed(spd)
                                            onEmitHostState("speed", null, null, spd)
                                            longPressSpeedText = formatSpeedBadge(spd)
                                            continue
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        lastPos = change.position
                                        if (!change.pressed) {
                                            // Single tap vs Double-tap left/right seek
                                            val nowTap = SystemClock.uptimeMillis()
                                            val isDoubleTap = (nowTap - lastTapTimeMs) <= 280L &&
                                                kotlin.math.abs(downPos.x - lastTapX) < containerWidthPx * 0.25f
                                            if (isDoubleTap) {
                                                pendingSingleTapJob?.cancel()
                                                pendingSingleTapJob = null
                                                lastTapTimeMs = 0L
                                                if (currentRestrictedMember) {
                                                    onShowWatchPartyToast("进度跟随房主")
                                                } else {
                                                    val step = doubleTapSeekSec.toDouble()
                                                    when {
                                                        downPos.x < containerWidthPx * 0.45f -> {
                                                            scheduleStepSeek(-step, showToast = true)
                                                        }
                                                        downPos.x > containerWidthPx * 0.55f -> {
                                                            scheduleStepSeek(step, showToast = true)
                                                        }
                                                        else -> {
                                                            if (state.isPlaying) {
                                                                controller.pause()
                                                                onEmitHostState("pause", null, true, null)
                                                            } else {
                                                                controller.play()
                                                                onEmitHostState("play", null, false, null)
                                                            }
                                                        }
                                                    }
                                                }
                                            } else {
                                                lastTapTimeMs = nowTap
                                                lastTapX = downPos.x
                                                pendingSingleTapJob?.cancel()
                                                pendingSingleTapJob = tapScope.launch {
                                                    delay(260L)
                                                    controlsVisible = !controlsVisible
                                                }
                                            }
                                            break
                                        }
                                        val dx = lastPos.x - downPos.x
                                        val dy = lastPos.y - downPos.y
                                        val detected = PlayerGestureMath.determineGestureDirection(
                                            dxPx = dx,
                                            dyPx = dy,
                                            startX = downPos.x,
                                            containerWidthPx = containerWidthPx.toFloat(),
                                            thresholdPx = gestureThresholdPx,
                                        )
                                        if (detected != GestureDirection.NONE) {
                                            direction = detected
                                            change.consume()
                                        }
                                    } else if (longPressActive) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        lastPos = change.position
                                        change.consume()
                                        if (!change.pressed) {
                                            val restored = speedSession.endLongPress()
                                            controller.setSpeed(restored)
                                            controller.applySpeedBoostOptions(
                                                boostActive = restored > 1.01,
                                                framedropDecoder = currentFramedropDecoder,
                                                displayDesync = currentDisplayDesync,
                                            )
                                            val releaseDiag = controller.readDiagnostics()
                                            val alignTarget = speedSyncGuard.evaluateReleaseAlign(
                                                avsyncSec = releaseDiag.avsync,
                                                audioPtsSec = controller.readAudioPts(),
                                                fallbackPosSec = controller.currentPosition(),
                                            )
                                            if (alignTarget != null) {
                                                controller.seekTo(alignTarget, exact = true)
                                            }
                                            onEmitHostState("speed", alignTarget, null, restored)
                                            longPressSpeedText = null
                                            longPressActive = false
                                            break
                                        }
                                        val prevSpd = speedSession.activeSpeed
                                        val draggedSpd = speedSession.updateLongPressDrag(
                                            dxFromAnchorPx = lastPos.x - longPressAnchorX,
                                            stepPx = longPressStepPx,
                                        )
                                        val clampedSpd = speedSyncGuard.clampRequestedSpeed(draggedSpd)
                                        if (clampedSpd != draggedSpd) {
                                            speedSession.overrideLongPressSpeed(clampedSpd)
                                        }
                                        if (clampedSpd != prevSpd) {
                                            window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                            controller.setSpeed(clampedSpd)
                                            onEmitHostState("speed", null, null, clampedSpd)
                                            longPressSpeedText = formatSpeedBadge(clampedSpd)
                                        }
                                    } else {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        lastPos = change.position
                                        change.consume()
                                        val dx = lastPos.x - downPos.x
                                        val dy = lastPos.y - downPos.y

                                        if (!change.pressed) {
                                            if (direction == GestureDirection.HORIZONTAL_SEEK) {
                                                if (currentRestrictedMember) {
                                                    onShowWatchPartyToast("进度跟随房主")
                                                } else if (
                                                    startDuration > 0.0 &&
                                                    !PlayerGestureMath.isSeekCancelled(lastSeekDelta)
                                                ) {
                                                    performSeek(lastSeekTarget, exact = false)
                                                    onEmitHostState("seek", lastSeekTarget, null, null)
                                                }
                                            }
                                            seekGesturePrimary = null
                                            seekGestureDelta = null
                                            levelHudText = null
                                            break
                                        }

                                        when (direction) {
                                            GestureDirection.HORIZONTAL_SEEK -> {
                                                if (currentRestrictedMember) {
                                                    // Suppress horizontal seek preview for watch party member
                                                } else if (startDuration > 0.0) {
                                                    val rawDelta = PlayerGestureMath.calculateSeekDeltaSeconds(
                                                        dxPx = dx,
                                                        containerWidthPx = containerWidthPx.toFloat(),
                                                        durationSec = startDuration,
                                                    )
                                                    val target = (startPosSec + rawDelta).coerceIn(0.0, startDuration)
                                                    val effectiveDelta = target - startPosSec
                                                    lastSeekDelta = effectiveDelta
                                                    lastSeekTarget = target
                                                    seekGesturePrimary =
                                                        "${TimeTicks.formatSeconds(target.toLong())} / ${TimeTicks.formatSeconds(startDuration.toLong())}"
                                                    seekGestureDelta = if (PlayerGestureMath.isSeekCancelled(effectiveDelta)) {
                                                        "松手取消"
                                                    } else {
                                                        PlayerGestureMath.formatSignedDelta(effectiveDelta)
                                                    }
                                                }
                                            }
                                            GestureDirection.LEFT_BRIGHTNESS -> {
                                                val deltaFrac = -dy / (containerHeightPx.toFloat() * 0.65f)
                                                val pct = setWindowBrightness(startBrightness + deltaFrac)
                                                levelHudText = "亮度 $pct%"
                                            }
                                            GestureDirection.RIGHT_VOLUME -> {
                                                val deltaFrac = -dy / (containerHeightPx.toFloat() * 0.65f)
                                                val pct = setMediaVolumeFraction(startVolume + deltaFrac)
                                                levelHudText = "音量 $pct%"
                                            }
                                            GestureDirection.NONE -> Unit
                                        }
                                    }
                                }
                            } finally {
                                if (longPressActive) {
                                    val restored = speedSession.endLongPress()
                                    controller.setSpeed(restored)
                                    controller.applySpeedBoostOptions(
                                        boostActive = restored > 1.01,
                                        framedropDecoder = currentFramedropDecoder,
                                        displayDesync = currentDisplayDesync,
                                    )
                                    longPressSpeedText = null
                                }
                                seekGesturePrimary = null
                                seekGestureDelta = null
                                levelHudText = null
                            }
                        }
                    },
            )
            }

            // Long-press speed badge (top-center, subtle breathing only while held)
            val lgColors = LgTheme.colors
            val motionEnabled = rememberDecorativeMotionEnabled()
            if (!isInPipMode && !longPressSpeedText.isNullOrBlank()) {
                val pulseAlphaState = if (motionEnabled) {
                    val tr = rememberInfiniteTransition(label = "speedPulse")
                    tr.animateFloat(
                        initialValue = 0.65f,
                        targetValue = 1f,
                        animationSpec = infiniteRepeatable(
                            animation = tween(durationMillis = 700, easing = LinearEasing),
                            repeatMode = RepeatMode.Reverse,
                        ),
                        label = "speedPulseAlpha",
                    )
                } else {
                    remember { mutableFloatStateOf(1f) }
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = LgSpacing.s24)
                        .clip(LgTheme.shapes.full)
                        .background(lgColors.playerScrim)
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s8),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
                ) {
                    Text(
                        text = "▶▶",
                        color = lgColors.tint,
                        style = LgTheme.type.footnote,
                        modifier = Modifier.graphicsLayer { alpha = pulseAlphaState.value },
                    )
                    Text(
                        text = longPressSpeedText!!,
                        color = lgColors.label,
                        style = LgTheme.type.headline.tabularNums(),
                    )
                }
            }

            // Center gesture HUD: seek preview / brightness / volume (aspect/double-tap toast rendered separately below)
            val centerPrimary = seekGesturePrimary ?: levelHudText
            if (!isInPipMode && !centerPrimary.isNullOrBlank()) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(LgTheme.shapes.m)
                        .background(lgColors.playerScrim)
                        .padding(horizontal = LgSpacing.s20, vertical = LgSpacing.s12),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = centerPrimary,
                        color = lgColors.label,
                        style = LgTheme.type.headline.tabularNums(),
                    )
                    if (!seekGestureDelta.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(LgSpacing.s4))
                        Text(
                            text = seekGestureDelta!!,
                            color = lgColors.tint,
                            style = LgTheme.type.footnote.tabularNums(),
                        )
                    }
                }
            }

            // Locked mode: only show glass unlock button when tapped
            if (!isInPipMode && isLocked && unlockButtonVisible) {
                PlayerGlassCircleButton(
                    iconRes = R.drawable.ic_lock,
                    contentDescription = "解锁屏幕",
                    onClick = {
                        isLocked = false
                        unlockButtonVisible = false
                        controlsVisible = true
                    },
                    size = 48.dp,
                    iconSize = 22.dp,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = LgSpacing.s24),
                )
            }

            // Aspect ratio / double-tap seek toast (single clean pill, fade in/out at screen center)
            AnimatedVisibility(
                visible = !isInPipMode && centerPrimary.isNullOrBlank() && !aspectToastText.isNullOrBlank(),
                enter = fadeIn(animationSpec = LgMotion.fadeFast()),
                exit = fadeOut(animationSpec = LgMotion.fadeFast()),
                modifier = Modifier.align(Alignment.Center),
            ) {
                PlayerAspectToastPill(label = aspectToastText.orEmpty())
            }

            // Software overlay subtitle for mediacodec_embed mode ("硬解+") — 无背景框，仅保留文字阴影保证清晰度
            if (state.decodeMode == DecodeMode.HW_EMBED && state.overlaySubtitleText.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            start = if (isInPipMode) LgSpacing.s8 else LgSpacing.s32,
                            end = if (isInPipMode) LgSpacing.s8 else LgSpacing.s32,
                            bottom = when {
                                isInPipMode -> 8.dp
                                controlsVisible -> 96.dp
                                else -> 28.dp
                            },
                        ),
                ) {
                    Text(
                        text = state.overlaySubtitleText,
                        color = lgColors.label,
                        style = (if (isInPipMode) LgTheme.type.caption1 else LgTheme.type.headline).copy(
                            shadow = androidx.compose.ui.graphics.Shadow(
                                color = Color.Black.copy(alpha = 0.88f),
                                offset = androidx.compose.ui.geometry.Offset(0f, 2f),
                                blurRadius = 6f,
                            ),
                        ),
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // 0.3.1 播放页右上角实时显示当前下载网速（MB/s 或 KB/s）
            if (!isInPipMode && app.sessionStore.isPlaybackSpeedVisible()) {
            run {
                val bps = liveNetSpeedBytesPerSec.coerceAtLeast(0.0)
                val netLabel = when {
                    bps >= 1024.0 * 1024.0 -> String.format(Locale.US, "%.1f MB/s", bps / (1024.0 * 1024.0))
                    else -> String.format(Locale.US, "%.0f KB/s", bps / 1024.0)
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(
                            top = if (controlsVisible) 66.dp else 18.dp,
                            end = LgSpacing.s16,
                        )
                        .clip(LgTheme.shapes.full)
                        .background(Color.Black.copy(alpha = 0.44f))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = netLabel,
                        color = Color.White.copy(alpha = 0.92f),
                        style = LgTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold).tabularNums(),
                    )
                }
            }
            }

            // Auto-fallback notification banner
            if (!isInPipMode && !fallbackBanner.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = LgSpacing.s24)
                        .clip(LgTheme.shapes.full)
                        .background(lgColors.bgElevated.copy(alpha = 0.88f))
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s8),
                ) {
                    Text(
                        text = fallbackBanner,
                        color = lgColors.label,
                        style = LgTheme.type.footnote,
                    )
                }
            }

            // Diagnostics overlay (toggled from player settings)
            if (!isInPipMode && showDiagnostics) {
                DiagnosticsOverlay(
                    diag = diagnostics,
                    timing = state.startupTiming,
                    mode = state.decodeMode,
                    autoFallbackReason = autoFallbackReason,
                    localProxyEnabled = localProxyEnabled,
                    proxyStats = proxyStats,
                    isSpeedBoost = state.playbackSpeed > 1.01,
                    speedTargetFps = speedTargetFps,
                    speedCatchUpCount = speedCatchUpCount,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = 64.dp, start = LgSpacing.s16),
                )
            }

            val effectiveError = loadError ?: state.errorMessage
            if (effectiveError != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(lgColors.bg.copy(alpha = 0.85f)),
                ) {
                    NetworkErrorView(
                        message = effectiveError,
                        onRetry = onRetry,
                    )
                    com.liuguang.player.ui.components.lg.LgGlassCircleButton(
                        iconRes = R.drawable.ic_lg_back,
                        contentDescription = "返回",
                        onClick = onBack,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(LgSpacing.s16),
                        size = 44.dp,
                        iconSize = 22.dp,
                        iconTint = lgColors.label,
                        backdrop = null,
                    )
                }
            } else {
                if (state.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.align(Alignment.Center),
                        color = lgColors.label,
                    )
                }

                AnimatedVisibility(
                    visible = !isInPipMode && controlsVisible && !isLocked,
                    enter = fadeIn(animationSpec = LgMotion.fadeFast()),
                    exit = fadeOut(animationSpec = LgMotion.fadeFast()),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val duration = state.durationSec.toFloat().coerceAtLeast(0f)
                    val displayPos = if (isSeeking) seekPreviewSec else state.positionSec.toFloat()
                    val bufferedPos = maxOf(
                        liveBufferedSec,
                        state.positionSec + diagnostics.cacheDurationSec,
                    ).toFloat().coerceAtLeast(displayPos)
                    PlayerGlassControlsOverlay(
                        title = title,
                        isPlaying = state.isPlaying,
                        positionSec = displayPos,
                        durationSec = duration,
                        bufferedSec = bufferedPos,
                        isSeeking = isSeeking,
                        isRestrictedMember = isRestrictedMember,
                        showEpisodesButton = seriesEpisodesState.value.isNotEmpty() && !inWatchParty,
                        speedLabel = PipPolicy.formatFixedSpeedButtonLabel(baseSpeed),
                        speedHighlighted = PipPolicy.isCustomFixedSpeed(baseSpeed),
                        showPipButton = true,
                        aspectToastLabel = null,
                        onBack = onBack,
                        onOpenEpisodes = { showEpisodesSheet = true },
                        onOpenSpeed = {
                            if (isRestrictedMember) {
                                onShowWatchPartyToast("进度跟随房主")
                            } else {
                                showSpeedDialog = true
                            }
                        },
                        onOpenSubtitles = { showSubDialog = true },
                        onOpenAudio = { showAudioDialog = true },
                        onRotate = {
                            requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            }
                        },
                        onCycleAspect = {
                            val nextMode = aspectMode.next()
                            onSelectAspectMode(nextMode)
                            aspectToastText = nextMode.label
                            aspectToastSeq++
                        },
                        onEnterPip = onEnterPip,
                        onLock = {
                            isLocked = true
                            controlsVisible = false
                            unlockButtonVisible = true
                        },
                        onSeekBack10 = {
                            if (isRestrictedMember) {
                                onShowWatchPartyToast("进度跟随房主")
                            } else {
                                scheduleStepSeek(-doubleTapSeekSec.toDouble(), showToast = true)
                            }
                        },
                        onTogglePlayPause = {
                            if (isRestrictedMember) {
                                onShowWatchPartyToast("进度跟随房主")
                            } else if (state.isPlaying) {
                                controller.pause()
                                onEmitHostState("pause", null, true, null)
                            } else {
                                controller.play()
                                onEmitHostState("play", null, false, null)
                            }
                        },
                        onSeekForward10 = {
                            if (isRestrictedMember) {
                                onShowWatchPartyToast("进度跟随房主")
                            } else {
                                scheduleStepSeek(doubleTapSeekSec.toDouble(), showToast = true)
                            }
                        },
                        onSeekPreview = { sec ->
                            if (isRestrictedMember) {
                                onShowWatchPartyToast("进度跟随房主")
                            } else {
                                isSeeking = true
                                seekPreviewSec = sec
                            }
                        },
                        onSeekCommit = { sec ->
                            if (!isRestrictedMember && isSeeking) {
                                performSeek(sec.toDouble(), exact = false)
                                onEmitHostState("seek", sec.toDouble(), null, null)
                            }
                            isSeeking = false
                        },
                    )
                }
            }

            // Watch Party persistent overlays (visible even if playback errored so member can stay & chat)
            if (!isInPipMode && inWatchParty) {
                WatchPartyTopPill(
                    snapshot = roomSnapshot,
                    chatExpanded = chatExpanded,
                    hasUnreadChat = hasUnreadChat,
                    onClickMembers = { onShowMembersDialog(true) },
                    onToggleChat = onToggleChatPanel,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(
                            top = if (controlsVisible && !isLocked && effectiveError == null) 58.dp else 14.dp,
                            end = if (chatExpanded) 286.dp else LgSpacing.s16,
                        ),
                )

                val currentToken = app.sessionStore.getSession()?.accessToken
                if (!chatExpanded && floatingBubbles.isNotEmpty()) {
                    WatchPartyFloatingBubbles(
                        messages = floatingBubbles,
                        token = currentToken,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(
                                start = LgSpacing.s16,
                                bottom = if (controlsVisible && !isLocked && effectiveError == null) 88.dp else LgSpacing.s24,
                            ),
                    )
                }

                if (chatExpanded) {
                    WatchPartyChatPanel(
                        messages = chatMessages,
                        token = currentToken,
                        onSend = onSendChat,
                        onClose = onToggleChatPanel,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }

            // Stall prompt banner (original quality, >= 3 stalls in 60s, once per item)
            if (!isInPipMode && stallPromptVisibleState.value && !inWatchParty) {
                val hasMultiRoutes = (app.sessionStore.getActiveServer()?.urls?.size ?: 0) > 1
                if (hasMultiRoutes) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 64.dp, start = LgSpacing.s16, end = LgSpacing.s16)
                            .clip(LgTheme.shapes.m)
                            .background(lgColors.bgElevated.copy(alpha = 0.90f))
                            .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s8),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
                    ) {
                        Text(
                            text = "网络较慢，是否切换线路？",
                            color = lgColors.label,
                            style = LgTheme.type.footnote,
                        )
                        PlayerGlassPillButton(text = "换线路", onClick = { switchToNextRoute() })
                        PlayerGlassPillButton(text = "忽略", onClick = { stallPromptVisibleState.value = false })
                    }
                }
            }

            // Skip Intro button (when server provides IntroStart/IntroEnd chapters)
            val introRange = introRangeState.value
            if (!isInPipMode && !isLocked && !inWatchParty && IntroSkipDetector.shouldShowSkipButton(introRange, state.positionSec)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = LgSpacing.s24, bottom = if (controlsVisible) 96.dp else 28.dp)
                        .lgLiquidGlassButton(
                            onClick = {
                                    introRange?.let { performSeek(it.endSec, exact = false) }
                            },
                            shape = LgTheme.shapes.full,
                            fillColor = lgColors.bgElevated.copy(alpha = 0.88f),
                            inheritBackdrop = false,
                        )
                        .padding(horizontal = LgSpacing.s20, vertical = LgSpacing.s12),
                ) {
                    Text(
                        text = "跳过片头",
                        color = lgColors.label,
                        style = LgTheme.type.headline,
                    )
                }
            }

            // Auto Next Episode countdown card (last 10 seconds)
            val nextEp = nextEpisodeState.value
            if (!isInPipMode && !inWatchParty && AutoNextEpisodePolicy.shouldShowCountdown(
                    hasNextEpisode = nextEp != null,
                    cancelledByUser = autoNextCancelledState.value,
                    positionSec = state.positionSec,
                    durationSec = state.durationSec,
                ) && nextEp != null
            ) {
                val remSec = AutoNextEpisodePolicy.remainingSeconds(state.positionSec, state.durationSec)
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = LgSpacing.s20, bottom = if (controlsVisible) 96.dp else LgSpacing.s24)
                        .clip(LgTheme.shapes.m)
                        .background(lgColors.bgElevated.copy(alpha = 0.90f))
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(LgSpacing.s12),
                ) {
                    Column {
                        Text(
                            text = "${remSec}秒后播放下一集",
                            color = lgColors.tint,
                            style = LgTheme.type.caption1.tabularNums().copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = nextEp.name,
                            color = lgColors.label,
                            style = LgTheme.type.footnote,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PlayerGlassPillButton(text = "立即播放", onClick = { playNextEpisodeNow() })
                    PlayerGlassPillButton(text = "取消", onClick = { autoNextCancelledState.value = true })
                }
            }

            // Watch Party toast banner (e.g. "进度跟随房主", "你成为房主了", rate_limited)
            if (!isInPipMode && !watchPartyToast.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 64.dp)
                        .clip(LgTheme.shapes.full)
                        .background(lgColors.bgElevated.copy(alpha = 0.88f))
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s8),
                ) {
                    Text(
                        text = watchPartyToast,
                        color = lgColors.label,
                        style = LgTheme.type.footnote,
                    )
                }
            }
        }

        if (!isInPipMode && showMembersDialog && inWatchParty) {
            WatchPartyMembersDialog(
                roomCode = roomSnapshot.roomCode,
                hostUserId = roomSnapshot.hostUserId,
                youUserId = roomSnapshot.you?.userId,
                members = roomSnapshot.members,
                token = app.sessionStore.getSession()?.accessToken,
                onDismiss = { onShowMembersDialog(false) },
            )
        }

        if (!isInPipMode && showHostLeaveDialog && inWatchParty) {
            val nextHostName = roomSnapshot.members
                .firstOrNull { it.userId != roomSnapshot.you?.userId }
                ?.name
            HostLeaveConfirmDialog(
                nextHostName = nextHostName,
                onConfirmLeave = onConfirmHostLeave,
                onDismiss = onDismissHostLeaveDialog,
            )
        }

        if (!isInPipMode && showSubDialog) {
            TrackSelectionDialog(
                title = "选择字幕",
                tracks = state.subtitleTracks,
                selectedId = state.selectedSubtitleId,
                includeOffOption = true,
                onSelect = { id ->
                    controller.selectSubtitle(id)
                    reportProgressEvent(isPaused = !state.isPlaying)
                    showSubDialog = false
                },
                onDismiss = { showSubDialog = false },
            )
        }

        if (!isInPipMode && showAudioDialog) {
            TrackSelectionDialog(
                title = "选择音轨",
                tracks = state.audioTracks,
                selectedId = state.selectedAudioId,
                includeOffOption = false,
                onSelect = { id ->
                    if (id != null) {
                        controller.selectAudioTrack(id)
                        reportProgressEvent(isPaused = !state.isPlaying)
                    }
                    showAudioDialog = false
                },
                onDismiss = { showAudioDialog = false },
            )
        }

        if (!isInPipMode && showSpeedDialog) {
            SpeedSelectionDialog(
                currentSpeed = baseSpeed,
                onSelect = { speed ->
                    onSelectBaseSpeed(speed)
                    aspectToastText = "倍速 ${PipPolicy.formatSpeedValue(speed)}"
                    aspectToastSeq++
                    showSpeedDialog = false
                },
                onDismiss = { showSpeedDialog = false },
            )
        }

        if (!isInPipMode && showOverlayPermissionDialogState.value) {
            LgBottomSheet(
                visible = true,
                onDismiss = { showOverlayPermissionDialogState.value = false },
                title = "开启大尺寸悬浮窗",
                initialDetent = LgSheetDetent.Half,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s4),
                    verticalArrangement = Arrangement.spacedBy(LgSpacing.s12),
                ) {
                    Text(
                        text = "开启「显示在其他应用上层」权限后，悬浮小窗默认更大，且支持双指捏合自由放大/缩小。",
                        style = LgTheme.type.footnote,
                        color = LgTheme.colors.label2,
                    )
                    TrackRow(
                        label = "去开启悬浮窗权限（推荐）",
                        selected = true,
                        onClick = { openOverlayPermissionSettings() },
                    )
                    if (pipSupported) {
                        TrackRow(
                            label = "暂用系统小窗（PiP）",
                            selected = false,
                            onClick = {
                                showOverlayPermissionDialogState.value = false
                                enterPipModeIfSupported()
                            },
                        )
                    }
                }
            }
        }

        if (!isInPipMode && showEpisodesSheet && seriesEpisodesState.value.isNotEmpty()) {
            LgBottomSheet(
                visible = true,
                onDismiss = { showEpisodesSheet = false },
                title = "选集（共 ${seriesEpisodesState.value.size} 集）",
                initialDetent = LgSheetDetent.Half,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s8),
                ) {
                    LgEpisodePickerSection(
                        episodes = seriesEpisodesState.value,
                        activeEpisodeId = itemId,
                        onSelectEpisode = { ep ->
                            showEpisodesSheet = false
                            switchToEpisode(ep, resetPosition = false)
                        },
                    )
                    Spacer(modifier = Modifier.height(LgSpacing.s16))
                }
            }
        }

        // 0.2.1.4：已移除播放页“播放设置”弹层，画面比例改为顶栏独立按钮一键循环切换。
    }

    @Composable
    private fun DiagnosticsOverlay(
        diag: PlayerDiagnostics,
        timing: StartupTiming,
        mode: DecodeMode,
        autoFallbackReason: String?,
        localProxyEnabled: Boolean,
        proxyStats: ProxyConnectionStats,
        isSpeedBoost: Boolean,
        speedTargetFps: Double,
        speedCatchUpCount: Int,
        modifier: Modifier = Modifier,
    ) {
        val speedMb = diag.cacheSpeedBytesPerSec / (1024.0 * 1024.0)
        val startupLine = if (timing.firstFrameMs != null) {
            val sec = timing.firstFrameMs / 1000.0
            "起播 ${String.format(Locale.US, "%.1f", sec)} 秒 (pb=${timing.playbackInfoOkMs ?: "-"} load=${timing.loadfileMs ?: "-"} loaded=${timing.fileLoadedMs ?: "-"} first=${timing.firstFrameMs}ms)"
        } else {
            "起播中... (pb=${timing.playbackInfoOkMs ?: "-"} load=${timing.loadfileMs ?: "-"} loaded=${timing.fileLoadedMs ?: "-"}ms)"
        }
        val connLine = if (localProxyEnabled) {
            "连接: ${proxyStats.formatSummary()}"
        } else {
            "连接: 直连"
        }
        val localHitLine = if (localProxyEnabled) {
            "本地命中: ${proxyStats.formatLocalHitSummary()}"
        } else {
            "本地命中: 直连（未走中转）"
        }
        val decodeSuffix = if (!autoFallbackReason.isNullOrBlank()) {
            "（自动回退：$autoFallbackReason）"
        } else {
            ""
        }
        val activeSrv = app.sessionStore.getActiveServer()
        val routeHost = activeSrv?.activeUrl?.let { ServerProfile.extractHost(it) }.orEmpty()
        val routeLatency = activeSrv?.activeUrlLatencyMs?.let { "${it}ms" } ?: "-"
        val routeLine = buildString {
            append("线路: ")
            append(routeHost.ifBlank { "-" })
            append(" (延迟 ")
            append(routeLatency)
            append(")")
            if (isTranscodingState.value) {
                append(" · 服务器转码中")
            }
        }
        val topBlock = buildString {
            appendLine(startupLine)
            appendLine(routeLine)
            appendLine(connLine)
            appendLine(localHitLine)
            appendLine("解码: ${mode.label} (hwdec=${diag.hwdecCurrent})$decodeSuffix")
            append(
                "视频: ${diag.videoCodec} ${diag.width}×${diag.height} " +
                    "fps=${String.format(Locale.US, "%.2f", diag.containerFps)} " +
                    "vf=${String.format(Locale.US, "%.2f", diag.estimatedVfFps)}",
            )
        }
        val syncLine = if (isSpeedBoost) {
            "同步[倍速]: avsync=${String.format(Locale.US, "%.3f", diag.avsync)}s " +
                "vf=${String.format(Locale.US, "%.1f", diag.estimatedVfFps)}/" +
                "目标${String.format(Locale.US, "%.1f", speedTargetFps)} " +
                "追赶=${speedCatchUpCount}次"
        } else {
            "同步/音频: avsync=${String.format(Locale.US, "%.3f", diag.avsync)}s " +
                "ao=${diag.currentAo} ${diag.audioSampleRate}Hz"
        }
        val bottomBlock = buildString {
            appendLine("丢帧: 渲染=${diag.frameDropCount}  解码=${diag.decoderFrameDropCount}")
            appendLine(
                "缓冲: ${String.format(Locale.US, "%.1f", diag.cacheDurationSec)}s  " +
                    (if (app.sessionStore.isPlaybackSpeedVisible()) "网速: ${String.format(Locale.US, "%.2f", speedMb)} MB/s" else ""),
            )
            appendLine(
                "内存: PSS ${String.format(Locale.US, "%.1f", diag.pssMb)}MB  " +
                    "缓存 前${String.format(Locale.US, "%.1f", diag.forwardCacheMb)}MB / " +
                    "后${String.format(Locale.US, "%.1f", diag.backwardCacheMb)}MB",
            )
            append("设备: ${diag.deviceModel} / ${diag.androidVersion}")
        }
        val lgColors = LgTheme.colors
        val diagStyle = LgTheme.type.caption1.tabularNums().copy(fontFamily = FontFamily.Monospace)
        Box(
            modifier = modifier
                .clip(LgTheme.shapes.s)
                .background(lgColors.playerScrim)
                .padding(horizontal = LgSpacing.s12, vertical = LgSpacing.s8),
        ) {
            Column {
                Text(
                    text = topBlock,
                    color = lgColors.label,
                    style = diagStyle,
                )
                Text(
                    text = syncLine,
                    color = if (isSpeedBoost) lgColors.warning else lgColors.label,
                    style = if (isSpeedBoost) diagStyle.copy(fontWeight = FontWeight.Bold) else diagStyle,
                )
                Text(
                    text = bottomBlock,
                    color = lgColors.label,
                    style = diagStyle,
                )
            }
        }
    }

    @Composable
    private fun PlayerSettingsDialog(
        currentMode: DecodeMode,
        currentSpeed: Double,
        currentAspectMode: VideoAspectMode,
        showDiagnostics: Boolean,
        localProxyEnabled: Boolean,
        speedFramedropDecoder: Boolean,
        speedDisplayDesync: Boolean,
        onSelectSpeed: (Double) -> Unit,
        onSelectAspectMode: (VideoAspectMode) -> Unit,
        onToggleDiagnostics: (Boolean) -> Unit,
        onSelectMode: (DecodeMode) -> Unit,
        onToggleProxy: (Boolean) -> Unit,
        onToggleSpeedFramedropDecoder: (Boolean) -> Unit,
        onToggleSpeedDisplayDesync: (Boolean) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val colors = LgTheme.colors
        val hairline = LgSpacing.hairline()
        val speeds = remember { PlaybackSpeedSession.PRESET_SPEEDS }
        val speedLabels = remember(speeds) { speeds.map { formatSpeedLabel(it) } }
        val selectedSpeedIdx = speeds.indexOfFirst { kotlin.math.abs(it - currentSpeed) < 0.01 }.coerceAtLeast(0)

        val qualityOptions = remember { QualityLimitOption.entries }
        val qualityLabels = remember(qualityOptions) { qualityOptions.map { it.label } }
        val selectedQualityIdx = qualityOptions.indexOf(qualityLimitState.value).coerceAtLeast(0)

        val aspectModes = remember { VideoAspectMode.entries }
        val aspectLabels = remember(aspectModes) { aspectModes.map { it.label } }
        val selectedAspectIdx = aspectModes.indexOf(currentAspectMode).coerceAtLeast(0)

        LgBottomSheet(
            visible = true,
            onDismiss = onDismiss,
            title = "播放设置",
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s8),
                verticalArrangement = Arrangement.spacedBy(LgSpacing.s12),
            ) {
                Text(
                    text = "播放速度（本次有效）",
                    style = LgTheme.type.footnote,
                    color = colors.label2,
                )
                LgSegmentedControl(
                    options = speedLabels,
                    selectedIndex = selectedSpeedIdx,
                    onSelect = { idx -> onSelectSpeed(speeds[idx]) },
                )

                Text(
                    text = "画面比例",
                    style = LgTheme.type.footnote,
                    color = colors.label2,
                )
                LgSegmentedControl(
                    options = aspectLabels,
                    selectedIndex = selectedAspectIdx,
                    onSelect = { idx -> onSelectAspectMode(aspectModes[idx]) },
                )

                val mediaSources = availableMediaSourcesState.value
                if (mediaSources.size > 1) {
                    Text(
                        text = "片源版本",
                        style = LgTheme.type.footnote,
                        color = colors.label2,
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(LgTheme.shapes.m)
                            .background(colors.bgElevated2),
                    ) {
                        mediaSources.forEachIndexed { idx, ms ->
                            val selected = ms.id == selectedMediaSourceIdState.value
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        switchMediaSource(ms.id)
                                    }
                                    .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = ms.displayLabel(idx),
                                    style = LgTheme.type.body,
                                    color = if (selected) colors.tint else colors.label,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selected) {
                                    Spacer(modifier = Modifier.width(LgSpacing.s8))
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_lg_check),
                                        contentDescription = null,
                                        tint = colors.tint,
                                        modifier = Modifier.size(LgSpacing.iconListRow),
                                    )
                                }
                            }
                            if (idx < mediaSources.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = LgSpacing.s16)
                                        .height(hairline)
                                        .background(colors.separator),
                                )
                            }
                        }
                    }
                }

                if (!app.apiClient.isActiveServerGallery()) {
                    Text(
                        text = "画质上限（弱网转码兜底）",
                        style = LgTheme.type.footnote,
                        color = colors.label2,
                    )
                    LgSegmentedControl(
                        options = qualityLabels,
                        selectedIndex = selectedQualityIdx,
                        onSelect = { idx ->
                            onDismiss()
                            switchQualityLimit(qualityOptions[idx])
                        },
                    )
                }

                Box(modifier = Modifier.fillMaxWidth().height(hairline).background(colors.separator))

                Text(
                    text = "解码方式",
                    style = LgTheme.type.footnote,
                    color = colors.label2,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(LgTheme.shapes.m)
                        .background(colors.bgElevated2),
                ) {
                    DecodeMode.entries.forEachIndexed { idx, mode ->
                        val selected = mode == currentMode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMode(mode) }
                                .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.label,
                                    style = LgTheme.type.body,
                                    color = if (selected) colors.tint else colors.label,
                                )
                                if (!mode.note.isNullOrBlank()) {
                                    Text(
                                        text = mode.note,
                                        style = LgTheme.type.caption1,
                                        color = colors.label2,
                                    )
                                }
                            }
                            if (selected) {
                                Spacer(modifier = Modifier.width(LgSpacing.s8))
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_lg_check),
                                    contentDescription = null,
                                    tint = colors.tint,
                                    modifier = Modifier.size(LgSpacing.iconListRow),
                                )
                            }
                        }
                        if (idx < DecodeMode.entries.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = LgSpacing.s16)
                                    .height(hairline)
                                    .background(colors.separator),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.fillMaxWidth().height(hairline).background(colors.separator))

                PlayerSwitchRow(
                    title = "显示诊断信息",
                    subtitle = "显示起播耗时、解码与内存统计",
                    checked = showDiagnostics,
                    onCheckedChange = onToggleDiagnostics,
                )
                PlayerSwitchRow(
                    title = "本地中转（实验）",
                    subtitle = "复用 HTTPS 连接加速起播，关闭则直连",
                    checked = localProxyEnabled,
                    onCheckedChange = onToggleProxy,
                )

                Box(modifier = Modifier.fillMaxWidth().height(hairline).background(colors.separator))

                Text(
                    text = "倍速同步实验（对比用）",
                    style = LgTheme.type.footnote,
                    color = colors.label2,
                )
                PlayerSwitchRow(
                    title = "倍速解码丢帧 (decoder+vo)",
                    subtitle = "仅软解生效：硬解下保持 vo 丢帧，避免 MediaCodec 慢动作",
                    checked = speedFramedropDecoder,
                    onCheckedChange = onToggleSpeedFramedropDecoder,
                )
                PlayerSwitchRow(
                    title = "倍速显示异步 (display-desync)",
                    subtitle = "倍速期间切换 video-sync，松手恢复 audio",
                    checked = speedDisplayDesync,
                    onCheckedChange = onToggleSpeedDisplayDesync,
                )

                Spacer(modifier = Modifier.height(LgSpacing.s16))
            }
        }
    }

    @Composable
    private fun PlayerSwitchRow(
        title: String,
        subtitle: String,
        checked: Boolean,
        onCheckedChange: (Boolean) -> Unit,
    ) {
        val colors = LgTheme.colors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onCheckedChange(!checked) }
                .padding(vertical = LgSpacing.s4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = LgTheme.type.body, color = colors.label)
                Text(text = subtitle, style = LgTheme.type.caption1, color = colors.label2)
            }
            Spacer(modifier = Modifier.width(LgSpacing.s12))
            LgSwitch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }

    @Composable
    private fun SpeedSelectionDialog(
        currentSpeed: Double,
        onSelect: (Double) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val colors = LgTheme.colors
        val speeds = remember { PlaybackSpeedSession.PRESET_SPEEDS }
        val rows = remember(speeds) { speeds.chunked(4) }
        LgBottomSheet(
            visible = true,
            onDismiss = onDismiss,
            title = "播放倍速",
            initialDetent = LgSheetDetent.Half,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s4),
                verticalArrangement = Arrangement.spacedBy(LgSpacing.s8),
            ) {
                rows.forEach { rowSpeeds ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
                    ) {
                        rowSpeeds.forEach { speed ->
                            val selected = kotlin.math.abs(speed - currentSpeed) < 0.01
                            val label = PipPolicy.formatSpeedValue(speed)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(LgTheme.shapes.s)
                                    .background(if (selected) colors.tintSoft else colors.bgElevated2)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) colors.tint else Color.White.copy(alpha = 0.08f),
                                        shape = LgTheme.shapes.s,
                                    )
                                    .clickable { onSelect(speed) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = LgTheme.type.subhead.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    ).tabularNums(),
                                    color = if (selected) colors.tint else colors.label,
                                    maxLines = 1,
                                )
                            }
                        }
                        repeat(4 - rowSpeeds.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun TrackSelectionDialog(
        title: String,
        tracks: List<TrackOption>,
        selectedId: Int?,
        includeOffOption: Boolean,
        onSelect: (Int?) -> Unit,
        onDismiss: () -> Unit,
    ) {
        val colors = LgTheme.colors
        LgBottomSheet(
            visible = true,
            onDismiss = onDismiss,
            title = title,
            initialDetent = LgSheetDetent.Half,
        ) {
            if (!includeOffOption && tracks.isEmpty()) {
                Text(
                    text = "无可选轨道",
                    style = LgTheme.type.callout,
                    color = colors.label2,
                    modifier = Modifier.padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s16),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = LgSpacing.pageHorizontal),
                    contentPadding = PaddingValues(bottom = LgSpacing.s8),
                    verticalArrangement = Arrangement.spacedBy(LgSpacing.s8),
                ) {
                    if (includeOffOption) {
                        item(key = "track_off") {
                            TrackRow(
                                label = "关闭字幕",
                                selected = selectedId == null,
                                onClick = { onSelect(null) },
                            )
                        }
                    }
                    items(tracks, key = { "track_${it.id}_${it.isExternal}" }) { track ->
                        TrackRow(
                            label = track.displayLabel(),
                            selected = track.id == selectedId,
                            onClick = { onSelect(track.id) },
                        )
                    }
                }
            }
        }
    }

    @Composable
    private fun TrackRow(
        label: String,
        selected: Boolean,
        onClick: () -> Unit,
    ) {
        val colors = LgTheme.colors
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(LgTheme.shapes.s)
                .background(if (selected) colors.tintSoft else colors.bgElevated2)
                .clickable(onClick = onClick)
                .padding(vertical = LgSpacing.s12, horizontal = LgSpacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = LgTheme.type.body,
                color = if (selected) colors.tint else colors.label,
                modifier = Modifier.weight(1f),
            )
            if (selected) {
                Spacer(modifier = Modifier.width(LgSpacing.s8))
                Icon(
                    painter = painterResource(id = R.drawable.ic_lg_check),
                    contentDescription = null,
                    tint = colors.tint,
                    modifier = Modifier.size(LgSpacing.iconListRow),
                )
            }
        }
    }

    companion object {
        private const val TAG = "PlayerActivity"
        private const val LONG_PRESS_TIMEOUT_MS = 450L
        private const val BACKGROUND_KEEPALIVE_MS = 5 * 60_000L
        private const val MAX_MEMORY_CHAT = 200
        private const val ACTION_PIP_CONTROL = "com.liuguang.player.action.PIP_CONTROL"
        private const val EXTRA_PIP_CONTROL_TYPE = "pip_control_type"
        private const val PIP_CONTROL_PLAY_PAUSE = 1
        private const val PIP_CONTROL_SEEK_BACK = 2
        private const val PIP_CONTROL_SEEK_FORWARD = 3
        private const val REQ_PIP_PLAY_PAUSE = 101
        private const val REQ_PIP_SEEK_BACK = 102
        private const val REQ_PIP_SEEK_FORWARD = 103
        private const val EXTRA_ITEM_ID = "item_id"
        private const val EXTRA_SERIES_ID = "series_id"
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_RESUME_TICKS = "resume_ticks"
        private const val EXTRA_TAP_ELAPSED_MS = "tap_elapsed_ms"
        private const val EXTRA_CREATE_ROOM = "create_room"
        private const val EXTRA_ROOM_CODE = "room_code"
        private const val EXTRA_ROOM_INITIAL_PAUSED = "room_initial_paused"
        private const val EXTRA_ROOM_INITIAL_SPEED = "room_initial_speed"

        private fun formatSpeedLabel(speed: Double): String =
            if (speed == speed.toInt().toDouble()) {
                String.format(Locale.US, "%.1fx", speed)
            } else {
                "${speed}x"
            }

        private fun formatSpeedBadge(speed: Double): String =
            "${String.format(Locale.US, "%.1f", speed)}x ▶▶"

        fun createReturnFromFloatingIntent(
            context: Context,
            itemId: String,
            title: String,
            seriesId: String? = null,
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_ITEM_ID, itemId)
            if (!seriesId.isNullOrBlank()) {
                putExtra(EXTRA_SERIES_ID, seriesId)
            }
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_RESUME_TICKS, 0L)
        }

        fun createIntent(
            context: Context,
            itemId: String,
            title: String,
            resumePositionTicks: Long,
            tapElapsedMs: Long = SystemClock.elapsedRealtime(),
            createRoom: Boolean = false,
            joinRoomCode: String? = null,
            initialPaused: Boolean = false,
            initialSpeed: Double = 1.0,
            seriesId: String? = null,
        ): Intent = Intent(context, PlayerActivity::class.java).apply {
            putExtra(EXTRA_ITEM_ID, itemId)
            if (!seriesId.isNullOrBlank()) {
                putExtra(EXTRA_SERIES_ID, seriesId)
            }
            putExtra(EXTRA_TITLE, title)
            putExtra(EXTRA_RESUME_TICKS, resumePositionTicks)
            putExtra(EXTRA_TAP_ELAPSED_MS, tapElapsedMs)
            putExtra(EXTRA_CREATE_ROOM, createRoom)
            if (!joinRoomCode.isNullOrBlank()) {
                putExtra(EXTRA_ROOM_CODE, joinRoomCode)
            }
            putExtra(EXTRA_ROOM_INITIAL_PAUSED, initialPaused)
            putExtra(EXTRA_ROOM_INITIAL_SPEED, initialSpeed)
        }
    }
}
