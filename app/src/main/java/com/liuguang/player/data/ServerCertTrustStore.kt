package com.liuguang.player.data

import android.content.Context
import android.net.http.X509TrustManagerExtensions
import java.io.IOException
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Thrown when an HTTPS server presents a certificate not trusted by the system CAs
 * AND not yet pinned by the user for this specific host:port.
 */
class UntrustedServerCertException(
    val hostPortKey: String,
    val sha256Fingerprint: String,
    val subject: String,
    val issuer: String,
    val validUntil: String,
    cause: Throwable? = null,
) : CertificateException("Untrusted certificate for $hostPortKey ($sha256Fingerprint)", cause)

/**
 * Per-server certificate SHA-256 fingerprint store.
 * Trusting a self-signed certificate applies ONLY to that exact host:port and that exact
 * certificate fingerprint; if the server's certificate changes, the user is prompted again.
 */
class ServerCertTrustStore(
    private val persistPut: (hostPortKey: String, fingerprint: String) -> Unit = { _, _ -> },
    private val persistRemove: (hostPortKey: String) -> Unit = {},
    initialPins: Map<String, String> = emptyMap(),
) {
    private val pinnedByHostPort = ConcurrentHashMap<String, String>().apply {
        initialPins.forEach { (k, v) ->
            val nk = normalizeHostPort(k)
            val nv = normalizeFingerprint(v)
            if (nk.isNotEmpty() && nv.isNotEmpty()) put(nk, nv)
        }
    }

    fun trust(hostPortKey: String, sha256Fingerprint: String) {
        val nk = normalizeHostPort(hostPortKey)
        val nv = normalizeFingerprint(sha256Fingerprint)
        if (nk.isEmpty() || nv.isEmpty()) return
        pinnedByHostPort[nk] = nv
        persistPut(nk, nv)
    }

    fun revoke(hostPortKey: String) {
        val nk = normalizeHostPort(hostPortKey)
        if (nk.isEmpty()) return
        pinnedByHostPort.remove(nk)
        persistRemove(nk)
    }

    fun isTrusted(hostPortKey: String, sha256Fingerprint: String): Boolean {
        val nk = normalizeHostPort(hostPortKey)
        val nv = normalizeFingerprint(sha256Fingerprint)
        if (nk.isEmpty() || nv.isEmpty()) return false
        return pinnedByHostPort[nk] == nv
    }

    fun getPinnedFingerprint(hostPortKey: String): String? =
        pinnedByHostPort[normalizeHostPort(hostPortKey)]

    fun createSslSocketFactoryAndTrustManager(): Pair<SSLSocketFactory, X509TrustManager> {
        val systemTm = loadSystemTrustManager()
        val pinningTm = PinningX509TrustManager(systemTm, this)
        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(null, arrayOf(pinningTm), null)
        return sslContext.socketFactory to pinningTm
    }

    fun createHostnameVerifier(): HostnameVerifier {
        val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
        return HostnameVerifier { hostname: String, session: SSLSession ->
            if (defaultVerifier.verify(hostname, session)) return@HostnameVerifier true
            val peerCert = try {
                session.peerCertificates.firstOrNull() as? X509Certificate
            } catch (_: Exception) {
                null
            } ?: return@HostnameVerifier false
            val port = session.peerPort.takeIf { it > 0 } ?: 443
            val key = normalizeHostPort("$hostname:$port")
            val fp = certSha256Fingerprint(peerCert)
            isTrusted(key, fp)
        }
    }

    companion object {
        private const val PREFS_NAME = "liuguang_trusted_certs"

        fun fromContext(context: Context): ServerCertTrustStore {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val initial = LinkedHashMap<String, String>()
            prefs.all.forEach { (k, v) ->
                if (v is String) initial[k] = v
            }
            return ServerCertTrustStore(
                persistPut = { key, fp -> prefs.edit().putString(key, fp).apply() },
                persistRemove = { key -> prefs.edit().remove(key).apply() },
                initialPins = initial,
            )
        }

        fun normalizeHostPort(hostPort: String): String = hostPort.trim().lowercase()

        fun normalizeFingerprint(fp: String): String =
            fp.trim().uppercase().replace(" ", "")

        fun certSha256Fingerprint(cert: X509Certificate): String {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest(cert.encoded)
            return digest.joinToString(":") { "%02X".format(it) }
        }

        fun findUntrustedCertException(t: Throwable?): UntrustedServerCertException? {
            var cur = t
            var depth = 0
            while (cur != null && depth < 12) {
                if (cur is UntrustedServerCertException) return cur
                cur = cur.cause
                depth++
            }
            return null
        }

        private fun loadSystemTrustManager(): X509TrustManager {
            val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            tmf.init(null as KeyStore?)
            return tmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        }
    }
}

internal class PinningX509TrustManager(
    private val systemTm: X509TrustManager,
    private val trustStore: ServerCertTrustStore,
    private val hostnameAwareCheck: ((Array<X509Certificate>, String, String) -> Unit)? = null,
) : X509ExtendedTrustManager() {

    private val extensions: X509TrustManagerExtensions? by lazy {
        runCatching { X509TrustManagerExtensions(systemTm) }.getOrNull()
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        systemTm.checkClientTrusted(chain, authType)
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
        systemTm.checkClientTrusted(chain, authType)
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
        systemTm.checkClientTrusted(chain, authType)
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        systemTm.checkServerTrusted(chain, authType)
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, socket: Socket?) {
        val host = (socket as? SSLSocket)?.handshakeSession?.peerHost
            ?: socket?.inetAddress?.hostName
            ?: ""
        val port = socket?.port?.takeIf { it > 0 } ?: 443
        verifyWithPinning(chain, authType, host, port)
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?, engine: SSLEngine?) {
        val host = engine?.peerHost.orEmpty()
        val port = engine?.peerPort?.takeIf { it > 0 } ?: 443
        verifyWithPinning(chain, authType, host, port)
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = systemTm.acceptedIssuers

    internal fun verifyWithPinning(
        chain: Array<out X509Certificate>?,
        authType: String?,
        host: String,
        port: Int,
    ) {
        val cleanHost = host.trim()
        val hostPortKey = if (cleanHost.isNotEmpty()) "$cleanHost:$port" else ""
        try {
            if (cleanHost.isNotEmpty() && chain != null && authType != null) {
                val typedChain = chain.map { it }.toTypedArray()
                val customCheck = hostnameAwareCheck
                if (customCheck != null) {
                    customCheck(typedChain, authType, cleanHost)
                } else {
                    val ext = extensions
                    if (ext != null) {
                        ext.checkServerTrusted(typedChain, authType, cleanHost)
                    } else {
                        systemTm.checkServerTrusted(chain, authType)
                    }
                }
            } else {
                systemTm.checkServerTrusted(chain, authType)
            }
            return
        } catch (systemErr: CertificateException) {
            val leaf = chain?.firstOrNull() ?: throw systemErr
            val fp = ServerCertTrustStore.certSha256Fingerprint(leaf)
            val normalizedKey = ServerCertTrustStore.normalizeHostPort(hostPortKey)
            if (normalizedKey.isNotEmpty() && trustStore.isTrusted(normalizedKey, fp)) {
                return
            }
            val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            throw UntrustedServerCertException(
                hostPortKey = normalizedKey,
                sha256Fingerprint = fp,
                subject = leaf.subjectX500Principal?.name.orEmpty(),
                issuer = leaf.issuerX500Principal?.name.orEmpty(),
                validUntil = runCatching { fmt.format(leaf.notAfter) }.getOrDefault(""),
                cause = systemErr,
            )
        }
    }
}
