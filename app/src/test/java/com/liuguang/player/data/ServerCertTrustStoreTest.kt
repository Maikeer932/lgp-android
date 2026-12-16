package com.liuguang.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigInteger
import java.security.Principal
import java.security.PublicKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.X509TrustManager
import javax.security.auth.x500.X500Principal

/**
 * 证书校验急修单测：
 * 模拟 Android RootTrustManager 行为（两参数 checkServerTrusted 抛异常、带主机名三参数版本通过），
 * 验证 PinningX509TrustManager 走 hostname-aware 校验、真正不受信任抛 UntrustedServerCertException、
 * 用户手动信任指纹后放行。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = com.liuguang.player.LiuguangApp::class)
class ServerCertTrustStoreTest {

    /**
     * 模拟 Android 存在 domain-config 时的 RootTrustManager：
     * - 两参数 checkServerTrusted 直接抛出与系统一致的 CertificateException；
     * - 三参数 checkServerTrusted(chain, authType, host) 仅对 trustedHost 放行。
     */
    private class FakeRootTrustManager(
        private val trustedHost: String,
    ) : X509TrustManager {
        var twoArgCalled = false
        var hostAwareCalledWith: String? = null

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            twoArgCalled = true
            throw CertificateException(
                "Domain specific configurations require that hostname aware checkServerTrusted(X509Certificate[], String, String) is used",
            )
        }

        @Suppress("unused")
        fun checkServerTrusted(
            chain: Array<X509Certificate>,
            authType: String,
            host: String,
        ): List<X509Certificate> {
            hostAwareCalledWith = host
            if (host.equals(trustedHost, ignoreCase = true)) {
                return chain.toList()
            }
            throw CertificateException("Certificate not trusted for host=$host")
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    private fun fakeCert(seed: ByteArray): X509Certificate = object : X509Certificate() {
        override fun getEncoded(): ByteArray = seed
        override fun getSubjectX500Principal(): X500Principal = X500Principal("CN=test.example.com")
        override fun getIssuerX500Principal(): X500Principal = X500Principal("CN=Test CA")
        override fun getNotAfter(): Date = Date(1_900_000_000_000L)
        override fun getNotBefore(): Date = Date(1_700_000_000_000L)
        override fun verify(key: PublicKey?) = Unit
        override fun verify(key: PublicKey?, sigProvider: String?) = Unit
        override fun toString(): String = "FakeCert"
        override fun getPublicKey(): PublicKey = throw UnsupportedOperationException()
        override fun hasUnsupportedCriticalExtension(): Boolean = false
        override fun getCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getNonCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getExtensionValue(oid: String?): ByteArray? = null
        override fun checkValidity() = Unit
        override fun checkValidity(date: Date?) = Unit
        override fun getVersion(): Int = 3
        override fun getSerialNumber(): BigInteger = BigInteger.ONE
        override fun getIssuerDN(): Principal = issuerX500Principal
        override fun getSubjectDN(): Principal = subjectX500Principal
        override fun getTBSCertificate(): ByteArray = seed
        override fun getSignature(): ByteArray = seed
        override fun getSigAlgName(): String = "SHA256withRSA"
        override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
        override fun getSigAlgParams(): ByteArray? = null
        override fun getIssuerUniqueID(): BooleanArray? = null
        override fun getSubjectUniqueID(): BooleanArray? = null
        override fun getKeyUsage(): BooleanArray? = null
        override fun getBasicConstraints(): Int = -1
    }

    @Test
    fun verifyWithPinningUsesHostnameAwareCheckAndPassesForGalleryHost() {
        val fakeRoot = FakeRootTrustManager(trustedHost = "jf.dqx99999.shop")
        val store = ServerCertTrustStore()
        val pinningTm = PinningX509TrustManager(
            systemTm = fakeRoot,
            trustStore = store,
            hostnameAwareCheck = { chain, authType, host ->
                fakeRoot.checkServerTrusted(chain, authType, host)
            },
        )
        val chain = arrayOf(fakeCert("gallery-cert-bytes".toByteArray()))

        pinningTm.verifyWithPinning(chain, "ECDHE_RSA", "jf.dqx99999.shop", 443)

        assertEquals("jf.dqx99999.shop", fakeRoot.hostAwareCalledWith)
        assertTrue("2-arg checkServerTrusted must NOT be called when host is present", !fakeRoot.twoArgCalled)
    }

    @Test
    fun verifyWithPinningThrowsUntrustedThenAllowsAfterManualPin() {
        val fakeRoot = FakeRootTrustManager(trustedHost = "jf.dqx99999.shop")
        val store = ServerCertTrustStore()
        val pinningTm = PinningX509TrustManager(
            systemTm = fakeRoot,
            trustStore = store,
            hostnameAwareCheck = { chain, authType, host ->
                fakeRoot.checkServerTrusted(chain, authType, host)
            },
        )
        val leaf = fakeCert("self-signed-emby-cert".toByteArray())
        val chain = arrayOf(leaf)

        // 1. Untrusted self-signed cert -> throws UntrustedServerCertException
        var caught: UntrustedServerCertException? = null
        try {
            pinningTm.verifyWithPinning(chain, "ECDHE_RSA", "nas.local", 8920)
            fail("Expected UntrustedServerCertException")
        } catch (e: UntrustedServerCertException) {
            caught = e
        }
        assertNotNull(caught)
        assertEquals("nas.local:8920", caught!!.hostPortKey)
        assertEquals(ServerCertTrustStore.certSha256Fingerprint(leaf), caught.sha256Fingerprint)

        // 2. After user manually pins this exact host:port + fingerprint -> passes!
        store.trust(caught.hostPortKey, caught.sha256Fingerprint)
        pinningTm.verifyWithPinning(chain, "ECDHE_RSA", "nas.local", 8920)
    }
}
