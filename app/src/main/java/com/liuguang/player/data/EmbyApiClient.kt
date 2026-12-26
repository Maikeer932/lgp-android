package com.liuguang.player.data

import android.os.SystemClock
import android.util.Log
import com.liuguang.player.BuildConfig
import com.liuguang.player.player.EmbyDeviceProfile
import com.liuguang.player.player.PlaybackApiGateway
import com.liuguang.player.player.PlaybackInfoRequestBody
import com.liuguang.player.player.PlaybackStreamResolver
import com.liuguang.player.player.ResolvedStreamUrl
import com.liuguang.player.player.watchparty.LobbyRoomItem
import com.liuguang.player.player.watchparty.LobbyRoomsResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

class ApiException(
    val statusCode: Int,
    val serverMessage: String,
) : IOException(serverMessage)

class EmbyApiClient(
    private val sessionStore: SessionStore,
    val requestCounter: RequestCounter = RequestCounter(),
    val certTrustStore: ServerCertTrustStore = ServerCertTrustStore(),
) : HomeDataSource, PlaybackApiGateway {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private val coalescer = InFlightRequestCoalescer()

    val okHttpClient: OkHttpClient = run {
        val (sslFactory, trustManager) = certTrustStore.createSslSocketFactoryAndTrustManager()
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .sslSocketFactory(sslFactory, trustManager)
            .hostnameVerifier(certTrustStore.createHostnameVerifier())
            .addInterceptor { chain ->
                val orig = chain.request()
                val host = orig.url.host
                val isLocal = host == "127.0.0.1" || host.equals("localhost", ignoreCase = true)

                val builder = orig.newBuilder()
                val activeServer = sessionStore.getActiveServer()
                val isGalleryHost = host.equals(SERVER_HOST, ignoreCase = true)
                val matchesActiveHost = activeServer != null &&
                    activeServer.urls.any { ServerProfile.extractHost(it).equals(host, ignoreCase = true) }

                if (!isLocal) {
                    val metricServerId = when {
                        matchesActiveHost -> activeServer!!.id
                        isGalleryHost -> ServerProfile.GALLERY_SERVER_ID
                        else -> activeServer?.id ?: RequestCounter.DEFAULT_SERVER_ID
                    }
                    requestCounter.recordUrl(orig.url.toString(), orig.method, metricServerId)
                }

                if (orig.header("X-Emby-Authorization") == null && (matchesActiveHost || isGalleryHost)) {
                    val token = when {
                        matchesActiveHost -> activeServer?.accessToken
                        isGalleryHost -> sessionStore.getGallerySession()?.accessToken
                        else -> null
                    }
                    builder.header("X-Emby-Authorization", sessionStore.currentAuthHeader(token))
                }

                // Gallery-only headers: NEVER sent to other servers
                if (isGalleryHost && orig.url.encodedPath.startsWith("/lgroom/")) {
                    if (orig.header("X-Emby-Token") == null) {
                        val tok = sessionStore.getGallerySession()?.accessToken.orEmpty()
                        if (tok.isNotBlank()) {
                            builder.header("X-Emby-Token", tok)
                        }
                    }
                    if (orig.header("X-LG-App-Version") == null) {
                        builder.header("X-LG-App-Version", BuildConfig.VERSION_CODE.toString())
                    }
                }

                if (orig.header("Accept") == null && !RequestCounter.isImageUrl(orig.url.toString())) {
                    builder.header("Accept", "application/json")
                }
                chain.proceed(builder.build())
            }
            .build()
    }

    fun activeBaseUrl(): String =
        sessionStore.getActiveServer()?.activeUrl?.takeIf { it.isNotBlank() } ?: BASE_URL

    fun activeServerId(): String =
        sessionStore.getActiveServer()?.id ?: ServerProfile.GALLERY_SERVER_ID

    fun isActiveServerGallery(): Boolean =
        sessionStore.getActiveServer()?.isGallery == true

    /**
     * Gallery-only TLS/connection warm-up. No-op for other servers.
     */
    suspend fun pingPublicInfo() = withContext(Dispatchers.IO) {
        if (!GalleryFeatureGate.enablePublicInfoPrewarm(sessionStore.getActiveServer())) return@withContext
        val req = Request.Builder()
            .url("${activeBaseUrl()}/System/Info/Public")
            .get()
            .build()
        try {
            okHttpClient.newCall(req).execute().use { resp ->
                Log.d(TAG, "pingPublic status=${resp.code}")
            }
        } catch (_: IOException) {
        }
    }

    /**
     * Probes /System/Info/Public on a specific candidate URL (used during Add Server & route probing).
     */
    suspend fun getPublicSystemInfo(baseUrl: String): SystemPublicInfo = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        val url = "$cleanBase/System/Info/Public"
        coalescer.execute<SystemPublicInfo>("public:$url") {
            val req = Request.Builder()
                .url(url)
                .header("X-Emby-Authorization", sessionStore.currentAuthHeader(tokenOverride = ""))
                .get()
                .build()
            executeJsonOnce(req, "publicInfo")
        }
    }

    /**
     * Measures latency in ms for a route via a single /System/Info/Public request; returns null if unreachable.
     */
    suspend fun probeRouteLatencyMs(baseUrl: String): Long? = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        val req = Request.Builder()
            .url("$cleanBase/System/Info/Public")
            .header("X-Emby-Authorization", sessionStore.currentAuthHeader(tokenOverride = ""))
            .get()
            .build()
        val t0 = SystemClock.elapsedRealtime()
        try {
            okHttpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    (SystemClock.elapsedRealtime() - t0).coerceAtLeast(1L)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun authenticateByName(
        username: String,
        password: String,
        baseUrl: String = BASE_URL,
    ): AuthResponse = withContext(Dispatchers.IO) {
        val cleanBase = baseUrl.trimEnd('/')
        val payload = json.encodeToString(AuthRequest(username = username, pw = password))
        val req = Request.Builder()
            .url("$cleanBase/Users/AuthenticateByName")
            .header("X-Emby-Authorization", sessionStore.currentAuthHeader(tokenOverride = ""))
            .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        try {
            executeJsonOnce(req, "auth")
        } catch (e: ApiException) {
            if (e.statusCode == 403 && !ServerProfile.isGalleryUrl(cleanBase)) {
                val lower = e.serverMessage.lowercase()
                if (lower.contains("client") || lower.contains("device") || lower.contains("forbidden") || lower.contains("不允许")) {
                    throw ApiException(403, "该服务器不允许本客户端，请联系服主")
                }
            }
            throw e
        }
    }

    override suspend fun getViews(userId: String): List<EmbyItem> = withContext(Dispatchers.IO) {
        executeGetCoalesced("views", ItemsResponse.serializer()) { base ->
            "$base/Users/$userId/Views"
        }.items
    }

    override suspend fun getResumeItems(userId: String, limit: Int): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("resume", ItemsResponse.serializer()) { base ->
                "$base/Users/$userId/Items/Resume".toHttpUrl().newBuilder()
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }.items
        }

    override suspend fun getLatestItems(userId: String, parentId: String, limit: Int): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("latest:$parentId", ListSerializer(EmbyItem.serializer())) { base ->
                "$base/Users/$userId/Items/Latest".toHttpUrl().newBuilder()
                    .addQueryParameter("ParentId", parentId)
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }
        }

    /**
     * Home row query for tvshows libraries: directly requests Series sorted by DateCreated
     * instead of Items/Latest + merging (0.1.8.1 follow-up).
     */
    override suspend fun getTvShowsHomeItems(userId: String, parentId: String, limit: Int): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("tvshowsHome:$parentId", ItemsResponse.serializer()) { base ->
                "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                    .addQueryParameter("ParentId", parentId)
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("IncludeItemTypes", "Series")
                    .addQueryParameter("SortBy", "DateCreated")
                    .addQueryParameter("SortOrder", "Descending")
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .addQueryParameter("EnableTotalRecordCount", "false")
                    .build()
                    .toString()
            }.items
        }

    override suspend fun getMixedHomeItems(
        userId: String,
        parentId: String,
        limit: Int,
        isFallback: Boolean,
    ): List<EmbyItem> = withContext(Dispatchers.IO) {
        if (isFallback) {
            requestCounter.recordOtherCustomLabel("Items(兜底递归)", activeServerId())
        }
        val params = HomeRowQueryPolicy.buildMixedHomeQueryParams(parentId = parentId, limit = limit)
        executeGetCoalesced("mixedHome:$parentId:$isFallback", ItemsResponse.serializer()) { base ->
            "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                .apply {
                    params.forEach { (k, v) -> addQueryParameter(k, v) }
                }
                .build()
                .toString()
        }.items
    }

    override suspend fun getBoxSetsHomeItems(userId: String, parentId: String, limit: Int): List<EmbyItem> =
        getCategoryItems(
            userId = userId,
            parentId = parentId,
            startIndex = 0,
            limit = limit,
            listMode = CategoryListMode.BOXSETS,
            sortBy = null,
            sortOrder = null,
        ).items

    suspend fun getCategoryItems(
        userId: String,
        parentId: String,
        startIndex: Int,
        limit: Int = 50,
        listMode: String = CategoryListMode.MOVIES,
        sortBy: String? = null,
        sortOrder: String? = null,
    ): ItemsResponse = withContext(Dispatchers.IO) {
        val params = CategoryQueryBuilder.buildQueryParams(
            parentId = parentId,
            listMode = listMode,
            startIndex = startIndex,
            limit = limit,
            sortBy = sortBy,
            sortOrder = sortOrder,
        )
        val coalesceKey = if (sortBy.equals("Random", ignoreCase = true)) {
            "items:$parentId:$listMode:random:${System.nanoTime()}:$startIndex"
        } else {
            "items:$parentId:$listMode:${sortBy.orEmpty()}:${sortOrder.orEmpty()}:$startIndex"
        }
        executeGetCoalesced(coalesceKey, ItemsResponse.serializer()) { base ->
            val urlBuilder = "$base/Users/$userId/Items".toHttpUrl().newBuilder()
            params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
            urlBuilder.build().toString()
        }
    }

    suspend fun getSeriesEpisodes(userId: String, seriesId: String): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("episodes:$seriesId", ItemsResponse.serializer()) { base ->
                "$base/Shows/$seriesId/Episodes".toHttpUrl().newBuilder()
                    .addQueryParameter("UserId", userId)
                    .addQueryParameter("Fields", "Overview")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }.items
        }

    suspend fun searchHints(term: String, limit: Int = 40): List<SearchHint> =
        withContext(Dispatchers.IO) {
            val active = sessionStore.getActiveServer()
            if (active != null && active.hasValidSession) {
                val universal = searchHintsForServer(active, term, limit = limit)
                if (universal.isNotEmpty()) return@withContext universal
            }
            executeGetCoalesced("search", SearchHintsResponse.serializer()) { base ->
                "$base/Search/Hints".toHttpUrl().newBuilder()
                    .addQueryParameter("SearchTerm", term)
                    .addQueryParameter("Limit", limit.toString())
                    .apply {
                        val uid = active?.userId.orEmpty()
                        if (uid.isNotBlank()) addQueryParameter("UserId", uid)
                    }
                    .build()
                    .toString()
            }.searchHints
        }

    /**
     * 0.4.6 按指定 Emby 服务器执行全兼容搜索：
     * 1) 优先调用全版本 Emby 4.7/4.8/4.9 & Jellyfin 通用的 /Users/{userId}/Items?SearchTerm=...&Recursive=true；
     * 2) 同时携带 X-Emby-Token 与 X-Emby-Authorization，确保多服并发搜索在任何第三方反代/Emby 服均鉴权通过；
     * 3) 若 /Items 返回空则自动回退 /Search/Hints。
     */
    suspend fun searchHintsForServer(server: ServerProfile, term: String, limit: Int = 24): List<SearchHint> =
        withContext(Dispatchers.IO) {
            val base = server.activeUrl.trimEnd('/')
            if (base.isBlank() || !server.hasValidSession) return@withContext emptyList()
            val authHeader = sessionStore.currentAuthHeader(server.accessToken)

            // 1. 通用 /Users/{userId}/Items?SearchTerm=...（兼容所有 Emby 4.8+ 与 Jellyfin）
            if (server.userId.isNotBlank()) {
                val itemsUrl = "$base/Users/${server.userId}/Items".toHttpUrl().newBuilder()
                    .addQueryParameter("SearchTerm", term)
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("IncludeItemTypes", "Movie,Series,BoxSet")
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio,ProductionYear")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
                val itemsReq = Request.Builder()
                    .url(itemsUrl)
                    .header("X-Emby-Token", server.accessToken)
                    .header("X-Emby-Authorization", authHeader)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                val fromItems = runCatching {
                    okHttpClient.newCall(itemsReq).execute().use { resp ->
                        if (!resp.isSuccessful) return@runCatching emptyList()
                        val bodyStr = resp.body?.string().orEmpty()
                        if (bodyStr.isBlank()) return@runCatching emptyList()
                        json.decodeFromString(ItemsResponse.serializer(), bodyStr).items.map { item ->
                            SearchHint(
                                itemId = item.id,
                                id = item.id,
                                name = item.name,
                                type = item.type,
                                isFolder = item.isFolder,
                                seriesId = item.seriesId,
                                series = item.seriesName,
                                runTimeTicks = item.runTimeTicks,
                                productionYear = item.productionYear,
                            )
                        }
                    }
                }.getOrDefault(emptyList())
                if (fromItems.isNotEmpty()) return@withContext fromItems
            }

            // 2. 回退 /Search/Hints
            val hintsUrl = "$base/Search/Hints".toHttpUrl().newBuilder()
                .addQueryParameter("SearchTerm", term)
                .addQueryParameter("Limit", limit.toString())
                .apply {
                    if (server.userId.isNotBlank()) {
                        addQueryParameter("UserId", server.userId)
                    }
                }
                .build()
                .toString()
            val hintsReq = Request.Builder()
                .url(hintsUrl)
                .header("X-Emby-Token", server.accessToken)
                .header("X-Emby-Authorization", authHeader)
                .header("Accept", "application/json")
                .get()
                .build()
            runCatching {
                okHttpClient.newCall(hintsReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@runCatching emptyList()
                    val bodyStr = resp.body?.string().orEmpty()
                    if (bodyStr.isBlank()) return@runCatching emptyList()
                    json.decodeFromString(SearchHintsResponse.serializer(), bodyStr).searchHints
                }
            }.getOrDefault(emptyList())
        }

    /**
     * 0.4.5 为指定服务器构造图片 URL（附带 api_key，确保未切换当前服时多服搜索封面正常加载）。
     */
    fun imageUrlForServer(
        server: ServerProfile,
        itemId: String,
        maxWidth: Int = 300,
        quality: Int = 80,
        imageType: String = "Primary",
        tag: String? = null,
    ): String {
        val base = server.activeUrl.trimEnd('/')
        val sb = StringBuilder("$base/Items/$itemId/Images/$imageType?maxWidth=$maxWidth&quality=$quality")
        if (!tag.isNullOrBlank()) sb.append("&tag=").append(tag)
        if (server.accessToken.isNotBlank()) sb.append("&api_key=").append(server.accessToken)
        return sb.toString()
    }

    @Volatile
    var onLine2FallbackToMain: (() -> Unit)? = null

    @Volatile
    private var lastLine2CheckMs: Long = 0L

    @Volatile
    private var cachedGalleryWives: List<String> = emptyList()

    @Volatile
    private var lastWivesCheckMs: Long = 0L

    /**
     * 查询 GET https://jf.dqx99999.shop/lgroom/me 获取画廊白线资格与用户老婆列表（缓存 1 天），
     * 并自动同步画廊服务器的 urls（发电/白名单/管理员：主线路+白线；普通：仅主线路）。
     */
    suspend fun refreshGalleryLine2Entitlement(force: Boolean = false): Boolean? = withContext(Dispatchers.IO) {
        val gallery = sessionStore.getServers().firstOrNull { it.isGallery && it.hasValidSession }
            ?: return@withContext null
        val now = System.currentTimeMillis()
        if (!force && lastLine2CheckMs > 0L && (now - lastLine2CheckMs) < GalleryRoutePolicy.ME_CACHE_TTL_MS) {
            return@withContext gallery.urls.any { ServerProfile.isGalleryLine2Url(it) }
        }
        val req = Request.Builder()
            .url("${ServerProfile.GALLERY_BASE_URL}/lgroom/me")
            .header("X-Emby-Token", gallery.accessToken)
            .get()
            .build()
        val parsed = runCatching {
            okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body) as? kotlinx.serialization.json.JsonObject
                val flag = obj?.get("line2")?.toString()?.trim()?.lowercase() == "true"
                val wivesArr = (obj?.get("wives") as? kotlinx.serialization.json.JsonArray)
                    ?.mapNotNull { el ->
                        (el as? kotlinx.serialization.json.JsonPrimitive)
                            ?.content
                            ?.trim()
                            ?.takeIf { it.isNotEmpty() }
                    }
                    .orEmpty()
                flag to wivesArr
            }
        }.getOrNull() ?: return@withContext null

        val (hasLine2, wives) = parsed
        lastLine2CheckMs = now
        cachedGalleryWives = wives
        lastWivesCheckMs = now
        sessionStore.updateServer(gallery.id) { cur ->
            GalleryRoutePolicy.applyLine2Entitlement(cur, hasLine2)
        }
        hasLine2
    }

    /**
     * 获取当前画廊账号的老婆列表（优先复用 /lgroom/me 缓存，否则短缓存 5 分钟拉取一次）。
     */
    suspend fun getGalleryWives(force: Boolean = false): List<String> = withContext(Dispatchers.IO) {
        val active = sessionStore.getActiveServer()
        if (active == null || !active.isGallery || !active.hasValidSession) {
            return@withContext emptyList()
        }
        val now = System.currentTimeMillis()
        if (!force && lastWivesCheckMs > 0L && (now - lastWivesCheckMs) < 5 * 60_000L) {
            return@withContext cachedGalleryWives
        }
        refreshGalleryLine2Entitlement(force = true)
        cachedGalleryWives
    }

    /**
     * 0.3.5 轻量统计当前 Emby 服务器的电影与剧集总数（/Items/Counts，响应仅 ~150 字节）。
     */
    suspend fun getLibraryItemCounts(userId: String): LibraryItemCounts = withContext(Dispatchers.IO) {
        executeGetCoalesced("itemCounts:$userId", LibraryItemCounts.serializer()) { base ->
            "$base/Items/Counts".toHttpUrl().newBuilder()
                .addQueryParameter("UserId", userId)
                .build()
                .toString()
        }
    }

    /**
     * 0.3.6 按指定服务器配置拉取电影与剧集总数（供服务器管理列表多服并行展示）。
     */
    suspend fun getLibraryItemCountsForServer(server: ServerProfile): LibraryItemCounts = withContext(Dispatchers.IO) {
        val base = server.activeUrl.trimEnd('/')
        if (base.isBlank() || !server.hasValidSession) return@withContext LibraryItemCounts()
        val url = "$base/Items/Counts".toHttpUrl().newBuilder()
            .addQueryParameter("UserId", server.userId)
            .build()
            .toString()
        val req = Request.Builder()
            .url(url)
            .header("X-Emby-Token", server.accessToken)
            .header("Accept", "application/json")
            .get()
            .build()
        okHttpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext LibraryItemCounts()
            val body = resp.body?.string().orEmpty()
            if (body.isBlank()) return@withContext LibraryItemCounts()
            runCatching { json.decodeFromString(LibraryItemCounts.serializer(), body) }
                .getOrDefault(LibraryItemCounts())
        }
    }

    /**
     * 0.3.5 首页轻量变动检测探针：并行拉取 /Items/Counts + 最新入库 1 条影片 ID，用于判断媒体库是否有新片入库或增删。
     */
    suspend fun probeLibrarySnapshot(userId: String): LibraryProbeSnapshot = withContext(Dispatchers.IO) {
        coroutineScope {
            val countsDeferred = async<LibraryItemCounts> {
                runCatching { getLibraryItemCounts(userId) }.getOrDefault(LibraryItemCounts())
            }
            val latestIdDeferred = async<String> {
                runCatching {
                    executeGetCoalesced("latestProbe:$userId", ItemsResponse.serializer()) { base ->
                        "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                            .addQueryParameter("Recursive", "true")
                            .addQueryParameter("IncludeItemTypes", "Movie,Series")
                            .addQueryParameter("SortBy", "DateCreated")
                            .addQueryParameter("SortOrder", "Descending")
                            .addQueryParameter("Limit", "1")
                            .addQueryParameter("EnableTotalRecordCount", "false")
                            .build()
                            .toString()
                    }.items.firstOrNull()?.id.orEmpty()
                }.getOrDefault("")
            }
            val counts = countsDeferred.await()
            val latestId = latestIdDeferred.await()
            LibraryProbeSnapshot(
                movieCount = counts.movieCount,
                seriesCount = counts.seriesCount,
                episodeCount = counts.episodeCount,
                latestItemId = latestId,
            )
        }
    }

    /**
     * 首页精选展台查询：兼容流光画廊及所有第三方 Emby 服务器（支持电影与剧集），可选按演员名（Persons）筛选。
     */
    suspend fun getShowcaseItems(
        userId: String,
        parentId: String,
        personName: String? = null,
        limit: Int = 12,
    ): List<EmbyItem> = withContext(Dispatchers.IO) {
        val key = "showcase:$parentId:${personName.orEmpty()}:$limit"
        executeGetCoalesced(key, ItemsResponse.serializer()) { base ->
            "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                .addQueryParameter("ParentId", parentId)
                .addQueryParameter("Recursive", "true")
                .addQueryParameter("IncludeItemTypes", "Movie,Series")
                .addQueryParameter("SortBy", "Random")
                .addQueryParameter("Limit", limit.toString())
                .addQueryParameter("Fields", "PrimaryImageAspectRatio,ProductionYear,CommunityRating,PremiereDate")
                .apply {
                    if (!personName.isNullOrBlank()) {
                        addQueryParameter("Persons", personName)
                    }
                }
                .build()
                .toString()
        }.items
    }

    fun backdropImageUrl(item: EmbyItem, maxWidth: Int = 1080, quality: Int = 85): String? {
        val tag = item.backdropImageTags.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        val base = activeBaseUrl()
        return "$base/Items/${item.id}/Images/Backdrop/0?maxWidth=$maxWidth&quality=$quality&tag=$tag"
    }

    fun backdropImageUrlAt(
        itemId: String,
        index: Int,
        tag: String,
        maxWidth: Int = 480,
        quality: Int = 80,
    ): String {
        val base = activeBaseUrl()
        return "$base/Items/$itemId/Images/Backdrop/$index?maxWidth=$maxWidth&quality=$quality&tag=$tag"
    }

    fun logoImageUrl(item: EmbyItem, maxWidth: Int = 480, quality: Int = 90): String? {
        val tag = item.imageTags["Logo"]?.takeIf { it.isNotBlank() } ?: return null
        val base = activeBaseUrl()
        return "$base/Items/${item.id}/Images/Logo?maxWidth=$maxWidth&quality=$quality&tag=$tag"
    }

    fun artImageUrl(item: EmbyItem, maxWidth: Int = 1080, quality: Int = 85): String? {
        val tag = item.imageTags["Art"]?.takeIf { it.isNotBlank() } ?: return null
        val base = activeBaseUrl()
        return "$base/Items/${item.id}/Images/Art?maxWidth=$maxWidth&quality=$quality&tag=$tag"
    }

    /**
     * 媒体库无服务器封面时的单条兜底查询（滚到可见才发，结果缓存 1 天）。
     */
    suspend fun getLibraryFallbackCoverItem(userId: String, libraryId: String): EmbyItem? =
        withContext(Dispatchers.IO) {
            val params = LibraryCoverPolicy.buildFallbackCoverQueryParams(libraryId)
            executeGetCoalesced("libCover:$libraryId", ItemsResponse.serializer()) { base ->
                val urlBuilder = "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                params.forEach { (k, v) -> urlBuilder.addQueryParameter(k, v) }
                urlBuilder.build().toString()
            }.items.firstOrNull()
        }

    suspend fun getItemDetail(userId: String, itemId: String): EmbyItem =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("detail:$itemId", EmbyItem.serializer()) { base ->
                "$base/Users/$userId/Items/$itemId".toHttpUrl().newBuilder()
                    .addQueryParameter(
                        "Fields",
                        "OriginalTitle,Overview,Genres,Studios,People,Tags,CommunityRating,CriticRating,OfficialRating,PremiereDate,ProductionYear,RunTimeTicks,MediaSources,MediaStreams,Taglines,ProviderIds,Chapters",
                    )
                    .build()
                    .toString()
            }
        }

    suspend fun setFavorite(userId: String, itemId: String, favorite: Boolean): Unit =
        withContext(Dispatchers.IO) {
            val base = activeBaseUrl()
            val url = "$base/Users/$userId/FavoriteItems/$itemId"
            val reqBuilder = Request.Builder().url(url)
            val request = if (favorite) {
                reqBuilder.post(ByteArray(0).toRequestBody(null)).build()
            } else {
                reqBuilder.delete().build()
            }
            okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, "收藏操作失败（${resp.code}）")
                }
            }
        }

    /**
     * 0.4.16 从「继续观看」列表中移除记录：
     * 先 POST /Users/{userId}/PlayedItems/{itemId} 将 PlaybackPositionTicks 清零，
     * 再 DELETE /Users/{userId}/PlayedItems/{itemId} 还原为未看状态（兼容全版本 Emby / Jellyfin）。
     */
    suspend fun removeFromResume(userId: String, itemId: String): Unit =
        withContext(Dispatchers.IO) {
            val base = activeBaseUrl()
            val url = "$base/Users/$userId/PlayedItems/$itemId"
            val markReq = Request.Builder()
                .url(url)
                .post(ByteArray(0).toRequestBody(null))
                .build()
            okHttpClient.newCall(markReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, "清除观看记录失败（${resp.code}）")
                }
            }
            val unmarkReq = Request.Builder()
                .url(url)
                .delete()
                .build()
            okHttpClient.newCall(unmarkReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw ApiException(resp.code, "还原观看状态失败（${resp.code}）")
                }
            }
        }

    suspend fun getFavoriteItems(userId: String, limit: Int = 16): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("favorites:$limit", ItemsResponse.serializer()) { base ->
                "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                    .addQueryParameter("Filters", "IsFavorite")
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("IncludeItemTypes", "Movie,Series,Episode,BoxSet")
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("SortBy", "DateCreated")
                    .addQueryParameter("SortOrder", "Descending")
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio,ProductionYear,UserData")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }.items
        }

    /**
     * Emby 收藏人物（女优/演员）必须通过独立 /Persons 接口查询（混合 IncludeItemTypes=...,Person 会被服务端忽略）。
     */
    suspend fun getFavoritePersons(userId: String, limit: Int = 100): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("favoritePersons:$limit", ItemsResponse.serializer()) { base ->
                "$base/Persons".toHttpUrl().newBuilder()
                    .addQueryParameter("UserId", userId)
                    .addQueryParameter("Filters", "IsFavorite")
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio,UserData")
                    .addQueryParameter("EnableImageTypes", "Primary")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }.items
        }

    suspend fun getSimilarItems(
        userId: String,
        itemId: String,
        limit: Int = 12,
        fallbackGenres: List<String> = emptyList(),
        fallbackItemTypes: String = "Movie,Series",
    ): List<EmbyItem> = withContext(Dispatchers.IO) {
        val direct = runCatching {
            executeGetCoalesced("similar:$itemId", ItemsResponse.serializer()) { base ->
                "$base/Items/$itemId/Similar".toHttpUrl().newBuilder()
                    .addQueryParameter("UserId", userId)
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio,ProductionYear,CommunityRating")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }.items
        }.getOrDefault(emptyList())
        if (direct.isNotEmpty()) return@withContext direct

        // 0.4.3 兼容第三方 Emby 服：当 /Items/{id}/Similar 返回空或受限时，自动按同类型/同流派随机推荐兜底
        val firstGenre = fallbackGenres.firstOrNull { it.isNotBlank() }?.trim()
        runCatching {
            executeGetCoalesced("similarFallback:$itemId:${firstGenre.orEmpty()}", ItemsResponse.serializer()) { base ->
                "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("IncludeItemTypes", fallbackItemTypes)
                    .addQueryParameter("ExcludeItemIds", itemId)
                    .addQueryParameter("SortBy", "Random")
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio,ProductionYear,CommunityRating")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .apply {
                        if (!firstGenre.isNullOrBlank()) {
                            addQueryParameter("Genres", firstGenre)
                        }
                    }
                    .build()
                    .toString()
            }.items
        }.getOrDefault(emptyList())
    }

    suspend fun getItemsByPerson(userId: String, personId: String, limit: Int = 500): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            executeGetCoalesced("person:$personId", ItemsResponse.serializer()) { base ->
                "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                    .addQueryParameter("PersonIds", personId)
                    .addQueryParameter("Recursive", "true")
                    .addQueryParameter("IncludeItemTypes", "Movie,Series")
                    .addQueryParameter("SortBy", "DateCreated")
                    .addQueryParameter("SortOrder", "Descending")
                    .addQueryParameter("Limit", limit.toString())
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio,ProductionYear,CommunityRating")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }.items
        }

    /**
     * 0.4.6 按女优/演员名称精确查找对应的 Emby Person 条目（让女优馆点进去与作品详情页点进去的作品数量 100% 一致）。
     */
    suspend fun findPersonByName(name: String): EmbyItem? = withContext(Dispatchers.IO) {
        val clean = name.trim()
        if (clean.isEmpty()) return@withContext null
        runCatching {
            val items = executeGetCoalesced("findPerson:$clean", ItemsResponse.serializer()) { base ->
                "$base/Persons".toHttpUrl().newBuilder()
                    .addQueryParameter("SearchTerm", clean)
                    .addQueryParameter("Limit", "10")
                    .build()
                    .toString()
            }.items
            items.firstOrNull { it.name.trim().equals(clean, ignoreCase = true) }
        }.getOrNull()
    }

    suspend fun getItemsByIds(userId: String, itemIds: List<String>): List<EmbyItem> =
        withContext(Dispatchers.IO) {
            val cleanIds = itemIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            if (cleanIds.isEmpty()) return@withContext emptyList()
            executeGetCoalesced("itemsByIds:${cleanIds.size}", ItemsResponse.serializer()) { base ->
                "$base/Users/$userId/Items".toHttpUrl().newBuilder()
                    .addQueryParameter("Ids", cleanIds.joinToString(","))
                    .addQueryParameter("Fields", "PrimaryImageAspectRatio")
                    .addQueryParameter("EnableImageTypes", "Primary,Thumb")
                    .addQueryParameter("ImageTypeLimit", "1")
                    .build()
                    .toString()
            }.items
        }

    suspend fun getWatchRooms(): List<LobbyRoomItem> =
        withContext(Dispatchers.IO) {
            if (!GalleryFeatureGate.enableWatchParty(sessionStore.getActiveServer())) {
                return@withContext emptyList()
            }
            val token = sessionStore.getGallerySession()?.accessToken.orEmpty()
            if (token.isBlank()) {
                throw ApiException(401, "未登录或令牌无效")
            }
            val req = Request.Builder()
                .url("$BASE_URL/lgroom/rooms")
                .header("X-Emby-Token", token)
                .header("X-LG-App-Version", BuildConfig.VERSION_CODE.toString())
                .get()
                .build()
            executeJsonOnce<LobbyRoomsResponse>(req, "watchRooms").rooms
        }

    override suspend fun getPlaybackInfo(userId: String, itemId: String): PlaybackInfoResponse =
        getPlaybackInfo(userId, itemId, PlaybackInfoReason.OTHER)

    override suspend fun getPlaybackInfo(
        userId: String,
        itemId: String,
        reason: PlaybackInfoReason,
    ): PlaybackInfoResponse =
        getPlaybackInfo(userId, itemId, reason, 0L)

    override suspend fun getPlaybackInfo(
        userId: String,
        itemId: String,
        reason: PlaybackInfoReason,
        startTimeTicks: Long,
    ): PlaybackInfoResponse =
        withContext(Dispatchers.IO) {
            requestCounter.recordPlaybackInfoReason(reason, activeServerId())
            val qualityLimit = sessionStore.getQualityLimit()
            val profile = EmbyDeviceProfile.forMpv(qualityLimit)
            val bodyObj = PlaybackInfoRequestBody(
                userId = userId,
                maxStreamingBitrate = profile.maxStreamingBitrate,
                autoOpenLiveStream = true,
                deviceProfile = profile,
            )
            val payload = json.encodeToString(bodyObj)
            val urlBuilder = "${activeBaseUrl()}/Items/$itemId/PlaybackInfo".toHttpUrl().newBuilder()
                .addQueryParameter("UserId", userId)
            if (startTimeTicks > 0L) {
                urlBuilder.addQueryParameter("StartTimeTicks", startTimeTicks.toString())
            }
            val reqBuilder = Request.Builder()
                .url(urlBuilder.build())
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
            if (reason == PlaybackInfoReason.PREFETCH) {
                reqBuilder.header("X-LG-Prewarm", "1")
            }
            executeJsonOnce(reqBuilder.build(), "playbackInfo:$itemId:${reason.name}")
        }

    override suspend fun reportPlayingStart(report: PlaybackReportRequest) {
        postReport("${activeBaseUrl()}/Sessions/Playing", report, "playingStart:${report.itemId}")
    }

    suspend fun reportPlayingProgress(report: PlaybackReportRequest) {
        postReport("${activeBaseUrl()}/Sessions/Playing/Progress", report, "playingProgress:${report.itemId}")
    }

    suspend fun reportPlayingStopped(report: PlaybackReportRequest) {
        postReport("${activeBaseUrl()}/Sessions/Playing/Stopped", report, "playingStopped:${report.itemId}")
    }

    /**
     * Stops an active server transcoding session (called once on playback exit / reload in transcoding mode).
     */
    suspend fun stopActiveEncodings(playSessionId: String) = withContext(Dispatchers.IO) {
        if (playSessionId.isBlank()) return@withContext
        val url = "${activeBaseUrl()}/Videos/ActiveEncodings".toHttpUrl().newBuilder()
            .addQueryParameter("DeviceId", sessionStore.deviceId)
            .addQueryParameter("PlaySessionId", playSessionId)
            .build()
        val req = Request.Builder().url(url).delete().build()
        try {
            okHttpClient.newCall(req).execute().use { resp ->
                Log.d(TAG, "stopActiveEncodings status=${resp.code}")
            }
        } catch (e: IOException) {
            Log.w(TAG, "stopActiveEncodings failed: ${e.javaClass.simpleName}")
        }
    }

    fun imageUrl(
        itemId: String,
        maxWidth: Int = 360,
        quality: Int = 85,
        imageType: String = "Primary",
        tag: String? = null,
    ): String {
        val bucketWidth = PosterImageResolver.normalizeMaxWidth(maxWidth)
        val base = "${activeBaseUrl()}/Items/$itemId/Images/$imageType?maxWidth=$bucketWidth&quality=$quality"
        return if (!tag.isNullOrBlank()) "$base&tag=$tag" else base
    }

    fun primaryImageUrl(item: EmbyItem, maxWidth: Int = 360, quality: Int = 85): String? {
        val tag = item.imageTags.entries.firstOrNull { it.key.equals("Primary", ignoreCase = true) }?.value
            ?.takeIf { it.isNotBlank() } ?: return null
        return imageUrl(item.id, maxWidth = maxWidth, quality = quality, imageType = "Primary", tag = tag)
    }

    /**
     * 原图高清 Primary 封面（不传 maxWidth 限制，避免服务端缩放发糊）。
     */
    fun primaryOriginalImageUrl(item: EmbyItem, quality: Int = 95): String? {
        val tag = item.imageTags.entries.firstOrNull { it.key.equals("Primary", ignoreCase = true) }?.value
            ?.takeIf { it.isNotBlank() } ?: return null
        return "${activeBaseUrl()}/Items/${item.id}/Images/Primary?quality=$quality&tag=$tag"
    }

    /**
     * 首页轮播高速高清 Primary 封面（1080px 宽度 + quality=90，手机屏幕视网膜级清晰且加载速度远快于原图）。
     */
    fun primaryHdImageUrl(item: EmbyItem, maxWidth: Int = 1080, quality: Int = 90): String? {
        val tag = item.imageTags.entries.firstOrNull { it.key.equals("Primary", ignoreCase = true) }?.value
            ?.takeIf { it.isNotBlank() } ?: return null
        return imageUrl(item.id, maxWidth = maxWidth, quality = quality, imageType = "Primary", tag = tag)
    }

    fun thumbImageUrl(item: EmbyItem, maxWidth: Int = 800, quality: Int = 85): String? {
        val tag = item.imageTags.entries.firstOrNull { it.key.equals("Thumb", ignoreCase = true) }?.value
        if (tag.isNullOrBlank()) return null
        return imageUrl(item.id, maxWidth = maxWidth, quality = quality, imageType = "Thumb", tag = tag)
    }

    fun resolveCardImage(
        item: EmbyItem,
        maxWidth: Int = 300,
        quality: Int = 85,
        preferThumb: Boolean = false,
    ): CardImageResult = PosterImageResolver.resolveCardImage(
        baseUrl = activeBaseUrl(),
        item = item,
        maxWidth = maxWidth,
        quality = quality,
        preferThumb = preferThumb,
    )

    fun resolvePlaybackStream(
        itemId: String,
        mediaSource: MediaSource,
        playSessionId: String,
        token: String,
        qualityLimit: QualityLimitOption = sessionStore.getQualityLimit(),
        startTimeTicks: Long = 0L,
    ): ResolvedStreamUrl = PlaybackStreamResolver.resolve(
        baseUrl = activeBaseUrl(),
        itemId = itemId,
        mediaSource = mediaSource,
        playSessionId = playSessionId,
        token = token,
        qualityLimit = qualityLimit,
        startTimeTicks = startTimeTicks,
    )

    fun buildStreamUrl(
        itemId: String,
        mediaSource: MediaSource,
        playSessionId: String,
        token: String,
    ): String = resolvePlaybackStream(itemId, mediaSource, playSessionId, token).url

    fun buildExternalSubtitles(
        itemId: String,
        mediaSource: MediaSource,
        token: String,
    ): List<ExternalSubtitleSpec> {
        val base = activeBaseUrl()
        return mediaSource.mediaStreams
            .filter { it.type.equals("Subtitle", ignoreCase = true) && it.isExternal }
            .map { stream ->
                val rawUrl = stream.deliveryUrl?.trim().orEmpty().ifEmpty {
                    val ext = (stream.codec ?: "srt").trimStart('.').ifBlank { "srt" }
                    "/Videos/$itemId/${mediaSource.id}/Subtitles/${stream.index}/Stream.$ext"
                }
                val absUrl = if (rawUrl.startsWith("http://") || rawUrl.startsWith("https://")) {
                    rawUrl
                } else {
                    "$base${if (rawUrl.startsWith("/")) rawUrl else "/$rawUrl"}"
                }
                val finalUrl = if (absUrl.contains("api_key=", ignoreCase = true) || token.isBlank()) {
                    absUrl
                } else {
                    val sep = if (absUrl.contains("?")) "&" else "?"
                    "$absUrl${sep}api_key=$token"
                }
                val label = stream.displayTitle
                    ?: stream.title
                    ?: stream.language
                    ?: "外挂字幕 #${stream.index}"
                ExternalSubtitleSpec(
                    url = finalUrl,
                    title = label,
                    language = stream.language,
                )
            }
    }

    /**
     * Executes a GET request with:
     * 1. In-flight deduplication for identical (serverId + URL) requests.
     * 2. At most 1 automatic retry with 300ms backoff on transient IO/5xx errors (never on 401/4xx/cert errors).
     * 3. Automatic failover to next route when multiple routes exist and route is not locked.
     */
    private suspend fun <T> executeGetCoalesced(
        tag: String,
        deserializer: DeserializationStrategy<T>,
        urlBuilder: (baseUrl: String) -> String,
    ): T {
        val serverId = activeServerId()
        val initialBase = activeBaseUrl()
        val initialUrl = urlBuilder(initialBase)
        return coalescer.execute("$serverId::$initialUrl") {
            try {
                executeJsonWithSerializer(Request.Builder().url(initialUrl).get().build(), tag, deserializer)
            } catch (e: ApiException) {
                // 401 and all 4xx: NEVER retry
                if (e.statusCode in 400..499) throw e
                // 5xx: retry at most once after backoff
                delay(RETRY_BACKOFF_MS)
                executeJsonWithSerializer(Request.Builder().url(initialUrl).get().build(), "$tag:retry", deserializer)
            } catch (e: IOException) {
                if (ServerCertTrustStore.findUntrustedCertException(e) != null || e is SSLException) {
                    throw e
                }
                // Try failover to next route if multi-route and unlocked
                val active = sessionStore.getActiveServer()
                val nextIdx = active?.let {
                    ServerRouteSelector.nextFailoverIndex(it.urls.size, it.activeUrlIndex, it.lockedUrlIndex)
                }
                delay(RETRY_BACKOFF_MS)
                if (active != null && nextIdx != null) {
                    val fallbackBase = active.urls[nextIdx].trimEnd('/')
                    val fallbackUrl = urlBuilder(fallbackBase)
                    val result = executeJsonWithSerializer(
                        Request.Builder().url(fallbackUrl).get().build(),
                        "$tag:failover",
                        deserializer,
                    )
                    sessionStore.updateServer(active.id) { it.copy(activeUrlIndex = nextIdx) }
                    result
                } else {
                    executeJsonWithSerializer(Request.Builder().url(initialUrl).get().build(), "$tag:retry", deserializer)
                }
            }
        }
    }

    private fun <T> executeJsonWithSerializer(
        request: Request,
        tag: String,
        deserializer: DeserializationStrategy<T>,
    ): T {
        val startMs = System.currentTimeMillis()
        okHttpClient.newCall(request).execute().use { resp ->
            val elapsed = System.currentTimeMillis() - startMs
            val bodyStr = resp.body?.string().orEmpty()
            Log.d(TAG, "$tag status=${resp.code} ms=$elapsed")
            if (!resp.isSuccessful) {
                if (ServerProfile.isGalleryLine2Url(request.url.toString()) &&
                    GalleryRoutePolicy.isLine2NotWhitelistedError(resp.code, bodyStr)
                ) {
                    val gallery = sessionStore.getServers().firstOrNull { it.isGallery }
                    if (gallery != null) {
                        sessionStore.updateServer(gallery.id) { GalleryRoutePolicy.fallbackToMainLine(it) }
                    }
                    lastLine2CheckMs = 0L
                    onLine2FallbackToMain?.invoke()
                }
                val errMsg = parseErrorMessage(resp.code, bodyStr)
                throw ApiException(resp.code, errMsg)
            }
            return json.decodeFromString(deserializer, bodyStr)
        }
    }

    private suspend fun postReport(url: String, report: PlaybackReportRequest, tag: String) =
        withContext(Dispatchers.IO) {
            val startMs = System.currentTimeMillis()
            val payload = json.encodeToString(report)
            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()
            try {
                okHttpClient.newCall(req).execute().use { resp ->
                    val elapsed = System.currentTimeMillis() - startMs
                    Log.d(TAG, "$tag status=${resp.code} ms=$elapsed")
                }
            } catch (e: IOException) {
                Log.w(TAG, "$tag failed: ${e.javaClass.simpleName}")
            }
        }

    private inline fun <reified T> executeJsonOnce(request: Request, tag: String): T {
        val startMs = System.currentTimeMillis()
        okHttpClient.newCall(request).execute().use { resp ->
            val elapsed = System.currentTimeMillis() - startMs
            val bodyStr = resp.body?.string().orEmpty()
            Log.d(TAG, "$tag status=${resp.code} ms=$elapsed")
            if (!resp.isSuccessful) {
                if (ServerProfile.isGalleryLine2Url(request.url.toString()) &&
                    GalleryRoutePolicy.isLine2NotWhitelistedError(resp.code, bodyStr)
                ) {
                    val gallery = sessionStore.getServers().firstOrNull { it.isGallery }
                    if (gallery != null) {
                        sessionStore.updateServer(gallery.id) { GalleryRoutePolicy.fallbackToMainLine(it) }
                    }
                    lastLine2CheckMs = 0L
                    onLine2FallbackToMain?.invoke()
                }
                val errMsg = parseErrorMessage(resp.code, bodyStr)
                throw ApiException(resp.code, errMsg)
            }
            return json.decodeFromString(bodyStr)
        }
    }

    private fun parseErrorMessage(code: Int, bodyStr: String): String {
        if (bodyStr.isNotBlank()) {
            try {
                val parsed = json.decodeFromString<ErrorDetailResponse>(bodyStr)
                val msg = parsed.detail ?: parsed.message ?: parsed.lowerMessage
                if (!msg.isNullOrBlank()) return msg
            } catch (_: Exception) {
                // fallback to raw snippet
            }
            val trimmed = bodyStr.trim()
            if (trimmed.length <= 160 && !trimmed.startsWith("<")) {
                return trimmed
            }
        }
        return "请求失败 (HTTP $code)"
    }

    companion object {
        const val SERVER_HOST = "jf.dqx99999.shop"
        const val BASE_URL = "https://jf.dqx99999.shop"
        private const val TAG = "EmbyApi"
        private const val RETRY_BACKOFF_MS = 300L
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
