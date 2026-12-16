package com.liuguang.player.data

import java.net.URI

data class ParsedServerInput(
    val address: String = "",
    val port: String = "",
    val extraUrls: List<String> = emptyList(),
    val username: String = "",
    val password: String = "",
    val remark: String = "",
) {
    val hasAnyField: Boolean
        get() = address.isNotBlank() || username.isNotBlank() || password.isNotBlank() || extraUrls.isNotEmpty()
}

/**
 * Parses clipboard text (bare URL or multi-line admin share text) and builds normalized
 * candidate URLs following protocol/port completion rules.
 */
object ServerUrlParser {
    private val URL_REGEX = Regex("""https?://[^\s,，;；"'<>()（）\[\]【】]+""", RegexOption.IGNORE_CASE)
    private val HOST_PORT_REGEX = Regex(
        """^([A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+|\d{1,3}(?:\.\d{1,3}){3})(?::(\d{1,5}))?(/[^\s]*)?$"""
    )

    private val ADDRESS_KEYS = listOf(
        "服务器地址", "主线路", "备用线路", "线路", "地址", "服务器", "域名",
        "server url", "server", "host", "url", "domain", "line",
    )
    private val PORT_KEYS = listOf("端口", "port")
    private val USER_KEYS = listOf("用户名", "账号", "帐号", "用户", "username", "user", "account")
    private val PASS_KEYS = listOf("密码", "password", "passwd", "pass", "pwd")
    private val REMARK_KEYS = listOf("备注", "服务器名", "名称", "服名", "name", "remark")

    fun parseClipboardText(raw: String): ParsedServerInput {
        val text = raw.trim()
        if (text.isEmpty()) return ParsedServerInput()

        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        // Single-line bare URL or host[:port][/path]
        if (lines.size == 1 && !looksLikeKeyValueLine(lines[0])) {
            val single = cleanToken(lines[0])
            val extracted = splitAddressAndPort(single)
            if (extracted != null) {
                return ParsedServerInput(address = extracted.first, port = extracted.second)
            }
        }

        val collectedUrls = LinkedHashSet<String>()
        var explicitPort = ""
        var username = ""
        var password = ""
        var remark = ""

        for (rawLine in lines) {
            val line = stripLeadingBullets(rawLine)
            val kv = splitKeyValue(line)
            if (kv != null) {
                val (keyRaw, valRaw) = kv
                val keyLower = keyRaw.lowercase().replace(Regex("""[\d\s_-]+"""), "")
                val keyClean = keyRaw.lowercase().trim()
                val value = valRaw.trim()
                if (value.isEmpty()) continue

                when {
                    matchesAnyKey(keyClean, keyLower, PORT_KEYS) -> {
                        val digits = Regex("""\d{1,5}""").find(value)?.value.orEmpty()
                        if (digits.isNotEmpty() && explicitPort.isEmpty()) {
                            explicitPort = digits
                        }
                    }
                    matchesAnyKey(keyClean, keyLower, USER_KEYS) -> {
                        if (username.isEmpty()) username = value.substringBefore(' ').trim()
                    }
                    matchesAnyKey(keyClean, keyLower, PASS_KEYS) -> {
                        if (password.isEmpty()) password = value.substringBefore(' ').trim()
                    }
                    matchesAnyKey(keyClean, keyLower, REMARK_KEYS) -> {
                        if (remark.isEmpty()) remark = value
                    }
                    matchesAnyKey(keyClean, keyLower, ADDRESS_KEYS) -> {
                        val urlsInVal = extractUrlsOrHosts(value)
                        collectedUrls.addAll(urlsInVal)
                    }
                    else -> {
                        // Still scan for explicit http(s):// URLs in unrecognized lines
                        URL_REGEX.findAll(value).forEach { m ->
                            collectedUrls.add(cleanToken(m.value))
                        }
                    }
                }
            } else {
                // Non-KV line: check for http(s):// URLs or bare host:port
                val found = URL_REGEX.findAll(line).map { cleanToken(it.value) }.toList()
                if (found.isNotEmpty()) {
                    collectedUrls.addAll(found)
                } else {
                    val token = cleanToken(line)
                    if (HOST_PORT_REGEX.matches(token)) {
                        collectedUrls.add(token)
                    }
                }
            }
        }

        val urlList = collectedUrls.toList()
        if (urlList.isEmpty() && username.isEmpty() && password.isEmpty()) {
            return ParsedServerInput()
        }

        val firstSplit = urlList.firstOrNull()?.let { splitAddressAndPort(it) }
        val primaryAddress = firstSplit?.first.orEmpty()
        val primaryPort = when {
            !firstSplit?.second.isNullOrEmpty() -> firstSplit!!.second
            explicitPort.isNotEmpty() -> explicitPort
            else -> ""
        }

        val extras = urlList.drop(1).map { extra ->
            applyExplicitPortIfMissing(extra, explicitPort)
        }

        return ParsedServerInput(
            address = primaryAddress,
            port = primaryPort,
            extraUrls = extras,
            username = username,
            password = password,
            remark = remark,
        )
    }

