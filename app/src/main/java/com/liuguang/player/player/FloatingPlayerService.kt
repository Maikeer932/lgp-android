package com.liuguang.player.player

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import com.liuguang.player.R
import com.liuguang.player.ui.player.PlayerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Large, draggable, resizable overlay floating player window powered by [WindowManager].
 * Solves Android system PiP's tiny fixed default window size while keeping libmpv alive seamlessly.
 */
class FloatingPlayerService : Service() {

    private lateinit var windowManager: WindowManager
    private var rootView: FrameLayout? = null
    private var videoSurfaceView: SurfaceView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var controlsOverlay: FrameLayout? = null
    private var playPauseBtn: ImageView? = null
    private var subtitleView: TextView? = null
    private var sizeLabelView: TextView? = null

    private var session: FloatingPlayerHolder.FloatingSession? = null
    private var widthFraction: Float = PipPolicy.DEFAULT_FLOATING_WIDTH_FRACTION
    private var controlsVisible: Boolean = true
    private var handedBackToActivity: Boolean = false
    private var closedByUser: Boolean = false

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateCollectJob: Job? = null
    private var hideControlsJob: Job? = null
    private var progressReportJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RETURN_FULLSCREEN -> {
                returnToFullscreen()
                return START_NOT_STICKY
            }
            ACTION_CLOSE -> {
                closeAndStopPlayback()
                return START_NOT_STICKY
            }
        }

        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "Missing SYSTEM_ALERT_WINDOW permission, stopping FloatingPlayerService")
            stopSelf()
            return START_NOT_STICKY
        }

        val active = FloatingPlayerHolder.getActive()
        if (active == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (session != null && session !== active) {
            cleanupPreviousSession(session!!)
        }
        session = active
        handedBackToActivity = false
        closedByUser = false

        startForegroundCompat(buildNotification(active.title))
        attachOrRebuildWindow(active)
        startStateObservers(active)
        return START_NOT_STICKY
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "悬浮小窗播放",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "流光播放器悬浮小窗播放状态"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(title: String): Notification {
        val returnIntent = Intent(this, FloatingPlayerService::class.java).apply {
            action = ACTION_RETURN_FULLSCREEN
        }
        val returnPi = PendingIntent.getService(
            this,
            REQ_RETURN,
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val closeIntent = Intent(this, FloatingPlayerService::class.java).apply {
            action = ACTION_CLOSE
        }
        val closePi = PendingIntent.getService(
            this,
            REQ_CLOSE,
            closeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_lg_pip)
            .setContentTitle(title.ifBlank { "流光播放器" })
            .setContentText("悬浮小窗播放中 · 点击返回全屏")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(returnPi)
            .addAction(R.drawable.ic_close, "关闭", closePi)
            .build()
    }

    private fun getScreenBounds(): Pair<Int, Int> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val b = windowManager.maximumWindowMetrics.bounds
                b.width().coerceAtLeast(320) to b.height().coerceAtLeast(320)
            } else {
                val dm = android.util.DisplayMetrics()
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay.getRealMetrics(dm)
                dm.widthPixels.coerceAtLeast(320) to dm.heightPixels.coerceAtLeast(320)
            }
        } catch (_: Throwable) {
            val dm = resources.displayMetrics
            dm.widthPixels.coerceAtLeast(320) to dm.heightPixels.coerceAtLeast(320)
        }
    }

    private fun resolveFullscreenAspect(active: FloatingPlayerHolder.FloatingSession): Double {
        val (sw, sh) = getScreenBounds()
        val realAspect = maxOf(sw, sh).toDouble() / minOf(sw, sh).toDouble()
        return maxOf(active.fullscreenAspect, realAspect)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).roundToInt()

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOrRebuildWindow(active: FloatingPlayerHolder.FloatingSession) {
        removeFloatingView()

        val (screenW, screenH) = getScreenBounds()
        val state = active.controller.state.value
        val effectiveAspectMode = PipPolicy.effectiveMiniWindowAspectMode(active.aspectMode)
        val (winW, winH) = computeContainerSizeForMode(
            screenW = screenW,
            screenH = screenH,
            videoWidth = state.videoWidth,
            videoHeight = state.videoHeight,
            videoAspect = state.videoAspect,
            aspectMode = effectiveAspectMode,
            fullscreenAspect = resolveFullscreenAspect(active),
            fraction = widthFraction,
        )
        val initialSurfaceSize = VideoAspectCalculator.computeMiniWindowSurfaceSize(
            mode = effectiveAspectMode,
            containerWidthPx = winW,
            containerHeightPx = winH,
            videoWidth = state.videoWidth,
            videoHeight = state.videoHeight,
            videoAspect = state.videoAspect,
            fullscreenAspect = resolveFullscreenAspect(active),
        )
        active.controller.setMiniWindowFillPanscan(effectiveAspectMode == VideoAspectMode.FILL)

        val initX = ((screenW - winW) / 2).coerceAtLeast(dp(8))
        val initY = dp(84).coerceAtMost((screenH - winH - dp(24)).coerceAtLeast(0))

        val lp = WindowManager.LayoutParams(
            winW,
            winH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initX
            y = initY
        }
        layoutParams = lp

        val cornerRadiusPx = dp(14).toFloat()
        val container = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            clipChildren = true
            clipToPadding = true
            elevation = dp(8).toFloat()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, cornerRadiusPx)
                    }
                }
                clipToOutline = true
            }
        }

        val surfaceView = SurfaceView(this).apply {
            keepScreenOn = true
            layoutParams = FrameLayout.LayoutParams(
                initialSurfaceSize.widthPx,
                initialSurfaceSize.heightPx,
                Gravity.CENTER,
            )
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) {
                    active.controller.attachSurface(holder.surface)
                    val curLp = this@FloatingPlayerService.layoutParams
                    val cw = curLp?.width?.takeIf { it > 0 } ?: winW
                    val ch = curLp?.height?.takeIf { it > 0 } ?: winH
                    val st = active.controller.state.value
                    val sz = VideoAspectCalculator.computeMiniWindowSurfaceSize(
                        mode = PipPolicy.effectiveMiniWindowAspectMode(active.aspectMode),
                        containerWidthPx = cw,
                        containerHeightPx = ch,
                        videoWidth = st.videoWidth,
                        videoHeight = st.videoHeight,
                        videoAspect = st.videoAspect,
                        fullscreenAspect = resolveFullscreenAspect(active),
                    )
                    active.controller.setSurfaceSize(sz.widthPx, sz.heightPx, holder.surface)
                }

                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                    active.controller.attachSurface(holder.surface)
                    active.controller.setSurfaceSize(width, height, holder.surface)
                }

                override fun surfaceDestroyed(holder: SurfaceHolder) {
                    active.controller.detachSurface(holder.surface)
                }
            })
        }
        videoSurfaceView = surfaceView
        container.addView(surfaceView)

        val subTv = TextView(this).apply {
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER_HORIZONTAL
            setShadowLayer(4f, 0f, 1.5f, Color.BLACK)
            setPadding(dp(10), 0, dp(10), dp(8))
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            )
        }
        subtitleView = subTv
        container.addView(subTv)

        val overlay = buildControlsOverlay(active)
        controlsOverlay = overlay
        container.addView(overlay)

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        var hadPinch = false

        val scaleDetector = ScaleGestureDetector(
            this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                    hadPinch = true
                    hideControlsJob?.cancel()
                    return true
                }

                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val factor = detector.scaleFactor
                    if (!factor.isFinite() || factor <= 0f) return false
                    val nextFrac = (widthFraction * factor).coerceIn(
                        PipPolicy.MIN_FLOATING_WIDTH_FRACTION,
                        PipPolicy.MAX_FLOATING_WIDTH_FRACTION,
                    )
                    if (abs(nextFrac - widthFraction) > 0.004f) {
                        widthFraction = nextFrac
                        sizeLabelView?.text = formatSizeBadge(nextFrac)
                        applyFloatingSize(nextFrac)
                    }
                    return true
                }

                override fun onScaleEnd(detector: ScaleGestureDetector) {
                    if (controlsVisible) {
                        scheduleAutoHideControls()
                    }
                }
            },
        )

        container.setOnTouchListener { _, event ->
            val currentLp = layoutParams ?: return@setOnTouchListener false
            scaleDetector.onTouchEvent(event)
            if (event.pointerCount >= 2 || scaleDetector.isInProgress) {
                hadPinch = true
                return@setOnTouchListener true
            }
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = currentLp.x
                    startY = currentLp.y
                    dragging = false
                    hadPinch = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (hadPinch) return@setOnTouchListener true
                    val dx = (event.rawX - downRawX).roundToInt()
                    val dy = (event.rawY - downRawY).roundToInt()
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val (sw, sh) = getScreenBounds()
                        val (cx, cy) = PipPolicy.clampFloatingPosition(
                            x = startX + dx,
                            y = startY + dy,
                            windowWidth = currentLp.width,
                            windowHeight = currentLp.height,
                            screenWidth = sw,
                            screenHeight = sh,
                            marginPx = dp(4),
                        )
                        currentLp.x = cx
                        currentLp.y = cy
                        try {
                            windowManager.updateViewLayout(container, currentLp)
                        } catch (_: Throwable) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging && !hadPinch) {
                        toggleControlsVisibility()
                    }
                    hadPinch = false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    hadPinch = false
                    true
                }
                else -> false
            }
        }

        rootView = container
        try {
            windowManager.addView(container, lp)
            scheduleAutoHideControls()
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to add floating window", e)
            stopSelf()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildControlsOverlay(active: FloatingPlayerHolder.FloatingSession): FrameLayout {
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.argb(115, 0, 0, 0))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            )
            visibility = if (controlsVisible) View.VISIBLE else View.GONE
        }

        // Top bar: Close | Title | Size cycle pill | Expand to fullscreen
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(4))
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP,
            )
        }

        val closeBtn = makeCircleIconButton(R.drawable.ic_close, "关闭", dp(30), dp(15)) {
            closeAndStopPlayback()
        }
        topBar.addView(closeBtn)

        val titleTv = TextView(this).apply {
            text = active.title
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(dp(8), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        topBar.addView(titleTv)

        val sizeBtn = TextView(this).apply {
            text = formatSizeBadge(widthFraction)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            gravity = Gravity.CENTER
            background = makePillBg()
            setPadding(dp(9), dp(4), dp(9), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                marginEnd = dp(6)
            }
            setOnClickListener {
                widthFraction = PipPolicy.nextFloatingWidthFraction(widthFraction)
                text = formatSizeBadge(widthFraction)
                applyFloatingSize(widthFraction)
                scheduleAutoHideControls()
            }
        }
        sizeLabelView = sizeBtn
        topBar.addView(sizeBtn)

        val expandBtn = makeCircleIconButton(R.drawable.ic_lg_expand, "返回全屏", dp(30), dp(16)) {
            returnToFullscreen()
        }
        topBar.addView(expandBtn)
        overlay.addView(topBar)

        // Center transport row: Back | Play/Pause | Forward
        val centerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER,
            )
        }

        val seekBackBtn = makeCircleIconButton(R.drawable.ic_replay_10, "后退", dp(38), dp(20)) {
            val target = (active.controller.currentPosition() - active.doubleTapSeekSec).coerceAtLeast(0.0)
            active.controller.seekTo(target, exact = false)
            scheduleAutoHideControls()
        }
        centerRow.addView(seekBackBtn)

        val ppBtn = makeCircleIconButton(
            if (active.controller.isPlaying()) R.drawable.ic_pause else R.drawable.ic_lg_play_filled,
            "播放/暂停",
            dp(46),
            dp(24),
        ) {
            if (active.controller.isPlaying()) {
                active.controller.pause()
            } else {
                active.controller.play()
            }
            scheduleAutoHideControls()
        }.apply {
            (layoutParams as? LinearLayout.LayoutParams)?.apply {
                marginStart = dp(14)
                marginEnd = dp(14)
            } ?: run {
                layoutParams = LinearLayout.LayoutParams(dp(46), dp(46)).apply {
                    marginStart = dp(14)
                    marginEnd = dp(14)
                }
            }
        }
        playPauseBtn = ppBtn
        centerRow.addView(ppBtn)

        val seekFwdBtn = makeCircleIconButton(R.drawable.ic_forward_10, "前进", dp(38), dp(20)) {
            val dur = active.controller.duration().coerceAtLeast(0.0)
            val raw = (active.controller.currentPosition() + active.doubleTapSeekSec).coerceAtLeast(0.0)
            val target = if (dur > 0.0) raw.coerceAtMost(dur) else raw
            active.controller.seekTo(target, exact = false)
            scheduleAutoHideControls()
        }
        centerRow.addView(seekFwdBtn)
        overlay.addView(centerRow)

        // Bottom-right corner drag-to-resize handle
        val resizeHandle = TextView(this).apply {
            text = "⤢"
            setTextColor(Color.argb(230, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            background = makeCircleBg()
            layoutParams = FrameLayout.LayoutParams(dp(30), dp(30), Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(6)
                bottomMargin = dp(6)
            }
        }
        var resizeStartRawX = 0f
        var resizeStartW = 0
        resizeHandle.setOnTouchListener { _, event ->
            val currentLp = layoutParams ?: return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    resizeStartRawX = event.rawX
                    resizeStartW = currentLp.width
                    hideControlsJob?.cancel()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val (sw, sh) = getScreenBounds()
                    val shortEdge = minOf(sw, sh).toFloat().coerceAtLeast(320f)
                    val targetW = resizeStartW + (event.rawX - resizeStartRawX)
                    val nextFrac = (targetW / shortEdge).coerceIn(
                        PipPolicy.MIN_FLOATING_WIDTH_FRACTION,
                        PipPolicy.MAX_FLOATING_WIDTH_FRACTION,
                    )
                    widthFraction = nextFrac
                    sizeLabelView?.text = formatSizeBadge(nextFrac)
                    applyFloatingSize(nextFrac)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    scheduleAutoHideControls()
                    true
                }
                else -> false
            }
        }
        overlay.addView(resizeHandle)

        return overlay
    }

    private fun makeCircleBg(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.argb(120, 255, 255, 255).let { Color.argb(115, 20, 22, 28) })
        setStroke(dp(1), Color.argb(55, 255, 255, 255))
    }

    private fun makePillBg(): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(12).toFloat()
        setColor(Color.argb(115, 20, 22, 28))
        setStroke(dp(1), Color.argb(55, 255, 255, 255))
    }

    private fun makeCircleIconButton(
        iconRes: Int,
        desc: String,
        sizePx: Int,
        iconSizePx: Int,
        onClick: () -> Unit,
    ): ImageView {
        val pad = ((sizePx - iconSizePx) / 2).coerceAtLeast(0)
        return ImageView(this).apply {
            setImageResource(iconRes)
            setColorFilter(Color.WHITE)
            contentDescription = desc
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(pad, pad, pad, pad)
            background = makeCircleBg()
            layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            setOnClickListener { onClick() }
        }
    }

    private fun formatSizeBadge(fraction: Float): String = when {
        fraction >= 0.90f -> "特大"
        fraction >= 0.74f -> "大窗"
        else -> "中窗"
    }

    private fun computeContainerSizeForMode(
        screenW: Int,
        screenH: Int,
        videoWidth: Int,
        videoHeight: Int,
        videoAspect: Double,
        aspectMode: VideoAspectMode,
        fullscreenAspect: Double,
        fraction: Float,
    ): Pair<Int, Int> {
        val (num, den) = PipPolicy.computeMiniWindowAspectRatio(
            aspectMode = aspectMode,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            videoAspect = videoAspect,
            fullscreenAspect = fullscreenAspect,
        )
        return PipPolicy.computeFloatingWindowSize(
            screenWidthPx = screenW,
            screenHeightPx = screenH,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            videoAspect = num.toDouble() / den.toDouble(),
            widthFraction = fraction,
        )
    }

    private fun applyFloatingSize(fraction: Float) {
        val currentLp = layoutParams ?: return
        val view = rootView ?: return
        val active = session ?: return
        val (sw, sh) = getScreenBounds()
        val state = active.controller.state.value
        val effectiveMode = PipPolicy.effectiveMiniWindowAspectMode(active.aspectMode)
        val (newW, newH) = computeContainerSizeForMode(
            screenW = sw,
            screenH = sh,
            videoWidth = state.videoWidth,
            videoHeight = state.videoHeight,
            videoAspect = state.videoAspect,
            aspectMode = effectiveMode,
            fullscreenAspect = resolveFullscreenAspect(active),
            fraction = fraction,
        )
        currentLp.width = newW
        currentLp.height = newH
        val (cx, cy) = PipPolicy.clampFloatingPosition(
            x = currentLp.x,
            y = currentLp.y,
            windowWidth = newW,
            windowHeight = newH,
            screenWidth = sw,
            screenHeight = sh,
            marginPx = dp(4),
        )
        currentLp.x = cx
        currentLp.y = cy
        videoSurfaceView?.let { sv ->
            val sz = VideoAspectCalculator.computeMiniWindowSurfaceSize(
                mode = effectiveMode,
                containerWidthPx = newW,
                containerHeightPx = newH,
                videoWidth = state.videoWidth,
                videoHeight = state.videoHeight,
                videoAspect = state.videoAspect,
                fullscreenAspect = resolveFullscreenAspect(active),
            )
            sv.layoutParams = FrameLayout.LayoutParams(sz.widthPx, sz.heightPx, Gravity.CENTER)
            active.controller.setSurfaceSize(sz.widthPx, sz.heightPx, sv.holder.surface)
        }
        try {
            windowManager.updateViewLayout(view, currentLp)
        } catch (_: Throwable) {
        }
    }

    private fun toggleControlsVisibility() {
        controlsVisible = !controlsVisible
        controlsOverlay?.visibility = if (controlsVisible) View.VISIBLE else View.GONE
        if (controlsVisible) {
            scheduleAutoHideControls()
        } else {
            hideControlsJob?.cancel()
        }
    }

    private fun scheduleAutoHideControls() {
        hideControlsJob?.cancel()
        hideControlsJob = serviceScope.launch {
            delay(3_000L)
            controlsVisible = false
            controlsOverlay?.visibility = View.GONE
        }
    }

    private fun startStateObservers(active: FloatingPlayerHolder.FloatingSession) {
        stateCollectJob?.cancel()
        stateCollectJob = serviceScope.launch {
            active.controller.state.collect { st ->
                playPauseBtn?.setImageResource(
                    if (st.isPlaying) R.drawable.ic_pause else R.drawable.ic_lg_play_filled,
                )
                val sub = if (st.decodeMode == DecodeMode.HW_EMBED) st.overlaySubtitleText else ""
                if (sub.isNotBlank()) {
                    subtitleView?.text = sub
                    subtitleView?.visibility = View.VISIBLE
                } else {
                    subtitleView?.visibility = View.GONE
                }
            }
        }

        progressReportJob?.cancel()
        progressReportJob = serviceScope.launch {
            while (isActive) {
                delay(30_000L)
                val pos = active.controller.currentPosition()
                val paused = !active.controller.isPlaying()
                active.onReportProgress?.invoke(pos, paused)
            }
        }
    }

    private fun returnToFullscreen() {
        val active = session ?: run {
            stopSelf()
            return
        }
        handedBackToActivity = true
        stateCollectJob?.cancel()
        hideControlsJob?.cancel()
        progressReportJob?.cancel()
        FloatingPlayerHolder.stageForReturn(active)
        active.controller.setMiniWindowFillPanscan(false)
        removeFloatingView()
        active.controller.detachSurface()
        val intent = PlayerActivity.createReturnFromFloatingIntent(
            context = this,
            itemId = active.itemId,
            title = active.title,
            seriesId = active.seriesId,
        )
        startActivity(intent)
        stopSelf()
    }

    private fun closeAndStopPlayback() {
        closedByUser = true
        val active = session
        session = null
        stateCollectJob?.cancel()
        hideControlsJob?.cancel()
        progressReportJob?.cancel()
        removeFloatingView()
        if (active != null) {
            cleanupPreviousSession(active)
        }
        stopSelf()
    }

    private fun cleanupPreviousSession(target: FloatingPlayerHolder.FloatingSession) {
        val pos = target.controller.currentPosition()
        target.onReportStopped?.invoke(pos)
        target.controller.release()
        FloatingPlayerHolder.clearActive(target)
    }

    private fun removeFloatingView() {
        videoSurfaceView = null
        val view = rootView ?: return
        rootView = null
        try {
            windowManager.removeView(view)
        } catch (_: Throwable) {
        }
    }

    override fun onDestroy() {
        stateCollectJob?.cancel()
        hideControlsJob?.cancel()
        progressReportJob?.cancel()
        removeFloatingView()
        val active = session
        session = null
        if (active != null && !handedBackToActivity && !closedByUser) {
            cleanupPreviousSession(active)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "FloatingPlayerService"
        private const val CHANNEL_ID = "lg_floating_player"
        private const val NOTIFICATION_ID = 4108
        private const val REQ_RETURN = 401
        private const val REQ_CLOSE = 402

        const val ACTION_START = "com.liuguang.player.floating.START"
        const val ACTION_RETURN_FULLSCREEN = "com.liuguang.player.floating.RETURN"
        const val ACTION_CLOSE = "com.liuguang.player.floating.CLOSE"

        fun start(context: Context) {
            val intent = Intent(context, FloatingPlayerService::class.java).apply {
                action = ACTION_START
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingPlayerService::class.java).apply {
                action = ACTION_CLOSE
            }
            context.startService(intent)
        }
    }
}
