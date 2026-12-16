package com.liuguang.player.crash

import android.content.Context
import android.os.Build
import android.util.Log
import com.liuguang.player.BuildConfig
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.SessionStore
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.Executors

@Serializable
data class CrashReportPayload(
    val versionCode: Int,
    val versionName: String,
    val androidVersion: String,
    val deviceModel: String,
    val exceptionClass: String,
    val message: String,
    val stackTrace: List<String>,
    val activityName: String,
)

/**
 * 启动期崩溃保护与崩溃上报（0.2.0.1 第 3 步）。
 * - 崩溃时同步 commit() 启动崩溃计数，并落盘不含用户数据的崩溃 JSON（最多留 5 个）；
 * - 连续启动崩溃 >= 2 次进入纯 View 安全模式；
 * - 主界面首帧后 5 秒清零计数；
 * - 仅在存在画廊账号时向 /lgroom/crash 后台上报待传崩溃文件。
 */
object CrashGuard {
    private const val TAG = "CrashGuard"
    private const val PREFS_NAME = "lg_crash_guard_prefs"
    private const val KEY_STARTUP_CRASH_COUNT = "startup_crash_count"
    private const val CRASH_DIR_NAME = "crash"
    private const val MAX_STORED_FILES = 5
    private const val MAX_MESSAGE_CHARS = 300
    private const val MAX_STACK_LINES = 30
    private const val SAFE_MODE_THRESHOLD = 2
    private const val CRASH_UPLOAD_URL = "${EmbyApiClient.BASE_URL}/lgroom/crash"

    private val json = Json { encodeDefaults = true }
    private val uploadExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var installed = false

    @Volatile
    private var currentActivityName: String = "Unknown"

    fun setCurrentActivity(name: String?) {
        currentActivityName = name?.takeIf { it.isNotBlank() } ?: "Unknown"
    }

    fun shouldEnterSafeMode(crashCount: Int): Boolean = crashCount >= SAFE_MODE_THRESHOLD

    fun getStartupCrashCount(context: Context): Int {
        return try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(KEY_STARTUP_CRASH_COUNT, 0)
        } catch (_: Throwable) {
            0
        }
    }

    fun setStartupCrashCount(context: Context, count: Int) {
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_STARTUP_CRASH_COUNT, count.coerceAtLeast(0))
                .commit()
        } catch (_: Throwable) {
        }
    }

    fun shouldEnterSafeMode(context: Context): Boolean =
        shouldEnterSafeMode(getStartupCrashCount(context))

    fun incrementStartupCrashCount(context: Context): Int {
        val next = getStartupCrashCount(context) + 1
        setStartupCrashCount(context, next)
        return next
    }

    fun markStartupSucceeded(context: Context) {
        setStartupCrashCount(context, 0)
    }

    fun buildPayload(
        throwable: Throwable,
        activityName: String,
        versionCode: Int = BuildConfig.VERSION_CODE,
        versionName: String = BuildConfig.VERSION_NAME,
        androidVersion: String = "${Build.VERSION.RELEASE ?: "unknown"} (API ${Build.VERSION.SDK_INT})",
        deviceModel: String = listOfNotNull(Build.MANUFACTURER, Build.MODEL)
            .joinToString(" ")
            .trim()
            .ifBlank { "unknown" },
    ): CrashReportPayload {
        val rootCause = generateSequence(throwable) { it.cause }.last()
        val rawMsg = (rootCause.message ?: throwable.message).orEmpty()
        val safeMsg = rawMsg.take(MAX_MESSAGE_CHARS)
        val stackLines = rootCause.stackTrace
            .take(MAX_STACK_LINES)
            .map { frame -> "${frame.className}.${frame.methodName}(${frame.fileName ?: "Unknown"}:${frame.lineNumber})" }
        return CrashReportPayload(
            versionCode = versionCode,
            versionName = versionName,
            androidVersion = androidVersion,
            deviceModel = deviceModel,
            exceptionClass = rootCause.javaClass.name,
            message = safeMsg,
            stackTrace = stackLines,
            activityName = activityName.ifBlank { "Unknown" },
        )
    }

    fun serializePayload(payload: CrashReportPayload): String = json.encodeToString(payload)

    fun saveCrashFile(crashDir: File, payload: CrashReportPayload, timestampMs: Long = System.currentTimeMillis()): File {
        crashDir.mkdirs()
        val file = File(crashDir, "$timestampMs.json")
        file.writeText(serializePayload(payload), Charsets.UTF_8)
        pruneOldFiles(crashDir, MAX_STORED_FILES)
        return file
    }

    internal fun pruneOldFiles(crashDir: File, maxFiles: Int = MAX_STORED_FILES) {
        val files = crashDir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.name }
            ?: return
        if (files.size > maxFiles) {
            files.drop(maxFiles).forEach { runCatching { it.delete() } }
        }
    }

    fun crashDir(context: Context): File = File(context.applicationContext.filesDir, CRASH_DIR_NAME)

    fun install(context: Context) {
        if (installed) return
        installed = true
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                incrementStartupCrashCount(appContext)
                val payload = buildPayload(throwable = throwable, activityName = currentActivityName)
                saveCrashFile(crashDir(appContext), payload)
            } catch (_: Throwable) {
                // 崩溃处理器本身绝不再抛异常
            }
            if (previous != null) {
                previous.uncaughtException(thread, throwable)
            }
        }
    }

    /**
     * 后台上传待传崩溃文件；仅当存在流光画廊账号时才上传（他服账号不上报）。
     */
    fun uploadPendingCrashesAsync(
        context: Context,
        okHttpClient: OkHttpClient,
        sessionStore: SessionStore,
    ) {
        val appContext = context.applicationContext
        uploadExecutor.execute {
            try {
                val gallerySession = sessionStore.getGallerySession() ?: return@execute
                val dir = crashDir(appContext)
                val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
                    ?.sortedBy { it.name }
                    ?: return@execute
                if (files.isEmpty()) return@execute

                val mediaType = "application/json; charset=utf-8".toMediaType()
                for (file in files) {
                    val bodyText = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
                    val req = Request.Builder()
                        .url(CRASH_UPLOAD_URL)
                        .addHeader("X-Emby-Token", gallerySession.accessToken)
                        .addHeader("X-LG-App-Version", BuildConfig.VERSION_CODE.toString())
                        .post(bodyText.toRequestBody(mediaType))
                        .build()
                    val ok = try {
                        okHttpClient.newCall(req).execute().use { resp -> resp.isSuccessful }
                    } catch (e: Throwable) {
                        Log.w(TAG, "upload crash failed: ${e.javaClass.simpleName}")
                        false
                    }
                    if (ok) {
                        runCatching { file.delete() }
                    } else {
                        break
                    }
                }
            } catch (e: Throwable) {
                Log.w(TAG, "uploadPendingCrashesAsync error", e)
            }
        }
    }
}