    /**
     * Builds ordered candidate base URLs (max 2) according to protocol & port rules:
     * - Explicit https:// without port -> https://host[/path] (443)
     * - Explicit http:// without port -> http://host[/path] (80)
     * - No scheme, no port -> [https://host[/path]] (443)
     * - No scheme, WITH port -> [https://host:port[/path], http://host:port[/path]] (try https first, then http)
     * - Preserves subpaths such as /emby (strips trailing slash).
     */
    fun buildCandidateUrls(rawAddress: String, rawPort: String = ""): List<String> {
        val addr = rawAddress.trim()
        if (addr.isEmpty()) return emptyList()
        val portOverride = rawPort.trim().toIntOrNull()?.takeIf { it in 1..65535 }

        val hasExplicitScheme = addr.startsWith("https://", ignoreCase = true) ||
            addr.startsWith("http://", ignoreCase = true)

        if (hasExplicitScheme) {
            val normalized = normalizeWithOptionalPort(addr, portOverride) ?: return emptyList()
            return listOf(normalized)
        }

        // No explicit scheme
        val parsed = try {
            URI("https://$addr")
        } catch (_: Exception) {
            return emptyList()
        }
        val host = parsed.host?.takeIf { it.isNotBlank() } ?: return emptyList()
        val path = normalizeSubpath(parsed.rawPath)
        val embeddedPort = parsed.port.takeIf { it in 1..65535 }
        val finalPort = embeddedPort ?: portOverride

        return if (finalPort == null) {
            // No scheme, no port -> https + 443 only
            listOf("https://$host$path")
        } else {
            // No scheme, with port -> try https first, then http
            val httpsUrl = if (finalPort == 443) "https://$host$path" else "https://$host:$finalPort$path"
            val httpUrl = if (finalPort == 80) "http://$host$path" else "http://$host:$finalPort$path"
            listOf(httpsUrl, httpUrl)
        }
    }

    fun isCleartextHttp(url: String): Boolean =
        url.trim().startsWith("http://", ignoreCase = true)

    private fun normalizeWithOptionalPort(urlWithScheme: String, portOverride: Int?): String? {
        return try {
            val uri = URI(urlWithScheme)
            val scheme = uri.scheme?.lowercase() ?: return null
            if (scheme != "http" && scheme != "https") return null
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val path = normalizeSubpath(uri.rawPath)
            val port = when {
                uri.port in 1..65535 -> uri.port
                portOverride != null -> portOverride
                else -> -1
            }
            val omitPort = (scheme == "https" && (port == -1 || port == 443)) ||
                (scheme == "http" && (port == -1 || port == 80))
            if (omitPort) "$scheme://$host$path" else "$scheme://$host:$port$path"
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeSubpath(rawPath: String?): String {
        val p = rawPath.orEmpty().trimEnd('/')
        if (p.isEmpty() || p == "/") return ""
        return if (p.startsWith("/")) p else "/$p"
    }

    private fun splitAddressAndPort(raw: String): Pair<String, String>? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val hasScheme = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        return try {
            val uri = URI(if (hasScheme) trimmed else "https://$trimmed")
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val path = normalizeSubpath(uri.rawPath)
            val portStr = if (uri.port in 1..65535) uri.port.toString() else ""
            val addrWithoutPort = if (hasScheme) {
                "${uri.scheme.lowercase()}://$host$path"
            } else {
                "$host$path"
            }
            addrWithoutPort to portStr
        } catch (_: Exception) {
            null
        }
    }

    private fun applyExplicitPortIfMissing(rawUrl: String, explicitPort: String): String {
        if (explicitPort.isBlank()) return rawUrl
        val portInt = explicitPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: return rawUrl
        val candidates = buildCandidateUrls(rawUrl, portInt.toString())
        return candidates.firstOrNull() ?: rawUrl
    }

    private fun extractUrlsOrHosts(value: String): List<String> {
        val explicit = URL_REGEX.findAll(value).map { cleanToken(it.value) }.toList()
        if (explicit.isNotEmpty()) return explicit
        val firstToken = cleanToken(value.substringBefore(' ').substringBefore('，').substringBefore(','))
        if (HOST_PORT_REGEX.matches(firstToken)) return listOf(firstToken)
        return emptyList()
    }

    private fun cleanToken(s: String): String =
        s.trim().trimEnd('/', '.', ',', '，', ';', '；', ')', '）', ']', '】')

    private fun stripLeadingBullets(line: String): String =
        line.replace(Regex("""^[\s•·\-*▪▸👉🔗🌐🔑👤🔒]+"""), "").trim()

    private fun looksLikeKeyValueLine(line: String): Boolean {
        val cleaned = stripLeadingBullets(line)
        return splitKeyValue(cleaned) != null
    }

    private fun splitKeyValue(line: String): Pair<String, String>? {
        // Avoid splitting on http:// or https://
        val colonIdx = findKeySeparatorIndex(line)
        if (colonIdx <= 0) return null
        val key = line.substring(0, colonIdx).trim()
        val value = line.substring(colonIdx + 1).trim()
        if (key.isEmpty() || key.length > 24) return null
        return key to value
    }

    private fun findKeySeparatorIndex(line: String): Int {
        for (i in line.indices) {
            val ch = line[i]
            if (ch == '：') return i
            if (ch == ':') {
                // Skip "://"
                if (i + 2 < line.length && line[i + 1] == '/' && line[i + 2] == '/') {
                    continue
                }
                // Skip host:port where left side looks like a domain/IP
                val left = line.substring(0, i).trim()
                if (left.contains('.') && !left.contains(' ')) {
                    continue
                }
                return i
            }
        }
        return -1
    }

    private fun matchesAnyKey(keyClean: String, keyNoDigits: String, candidates: List<String>): Boolean {
        return candidates.any { cand ->
            keyClean == cand ||
                keyNoDigits == cand ||
                keyClean.startsWith(cand) ||
                keyClean.endsWith(cand)
        }
    }
}
