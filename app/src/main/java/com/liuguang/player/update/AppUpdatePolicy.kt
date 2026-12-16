package com.liuguang.player.update

import kotlinx.serialization.Serializable

@Serializable
data class UpdateManifest(
    val versionCode: Int = 0,
    val versionName: String = "",
    val sha256: String = "",
    val size: Long = 0L,
    val notes: String = "",
    val minVersionCode: Int = 1,
    val file: String = "",
)

data class UpdateCheckDecision(
    val hasUpdate: Boolean,
    val forceUpdate: Boolean,
)

data class ApkArchiveInfo(
    val packageName: String,
    val versionCode: Long,
    val certSha256HexList: List<String>,
)

enum class ApkVerifyFailure(val userMessage: String) {
    FILE_MISSING("更新包文件丢失"),
    SHA256_MISMATCH("文件不完整（sha256 不符）"),
    INVALID_ARCHIVE("安装包解析失败"),
    PACKAGE_NAME_MISMATCH("包名不符"),
    VERSION_NOT_NEWER("版本号不高于当前"),
    CERT_MISMATCH("签名证书不一致"),
}

data class ApkVerifyResult(
    val failure: ApkVerifyFailure? = null,
    val certDelegatedToSystem: Boolean = false,
) {
    val isSuccess: Boolean get() = failure == null
}

object AppUpdatePolicy {
    const val CHECK_INTERVAL_MS: Long = 6L * 60L * 60L * 1000L

    fun shouldAutoCheck(
        lastCheckMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        isPlayingVideo: Boolean = false,
    ): Boolean {
        if (isPlayingVideo) return false
        if (lastCheckMs <= 0L) return true
        return (nowMs - lastCheckMs) >= CHECK_INTERVAL_MS
    }

    fun evaluateManifest(
        currentVersionCode: Int,
        manifest: UpdateManifest,
    ): UpdateCheckDecision {
        val valid = manifest.versionCode > currentVersionCode &&
            manifest.file.isNotBlank() &&
            manifest.sha256.isNotBlank()
        if (!valid) {
            return UpdateCheckDecision(hasUpdate = false, forceUpdate = false)
        }
        val force = currentVersionCode < manifest.minVersionCode
        return UpdateCheckDecision(hasUpdate = true, forceUpdate = force)
    }

    fun shouldShowUpdateDialog(
        hasPendingUpdate: Boolean,
        isPlayingVideo: Boolean,
    ): Boolean = hasPendingUpdate && !isPlayingVideo

    /**
     * Skips re-downloading when a local APK already exists and matches the manifest SHA-256.
     */
    fun shouldSkipDownload(
        existingFileExists: Boolean,
        existingFileSha256: String?,
        expectedSha256: String,
    ): Boolean {
        if (!existingFileExists || existingFileSha256.isNullOrBlank() || expectedSha256.isBlank()) {
            return false
        }
        return existingFileSha256.trim().equals(expectedSha256.trim(), ignoreCase = true)
    }

    /**
     * Prefers [signingInfoCerts] when non-empty; falls back to [legacySignaturesCerts]
     * (Android 9/10 often returns null signingInfo for uninstalled APKs).
     */
    fun selectArchiveCerts(
        signingInfoCerts: List<String>?,
        legacySignaturesCerts: List<String>?,
    ): List<String> {
        val primary = signingInfoCerts.orEmpty().map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (primary.isNotEmpty()) return primary
        return legacySignaturesCerts.orEmpty().map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }

    /**
     * Checks file SHA-256 against [expectedSha256] BEFORE renaming .part -> .apk so that
     * getPackageArchiveInfo is always invoked on a real .apk path.
     */
    fun verifyFileSha256(
        expectedSha256: String,
        actualFileSha256: String?,
    ): ApkVerifyFailure? {
        if (actualFileSha256.isNullOrBlank()) return ApkVerifyFailure.FILE_MISSING
        if (!actualFileSha256.trim().equals(expectedSha256.trim(), ignoreCase = true)) {
            return ApkVerifyFailure.SHA256_MISMATCH
        }
        return null
    }

    /**
     * Verifies an already-renamed .apk file's package metadata & signing certificate.
     */
    fun verifyRenamedApkArchive(
        currentPackageName: String,
        currentVersionCode: Int,
        currentAppCertSha256HexList: List<String>,
        archiveInfo: ApkArchiveInfo?,
    ): ApkVerifyResult {
        if (archiveInfo == null) {
            return ApkVerifyResult(failure = ApkVerifyFailure.INVALID_ARCHIVE)
        }
        if (archiveInfo.packageName != currentPackageName) {
            return ApkVerifyResult(failure = ApkVerifyFailure.PACKAGE_NAME_MISMATCH)
        }
        if (archiveInfo.versionCode <= currentVersionCode.toLong()) {
            return ApkVerifyResult(failure = ApkVerifyFailure.VERSION_NOT_NEWER)
        }
        val expectedCerts = currentAppCertSha256HexList.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val archiveCerts = archiveInfo.certSha256HexList.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        if (archiveCerts.isEmpty()) {
            return ApkVerifyResult(failure = null, certDelegatedToSystem = true)
        }
        if (expectedCerts.isNotEmpty() && archiveCerts != expectedCerts) {
            return ApkVerifyResult(failure = ApkVerifyFailure.CERT_MISMATCH)
        }
        return ApkVerifyResult(failure = null, certDelegatedToSystem = false)
    }

    /**
     * Verifies a downloaded APK before installation:
     * 1. File SHA-256 MUST match [expectedSha256]
     * 2. Package name MUST match [currentPackageName]
     * 3. Archive versionCode MUST be strictly greater than [currentVersionCode]
     * 4. Certificate:
     *    - If readable AND different from [currentAppCertSha256HexList] -> REJECT (CERT_MISMATCH)
     *    - If unreadable (empty on Android 9/10 for uninstalled v2/v3 APK) -> ALLOW with
     *      [ApkVerifyResult.certDelegatedToSystem] = true (Android package installer enforces signature match)
     */
    fun verifyDownloadedApk(
        expectedSha256: String,
        actualFileSha256: String?,
        currentPackageName: String,
        currentVersionCode: Int,
        currentAppCertSha256HexList: List<String>,
        archiveInfo: ApkArchiveInfo?,
    ): ApkVerifyResult {
        val shaFailure = verifyFileSha256(expectedSha256, actualFileSha256)
        if (shaFailure != null) {
            return ApkVerifyResult(failure = shaFailure)
        }
        return verifyRenamedApkArchive(
            currentPackageName = currentPackageName,
            currentVersionCode = currentVersionCode,
            currentAppCertSha256HexList = currentAppCertSha256HexList,
            archiveInfo = archiveInfo,
        )
    }
}
