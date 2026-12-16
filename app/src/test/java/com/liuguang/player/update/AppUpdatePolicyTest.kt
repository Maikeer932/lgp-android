package com.liuguang.player.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdatePolicyTest {
    private val officialCert = listOf("c2f196b330f540a636522115c8f3b1ef816db7329cbb0226e1c7fa2457f06226")
    private val validSha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"

    @Test
    fun evaluatesVersionComparisonAndMinVersionCodeForceUpdate() {
        val manifest = UpdateManifest(
            versionCode = 13,
            versionName = "0.1.7.3",
            sha256 = validSha,
            size = 29_000_000L,
            minVersionCode = 10,
            file = "liuguang-player-0.1.7.3.apk",
        )

        val optional = AppUpdatePolicy.evaluateManifest(currentVersionCode = 12, manifest = manifest)
        assertTrue(optional.hasUpdate)
        assertFalse(optional.forceUpdate)

        val forced = AppUpdatePolicy.evaluateManifest(currentVersionCode = 9, manifest = manifest)
        assertTrue(forced.hasUpdate)
        assertTrue(forced.forceUpdate)

        val upToDate = AppUpdatePolicy.evaluateManifest(currentVersionCode = 13, manifest = manifest)
        assertFalse(upToDate.hasUpdate)
        assertFalse(upToDate.forceUpdate)
    }

    @Test
    fun suppressesDialogAndAutoCheckWhilePlayingVideo() {
        val t0 = 10_000_000L
        assertFalse(AppUpdatePolicy.shouldShowUpdateDialog(hasPendingUpdate = true, isPlayingVideo = true))
        assertTrue(AppUpdatePolicy.shouldShowUpdateDialog(hasPendingUpdate = true, isPlayingVideo = false))
        assertFalse(AppUpdatePolicy.shouldAutoCheck(lastCheckMs = 0L, nowMs = t0, isPlayingVideo = true))
        assertTrue(AppUpdatePolicy.shouldAutoCheck(lastCheckMs = 0L, nowMs = t0, isPlayingVideo = false))
        assertFalse(AppUpdatePolicy.shouldAutoCheck(lastCheckMs = t0, nowMs = t0 + AppUpdatePolicy.CHECK_INTERVAL_MS - 1L, isPlayingVideo = false))
        assertTrue(AppUpdatePolicy.shouldAutoCheck(lastCheckMs = t0, nowMs = t0 + AppUpdatePolicy.CHECK_INTERVAL_MS, isPlayingVideo = false))
    }

    @Test
    fun fallsBackToLegacySignaturesWhenSigningInfoNullAndDelegatesWhenBothEmpty() {
        // 1. signingInfo null but legacy signatures present -> uses legacy signatures
        val selected = AppUpdatePolicy.selectArchiveCerts(
            signingInfoCerts = null,
            legacySignaturesCerts = officialCert,
        )
        assertEquals(officialCert, selected)

        // 2. Both null/empty (Android 9/10 v2/v3 uninstalled APK) -> allowed with certDelegatedToSystem=true
        val emptyCertArchive = ApkArchiveInfo(
            packageName = "com.liuguang.player",
            versionCode = 13L,
            certSha256HexList = AppUpdatePolicy.selectArchiveCerts(null, emptyList()),
        )
        val delegated = AppUpdatePolicy.verifyDownloadedApk(
            expectedSha256 = validSha,
            actualFileSha256 = validSha,
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 12,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = emptyCertArchive,
        )
        assertTrue(delegated.isSuccess)
        assertNull(delegated.failure)
        assertTrue("must mark certDelegatedToSystem=true", delegated.certDelegatedToSystem)
    }

    @Test
    fun rejectsSha256MismatchCertMismatchAndProvidesSpecificReasons() {
        val goodArchive = ApkArchiveInfo(
            packageName = "com.liuguang.player",
            versionCode = 13L,
            certSha256HexList = officialCert,
        )

        // 1. Exact match -> success, not delegated
        val ok = AppUpdatePolicy.verifyDownloadedApk(
            expectedSha256 = validSha,
            actualFileSha256 = validSha.uppercase(),
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 12,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = goodArchive,
        )
        assertTrue(ok.isSuccess)
        assertFalse(ok.certDelegatedToSystem)

        // 2. SHA-256 mismatch
        val shaFail = AppUpdatePolicy.verifyDownloadedApk(
            expectedSha256 = validSha,
            actualFileSha256 = "ffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffffff",
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 12,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = goodArchive,
        )
        assertEquals(ApkVerifyFailure.SHA256_MISMATCH, shaFail.failure)
        assertEquals("文件不完整（sha256 不符）", shaFail.failure?.userMessage)

        // 3. Readable certificate mismatch -> rejected
        val forgedArchive = goodArchive.copy(
            certSha256HexList = listOf("deadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeefdeadbeef"),
        )
        val certFail = AppUpdatePolicy.verifyDownloadedApk(
            expectedSha256 = validSha,
            actualFileSha256 = validSha,
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 12,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = forgedArchive,
        )
        assertEquals(ApkVerifyFailure.CERT_MISMATCH, certFail.failure)
        assertEquals("签名证书不一致", certFail.failure?.userMessage)

        // 4. Package name mismatch & version not newer
        val pkgFail = AppUpdatePolicy.verifyDownloadedApk(
            expectedSha256 = validSha,
            actualFileSha256 = validSha,
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 12,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = goodArchive.copy(packageName = "com.evil.fake"),
        )
        assertEquals(ApkVerifyFailure.PACKAGE_NAME_MISMATCH, pkgFail.failure)
        assertEquals("包名不符", pkgFail.failure?.userMessage)

        val verFail = AppUpdatePolicy.verifyDownloadedApk(
            expectedSha256 = validSha,
            actualFileSha256 = validSha,
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 12,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = goodArchive.copy(versionCode = 12L),
        )
        assertEquals(ApkVerifyFailure.VERSION_NOT_NEWER, verFail.failure)
        assertEquals("版本号不高于当前", verFail.failure?.userMessage)
    }

    @Test
    fun skipsRedownloadWhenExistingFileMatchesExpectedSha256() {
        assertTrue(AppUpdatePolicy.shouldSkipDownload(true, validSha.uppercase(), validSha))
        assertFalse(AppUpdatePolicy.shouldSkipDownload(false, validSha, validSha))
        assertFalse(AppUpdatePolicy.shouldSkipDownload(true, "deadbeef", validSha))
        assertFalse(AppUpdatePolicy.shouldSkipDownload(true, null, validSha))
    }

    @Test
    fun splitSha256ThenRenamedApkArchiveVerification() {
        // Step 1: SHA-256 check on .part before renaming
        assertNull(AppUpdatePolicy.verifyFileSha256(validSha, validSha.uppercase()))
        assertEquals(ApkVerifyFailure.SHA256_MISMATCH, AppUpdatePolicy.verifyFileSha256(validSha, "badsha"))
        assertEquals(ApkVerifyFailure.FILE_MISSING, AppUpdatePolicy.verifyFileSha256(validSha, null))

        // Step 2: Archive check on renamed .apk
        val goodArchive = ApkArchiveInfo(
            packageName = "com.liuguang.player",
            versionCode = 16L,
            certSha256HexList = officialCert,
        )
        val ok = AppUpdatePolicy.verifyRenamedApkArchive(
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 15,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = goodArchive,
        )
        assertTrue(ok.isSuccess)
        assertFalse(ok.certDelegatedToSystem)

        val badArchive = AppUpdatePolicy.verifyRenamedApkArchive(
            currentPackageName = "com.liuguang.player",
            currentVersionCode = 15,
            currentAppCertSha256HexList = officialCert,
            archiveInfo = null,
        )
        assertEquals(ApkVerifyFailure.INVALID_ARCHIVE, badArchive.failure)
    }
}
