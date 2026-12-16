package com.liuguang.player.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.liuguang.player.BuildConfig
import com.liuguang.player.data.SessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data object UpToDate : UpdateUiState()
    data class Available(
        val manifest: UpdateManifest,
        val forceUpdate: Boolean,
    ) : UpdateUiState()

    data class Downloading(
        val manifest: UpdateManifest,
        val forceUpdate: Boolean,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateUiState()

    data class ReadyToInstall(
        val manifest: UpdateManifest,
        val forceUpdate: Boolean,
        val apkFile: File,
    ) : UpdateUiState()

    data class Error(
        val message: String,
        val manifest: UpdateManifest? = null,
        val forceUpdate: Boolean = false,
    ) : UpdateUiState()
}

class AppUpdateManager(
    context: Context,
    private val okHttpClient: OkHttpClient,
    private val sessionStore: SessionStore,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val updateDir = File(appContext.cacheDir, "update").apply { mkdirs() }
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val _isPlayingVideo = MutableStateFlow(false)
    val isPlayingVideo: StateFlow<Boolean> = _isPlayingVideo.asStateFlow()

    private var downloadJob: Job? = null

    fun setVideoPlaying(playing: Boolean) {
        _isPlayingVideo.value = playing
    }

    /**
     * Deletes previously downloaded update APKs on next app launch to reclaim cache space.
     */
    fun cleanupOldUpdateFiles() {
        scope.launch {
            try {
                updateDir.listFiles()?.forEach { it.deleteRecursively() }
            } catch (_: Exception) {
            }
        }
    }

    fun dismissIfOptional() {
        val cur = _state.value
        val forced = when (cur) {
            is UpdateUiState.Available -> cur.forceUpdate
            is UpdateUiState.Downloading -> cur.forceUpdate
            is UpdateUiState.ReadyToInstall -> cur.forceUpdate
            is UpdateUiState.Error -> cur.forceUpdate
            else -> false
        }
        if (!forced) {
            downloadJob?.cancel()
            _state.value = UpdateUiState.Idle
        }
    }

    fun clearUpToDateBanner() {
        if (_state.value is UpdateUiState.UpToDate) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun checkForUpdate(manual: Boolean = false) {
        // Always use the Liuguang Gallery account token; NEVER send requests when no Gallery account exists
        val session = sessionStore.getGallerySession() ?: return
        val now = System.currentTimeMillis()
        if (!manual && !AppUpdatePolicy.shouldAutoCheck(sessionStore.getLastUpdateCheckMs(), now, _isPlayingVideo.value)) {
            return
        }
        if (_state.value is UpdateUiState.Downloading || _state.value is UpdateUiState.Checking) {
            return
        }
        scope.launch {
            if (manual) {
                _state.value = UpdateUiState.Checking
            }
            try {
                val req = Request.Builder()
                    .url("$UPDATE_BASE_URL/latest.json")
                    .header("X-Emby-Token", session.accessToken)
                    .get()
                    .build()
                val manifest = okHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val body = resp.body?.string().orEmpty()
                    json.decodeFromString<UpdateManifest>(body)
                }
                sessionStore.setLastUpdateCheckMs(System.currentTimeMillis())
                val decision = AppUpdatePolicy.evaluateManifest(BuildConfig.VERSION_CODE, manifest)
                if (decision.hasUpdate) {
                    _state.value = UpdateUiState.Available(
                        manifest = manifest,
                        forceUpdate = decision.forceUpdate,
                    )
                } else if (manual) {
                    _state.value = UpdateUiState.UpToDate
                }
            } catch (e: Exception) {
                Log.d(TAG, "checkForUpdate failed: ${e.javaClass.simpleName}")
                if (manual) {
                    _state.value = UpdateUiState.Error("检查更新失败，请稍后重试")
                }
            }
        }
    }

    fun startDownload(manifest: UpdateManifest, forceUpdate: Boolean) {
        val session = sessionStore.getGallerySession() ?: return
        downloadJob?.cancel()
        downloadJob = scope.launch {
            updateDir.mkdirs()
            val safeName = File(manifest.file).name.let { name ->
                if (name.endsWith(".apk", ignoreCase = true)) name else "$name.apk"
            }
            val finalFile = File(updateDir, safeName)
            val partFile = File(updateDir, "$safeName.part")

            try {
                // If already downloaded (finalFile or partFile) and SHA-256 matches, rename to .apk FIRST, then verify
                val cachedCandidate = when {
                    AppUpdatePolicy.shouldSkipDownload(
                        existingFileExists = finalFile.exists() && finalFile.length() > 0L,
                        existingFileSha256 = if (finalFile.exists()) computeFileSha256(finalFile) else null,
                        expectedSha256 = manifest.sha256,
                    ) -> finalFile
                    AppUpdatePolicy.shouldSkipDownload(
                        existingFileExists = partFile.exists() && partFile.length() > 0L,
                        existingFileSha256 = if (partFile.exists()) computeFileSha256(partFile) else null,
                        expectedSha256 = manifest.sha256,
                    ) -> partFile
                    else -> null
                }
                if (cachedCandidate != null) {
                    if (cachedCandidate != finalFile) {
                        renamePartToFinalApk(partFile, finalFile)
                    }
                    val verifyResult = verifyRenamedApkFile(finalFile)
                    if (verifyResult.isSuccess) {
                        if (verifyResult.certDelegatedToSystem) {
                            Log.i(TAG, "APK cert delegated to system installer (证书由系统校验)")
                        }
                        _state.value = UpdateUiState.ReadyToInstall(manifest, forceUpdate, finalFile)
                        return@launch
                    } else {
                        finalFile.delete()
                        _state.value = UpdateUiState.Error(
                            message = verifyResult.failure!!.userMessage,
                            manifest = manifest,
                            forceUpdate = forceUpdate,
                        )
                        return@launch
                    }
                }
                if (finalFile.exists()) {
                    finalFile.delete()
                }

                var existingBytes = if (partFile.exists()) partFile.length() else 0L
                if (manifest.size > 0L && existingBytes > manifest.size) {
                    partFile.delete()
                    existingBytes = 0L
                }

                _state.value = UpdateUiState.Downloading(
                    manifest = manifest,
                    forceUpdate = forceUpdate,
                    downloadedBytes = existingBytes,
                    totalBytes = manifest.size,
                )

                val reqBuilder = Request.Builder()
                    .url("$UPDATE_BASE_URL/$safeName")
                    .header("X-Emby-Token", session.accessToken)
                    .get()
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 416) {
                        partFile.delete()
                        throw IllegalStateException("Range invalid, retry")
                    }
                    if (resp.code != 200 && resp.code != 206) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val append = resp.code == 206 && existingBytes > 0L
                    var downloaded = if (append) existingBytes else 0L
                    val contentLen = resp.body?.contentLength() ?: -1L
                    val totalBytes = when {
                        manifest.size > 0L -> manifest.size
                        contentLen > 0L -> downloaded + contentLen
                        else -> 0L
                    }
                    val input = resp.body?.byteStream() ?: throw IllegalStateException("Empty body")
                    FileOutputStream(partFile, append).use { fos ->
                        val buf = ByteArray(64 * 1024)
                        var lastEmit = 0L
                        while (isActive) {
                            val n = input.read(buf)
                            if (n == -1) break
                            fos.write(buf, 0, n)
                            downloaded += n.toLong()
                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L || (totalBytes > 0L && downloaded >= totalBytes)) {
                                lastEmit = now
                                _state.value = UpdateUiState.Downloading(
                                    manifest = manifest,
                                    forceUpdate = forceUpdate,
                                    downloadedBytes = downloaded,
                                    totalBytes = totalBytes,
                                )
                            }
                        }
                        fos.flush()
                    }
                }

                if (!isActive) return@launch

                // Step 1: Verify SHA-256 on .part file first
                val actualSha256 = computeFileSha256(partFile)
                val shaFailure = AppUpdatePolicy.verifyFileSha256(manifest.sha256, actualSha256)
                if (shaFailure != null) {
                    Log.w(TAG, "APK sha256 verification failed: $shaFailure")
                    partFile.delete()
                    finalFile.delete()
                    _state.value = UpdateUiState.Error(
                        message = shaFailure.userMessage,
                        manifest = manifest,
                        forceUpdate = forceUpdate,
                    )
                    return@launch
                }

                // Step 2: Rename .part -> .apk BEFORE calling getPackageArchiveInfo (avoids extension parse failure)
                renamePartToFinalApk(partFile, finalFile)

                // Step 3: Verify package name, versionCode, and signing cert on the .apk file
                val verifyResult = verifyRenamedApkFile(finalFile)
                if (!verifyResult.isSuccess) {
                    val failure = verifyResult.failure!!
                    Log.w(TAG, "APK archive verification failed: $failure (${failure.userMessage})")
                    finalFile.delete()
                    _state.value = UpdateUiState.Error(
                        message = failure.userMessage,
                        manifest = manifest,
                        forceUpdate = forceUpdate,
                    )
                    return@launch
                }
                if (verifyResult.certDelegatedToSystem) {
                    Log.i(TAG, "APK cert delegated to system installer (证书由系统校验)")
                }

                _state.value = UpdateUiState.ReadyToInstall(
                    manifest = manifest,
                    forceUpdate = forceUpdate,
                    apkFile = finalFile,
                )
            } catch (e: Exception) {
                if (!isActive) return@launch
                Log.w(TAG, "download update failed: ${e.javaClass.simpleName}")
                _state.value = UpdateUiState.Error(
                    message = "下载失败，请重试",
                    manifest = manifest,
                    forceUpdate = forceUpdate,
                )
            }
        }
    }

    private fun renamePartToFinalApk(partFile: File, finalFile: File) {
        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
    }

    private suspend fun verifyRenamedApkFile(apkFile: File): ApkVerifyResult =
        withContext(Dispatchers.IO) {
            val appCerts = readCurrentAppCertSha256List()
            val archiveInfo = readArchiveInfo(apkFile)
            AppUpdatePolicy.verifyRenamedApkArchive(
                currentPackageName = appContext.packageName,
                currentVersionCode = BuildConfig.VERSION_CODE,
                currentAppCertSha256HexList = appCerts,
                archiveInfo = archiveInfo,
            )
        }

    private fun computeFileSha256(file: File): String? {
        if (!file.exists() || !file.isFile) return null
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = fis.read(buf)
                    if (n == -1) break
                    md.update(buf, 0, n)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun readCurrentAppCertSha256List(): List<String> {
        return try {
            val pm = appContext.packageManager
            val info: PackageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(appContext.packageName, PackageManager.GET_SIGNATURES)
            }
            extractCertSha256List(info)
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Suppress("DEPRECATION")
    private fun readArchiveInfo(apkFile: File): ApkArchiveInfo? {
        return try {
            val pm = appContext.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return null
            val vcode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                info.versionCode.toLong()
            }
            ApkArchiveInfo(
                packageName = info.packageName.orEmpty(),
                versionCode = vcode,
                certSha256HexList = extractCertSha256List(info),
            )
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertSha256List(info: PackageInfo): List<String> {
        val md = MessageDigest.getInstance("SHA-256")
        fun hashSigs(sigs: Array<android.content.pm.Signature>?): List<String> =
            sigs?.map { sig ->
                md.reset()
                md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
            }.orEmpty()

        val signingInfoCerts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo
            if (si != null) {
                val arr = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
                hashSigs(arr)
            } else {
                null
            }
        } else {
            null
        }
        val legacyCerts = hashSigs(info.signatures)
        return AppUpdatePolicy.selectArchiveCerts(signingInfoCerts, legacyCerts)
    }

    companion object {
        private const val TAG = "AppUpdateManager"
        const val UPDATE_BASE_URL = "https://jf.dqx99999.shop/lgplayer"
    }
}
