package com.liuguang.player.ui.server
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.ui.theme.LgColors

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import com.liuguang.player.data.ServerIconItem
import com.liuguang.player.data.ServerIconPackSource
import com.liuguang.player.data.ServerIconPackStore
import okhttp3.OkHttpClient
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgGlassDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.liuguang.player.R
import com.liuguang.player.data.HomeCacheStore
import com.liuguang.player.data.QualityLimitOption
import com.liuguang.player.data.ServerProfile
import com.liuguang.player.data.ServerUrlParser
import com.liuguang.player.data.SessionStore
import com.liuguang.player.ui.components.lg.LgActionSheet
import com.liuguang.player.ui.components.lg.LgActionSheetItem
import com.liuguang.player.ui.components.lg.LgBottomSheet
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LgLargeTitleTopBar
import com.liuguang.player.ui.components.lg.LgPrimaryButton
import com.liuguang.player.ui.components.lg.LgSecondaryButton
import com.liuguang.player.ui.components.lg.LgSegmentedControl
import com.liuguang.player.ui.components.lg.LgSheetDetent
import com.liuguang.player.ui.components.lg.LgTextButton
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Locale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liuguang.player.data.ApiException
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgGlassFallbackCardFill
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.theme.tabularNums
import kotlinx.coroutines.launch

data class ServerSheetItemUi(
    val id: String,
    val name: String,
    val subtitle: String,
    val initial: String,
    val avatarColor: Color,
    val isCurrent: Boolean,
    val iconUrl: String? = null,
)

@Composable
fun ServerSwitcherSheet(
    servers: List<ServerProfile>,
    activeServerId: String?,
    onDismiss: () -> Unit,
    onSelectServer: (String) -> Unit,
    onLoginGallery: () -> Unit,
    onAddOtherServer: () -> Unit,
    onManageServers: () -> Unit,
) {
    val items = remember(servers, activeServerId) {
        servers.map { srv ->
            val sub = if (srv.isGallery) {
                if (srv.activeUrlLatencyMs != null) "主线路 · ${srv.activeUrlLatencyMs} ms" else "主线路 · 已连接"
            } else {
                val count = srv.urls.size.coerceAtLeast(1)
                val lat = srv.activeUrlLatencyMs
                if (lat != null) "$count 条线路 · 最快 $lat ms" else "$count 条线路 · 已连接"
            }
            ServerSheetItemUi(
                id = srv.id,
                name = srv.displayName,
                subtitle = sub,
                initial = srv.displayName.trim().firstOrNull()?.uppercase() ?: "E",
                avatarColor = if (srv.isGallery) LgColors.Dark.galleryAvatar else LgColors.Dark.otherServerAvatar,
                isCurrent = srv.id == activeServerId,
                iconUrl = srv.iconUrl,
            )
        }
    }

    LgBottomSheet(
        visible = true,
        onDismiss = onDismiss,
        initialDetent = LgSheetDetent.Half,
    ) {
        ServerSwitchSheetContent(
            servers = items,
            hasGallery = servers.any { it.isGallery },
            onSelectServer = { id ->
                onSelectServer(id)
                onDismiss()
            },
            onManageServers = {
                onDismiss()
                onManageServers()
            },
            onAddOtherServer = {
                onDismiss()
                onAddOtherServer()
            },
            onLoginGallery = {
                onDismiss()
                onLoginGallery()
            },
        )
    }
}

/**
 * 0.2.1 切换服务器底部弹层内容（ServerSheet.dc.html，无底部提示字）。
 */
@Composable
fun ServerSwitchSheetContent(
    servers: List<ServerSheetItemUi>,
    hasGallery: Boolean = true,
    onSelectServer: (String) -> Unit,
    onManageServers: () -> Unit,
    onAddOtherServer: () -> Unit,
    onLoginGallery: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val backdrop = LocalLgBackdrop.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "切换服务器",
                fontSize = LgType.title3.fontSize,
                lineHeight = LgType.detailTitle.lineHeight,
                fontWeight = FontWeight.Bold,
                color = colors.label,
            )
            Text(
                text = "管理",
                fontSize = LgType.subhead.fontSize,
                lineHeight = LgType.subhead.lineHeight,
                color = colors.accentBlue,
                modifier = Modifier
                    .lgLiquidGlassButton(
                        onClick = onManageServers,
                        shape = androidx.compose.foundation.shape.CircleShape,
                        inheritBackdrop = false,
                    )
                    .padding(vertical = 5.dp, horizontal = 12.dp),
            )
        }

        if (servers.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .lgGlassSurface(
                        shape = RoundedCornerShape(14.dp),
                        fillColor = colors.glassFill,
                        borderColor = colors.glassBorderSubtle,
                        topHighlightColor = Color.White.copy(alpha = 0.14f),
                        backdrop = backdrop,
                    ),
            ) {
                servers.forEachIndexed { idx, srv ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectServer(srv.id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(srv.avatarColor),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!srv.iconUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = srv.iconUrl,
                                    contentDescription = srv.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    text = srv.initial,
                                    fontSize = LgType.callout.fontSize,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = srv.name,
                                fontSize = LgType.callout.fontSize,
                                lineHeight = LgType.callout.lineHeight,
                                fontWeight = FontWeight.Medium,
                                color = colors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = srv.subtitle,
                                fontSize = LgType.footnote.fontSize,
                                lineHeight = LgType.footnote.lineHeight,
                                color = colors.label2,
                                style = LgTheme.type.footnote.tabularNums(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (srv.isCurrent) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_lg_check),
                                contentDescription = "当前",
                                tint = colors.accentBlue,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    if (idx < servers.lastIndex) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp)
                                .height(1.dp)
                                .background(LgColors.serverBadgeNeutral),
                        )
                    }
                }
            }
        }

        if (!hasGallery) {
            LgPrimaryButton(
                text = "登录流光画廊",
                onClick = onLoginGallery,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .lgGlassSurface(
                    shape = RoundedCornerShape(14.dp),
                    fillColor = colors.glassFill,
                    borderColor = colors.glassBorderSubtle,
                    topHighlightColor = Color.White.copy(alpha = 0.14f),
                    backdrop = backdrop,
                )
                .lgLiquidGlassButton(
                    onClick = onAddOtherServer,
                    shape = RoundedCornerShape(14.dp),
                    backdrop = backdrop,
                )
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_lg_plus),
                contentDescription = null,
                tint = colors.accentBlue,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = "添加 Emby 服务器",
                fontSize = LgType.callout.fontSize,
                lineHeight = LgType.callout.lineHeight,
                fontWeight = FontWeight.Medium,
                color = colors.accentBlue,
            )
        }
    }
}

@Composable
fun ServerManageScreen(
    sessionStore: SessionStore,
    homeCacheStore: HomeCacheStore,
    apiClient: EmbyApiClient? = null,
    onBack: () -> Unit,
    onLoginGallery: () -> Unit,
    onAddOtherServer: () -> Unit,
) {
    val colors = LgTheme.colors
    val hairline = LgSpacing.hairline()
    val scope = rememberCoroutineScope()
    val servers by sessionStore.serversFlow.collectAsState()
    val activeServer by sessionStore.activeServerFlow.collectAsState()
    var deleteConfirmServer by remember { mutableStateOf<ServerProfile?>(null) }
    var editingServer by remember { mutableStateOf<ServerProfile?>(null) }
    var editSaving by remember { mutableStateOf(false) }
    var editError by remember { mutableStateOf<String?>(null) }
    var addRouteServer by remember { mutableStateOf<ServerProfile?>(null) }
    var newRouteText by remember { mutableStateOf("") }
    var countsByServerId by remember { mutableStateOf<Map<String, Pair<Int, Int>>>(emptyMap()) }

    // 0.3.6 先从本地缓存秒读每个服务器的电影/剧集总数，再并行拉取最新 /Items/Counts
    LaunchedEffect(servers) {
        if (servers.isEmpty()) return@LaunchedEffect
        val cachedMap = withContext(Dispatchers.IO) {
            servers.mapNotNull { srv ->
                val c = homeCacheStore.loadSync(srv.userId, srv.id)
                if (c != null && (c.movieCount > 0 || c.seriesCount > 0)) {
                    srv.id to (c.movieCount to c.seriesCount)
                } else {
                    null
                }
            }.toMap()
        }
        if (cachedMap.isNotEmpty()) {
            countsByServerId = countsByServerId + cachedMap
        }
        val client = apiClient ?: return@LaunchedEffect
        val fresh = coroutineScope {
            servers.map { srv ->
                async<Pair<String, Pair<Int, Int>>?> {
                    val res = runCatching { client.getLibraryItemCountsForServer(srv) }.getOrNull()
                        ?: return@async null
                    if (res.movieCount > 0 || res.seriesCount > 0) {
                        srv.id to (res.movieCount to res.seriesCount)
                    } else {
                        null
                    }
                }
            }.awaitAll().filterNotNull().toMap()
        }
        if (fresh.isNotEmpty()) {
            countsByServerId = countsByServerId + fresh
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 0.3.7 精修透明玻璃顶栏，与深色哑光背景无缝融合，与下方列表保留舒适间距
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LgGlassCircleButton(
                    iconRes = R.drawable.ic_lg_back,
                    contentDescription = "返回",
                    onClick = onBack,
                    size = 38.dp,
                    iconSize = 20.dp,
                )
                Text(
                    text = "服务器管理",
                    style = LgTheme.type.pageTitle,
                    color = colors.label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                LgGlassCircleButton(
                    iconRes = R.drawable.ic_lg_plus,
                    contentDescription = "添加服务器",
                    onClick = onAddOtherServer,
                    size = 38.dp,
                    iconSize = 20.dp,
                    iconTint = colors.tint,
                )
            }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = LgSpacing.pageHorizontal),
            contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(LgSpacing.cardGap),
        ) {
            if (servers.isEmpty()) {
                item(key = "empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = LgSpacing.s32),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(LgSpacing.s12),
                    ) {
                        LgEmptyState(
                            title = "还没有服务器",
                            description = "登录流光画廊或添加你自己的 Emby 服务器",
                        )
                        LgPrimaryButton(
                            text = "登录流光画廊",
                            onClick = onLoginGallery,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        LgSecondaryButton(
                            text = "添加其他服务器",
                            onClick = onAddOtherServer,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                items(servers, key = { it.id }, contentType = { "server_card" }) { srv ->
                    val isActive = srv.id == activeServer?.id
                    val counts = countsByServerId[srv.id]
                    val countText = if (counts != null && (counts.first > 0 || counts.second > 0)) {
                        buildList {
                            if (counts.first > 0) add("电影 ${String.format(Locale.US, "%,d", counts.first)}")
                            if (counts.second > 0) add("剧集 ${String.format(Locale.US, "%,d", counts.second)}")
                        }.joinToString(" · ")
                    } else {
                        "加载数量中..."
                    }

                    // 0.3.6 精简服务器列表项：仅保留图标 + 标题 + 电影/剧集数量 + 使用中标识，点击整行进入详情页
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .lgGlassSurface(
                                shape = RoundedCornerShape(18.dp),
                                fillColor = colors.glassFill,
                                borderColor = colors.glassBorderSubtle,
                                topHighlightColor = Color.White.copy(alpha = 0.14f),
                                backdrop = LocalLgBackdrop.current,
                                fallbackFillColor = LgGlassFallbackCardFill,
                            )
                            .clickable {
                                editError = null
                                editingServer = srv
                            }
                            .padding(horizontal = LgSpacing.s16, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(if (srv.isGallery) LgColors.Dark.galleryAvatar else LgColors.Dark.otherServerAvatar),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (!srv.iconUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = srv.iconUrl,
                                    contentDescription = srv.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    text = srv.displayName.trim().firstOrNull()?.uppercase() ?: "E",
                                    style = LgTheme.type.callout.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White,
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = srv.displayName,
                                color = colors.label,
                                style = LgTheme.type.headline,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = countText,
                                color = colors.label2,
                                style = LgTheme.type.footnote.tabularNums(),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isActive) {
                            Box(
                                modifier = Modifier
                                    .clip(LgTheme.shapes.xs)
                                    .background(colors.tintSoft)
                                    .padding(horizontal = LgSpacing.s8, vertical = LgSpacing.s4),
                            ) {
                                Text(
                                    text = "使用中",
                                    color = colors.tint,
                                    style = LgTheme.type.caption1.copy(fontWeight = FontWeight.SemiBold),
                                )
                            }
                        }
                        Text(
                            text = "›",
                            style = LgTheme.type.title3,
                            color = colors.label3,
                        )
                    }
                }
            }
            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(LgSpacing.s24))
            }
        }
        }
    }

    val editTarget = editingServer
    if (editTarget != null) {
        var draftIconUrl by remember(editTarget.id) { mutableStateOf(editTarget.iconUrl) }
        val isTargetActive = editTarget.id == activeServer?.id
        LgBottomSheet(
            visible = true,
            onDismiss = { if (!editSaving) editingServer = null },
            title = "服务器详情",
            initialDetent = LgSheetDetent.Full,
        ) {
            ServerEditSheetContent(
                serverName = editTarget.serverName.ifBlank { editTarget.displayName },
                initialRemark = editTarget.name,
                initialUrls = editTarget.urls,
                initialLockedIndex = editTarget.lockedUrlIndex,
                initialUsername = editTarget.username,
                initialIconUrl = draftIconUrl,
                okHttpClient = apiClient?.okHttpClient,
                onIconUrlChange = { draftIconUrl = it },
                isGallery = editTarget.isGallery,
                isActiveServer = isTargetActive,
                onSwitchToServer = {
                    sessionStore.setActiveServer(editTarget.id)
                    editingServer = null
                },
                saving = editSaving,
                errorMessage = editError,
                onSave = { remark, urls, lockedIdx, username, password ->
                    if (editSaving) return@ServerEditSheetContent
                    val cleanIcon = draftIconUrl?.trim()?.takeIf { it.isNotEmpty() }
                    val cleanUrls = if (editTarget.isGallery) {
                        editTarget.urls
                    } else {
                        urls.mapNotNull { ServerUrlParser.buildCandidateUrls(it).firstOrNull()?.trimEnd('/') }.distinct()
                    }
                    if (cleanUrls.isEmpty()) {
                        editError = "请至少保留一条有效线路地址"
                        return@ServerEditSheetContent
                    }
                    val credentialsChanged = username.trim() != editTarget.username.trim() || password.isNotEmpty()
                    if (credentialsChanged && apiClient != null) {
                        editSaving = true
                        editError = null
                        scope.launch {
                            try {
                                val targetBase = cleanUrls[(lockedIdx ?: 0).coerceIn(0, cleanUrls.lastIndex)]
                                val resp = apiClient.authenticateByName(
                                    username = username.trim(),
                                    password = password,
                                    baseUrl = targetBase,
                                )
                                if (resp.accessToken.isBlank() || resp.user.id.isBlank()) {
                                    editError = "登录响应缺少凭据"
                                } else {
                                    sessionStore.updateServer(editTarget.id) { cur ->
                                        cur.copy(
                                            name = remark.trim(),
                                            urls = cleanUrls,
                                            activeUrlIndex = (lockedIdx ?: cur.activeUrlIndex).coerceIn(0, cleanUrls.lastIndex),
                                            lockedUrlIndex = lockedIdx?.coerceIn(0, cleanUrls.lastIndex),
                                            accessToken = resp.accessToken,
                                            userId = resp.user.id,
                                            username = resp.user.name.ifBlank { username.trim() },
                                            iconUrl = cleanIcon,
                                        )
                                    }
                                    editingServer = null
                                }
                            } catch (e: ApiException) {
                                editError = if (e.statusCode == 401) "用户名或密码错误" else e.serverMessage
                            } catch (_: Throwable) {
                                editError = "重新登录失败，请检查地址或网络"
                            } finally {
                                editSaving = false
                            }
                        }
                    } else {
                        sessionStore.updateServer(editTarget.id) { cur ->
                            cur.copy(
                                name = remark.trim(),
                                urls = cleanUrls,
                                activeUrlIndex = (lockedIdx ?: cur.activeUrlIndex).coerceIn(0, cleanUrls.lastIndex),
                                lockedUrlIndex = lockedIdx?.coerceIn(0, cleanUrls.lastIndex),
                                iconUrl = cleanIcon,
                            )
                        }
                        editingServer = null
                    }
                },
                onRequestDelete = {
                    editingServer = null
                    deleteConfirmServer = editTarget
                },
            )
        }
    }

    val routeTarget = addRouteServer
    if (routeTarget != null) {
        LgGlassDialog(
            title = "添加备用线路",
            onDismissRequest = { addRouteServer = null },
            confirmText = "添加",
            onConfirm = {
                val candidate = ServerUrlParser.buildCandidateUrls(newRouteText).firstOrNull()
                if (!candidate.isNullOrBlank()) {
                    sessionStore.updateServer(routeTarget.id) { cur ->
                        val merged = (cur.urls + candidate).distinct()
                        cur.copy(urls = merged)
                    }
                }
                addRouteServer = null
            },
            dismissText = "取消",
            onDismissButton = { addRouteServer = null },
        ) {
            OutlinedTextField(
                value = newRouteText,
                onValueChange = { newRouteText = it },
                label = { Text("线路地址") },
                placeholder = { Text("https://line2.example.com") },
                singleLine = true,
                shape = LgTheme.shapes.m,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    val delTarget = deleteConfirmServer
    LgActionSheet(
        visible = delTarget != null,
        title = delTarget?.let { "删除「${it.displayName}」" },
        message = "将移除登录信息与本地首页缓存",
        actions = listOf(
            LgActionSheetItem(
                label = "删除服务器",
                isDestructive = true,
                onClick = {
                    val target = delTarget ?: return@LgActionSheetItem
                    homeCacheStore.clearForServer(target.id)
                    sessionStore.removeServer(target.id)
                    deleteConfirmServer = null
                },
            ),
        ),
        onDismiss = { deleteConfirmServer = null },
    )
}

/**
 * 0.2.1.1 编辑服务器内容（支持备注名、线路增删改与锁定、账号密码重登、底部红字删除服务器；画廊地址不可改）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServerEditSheetContent(
    serverName: String,
    initialRemark: String,
    initialUrls: List<String>,
    initialLockedIndex: Int?,
    initialUsername: String,
    isGallery: Boolean,
    isActiveServer: Boolean = true,
    onSwitchToServer: () -> Unit = {},
    saving: Boolean = false,
    errorMessage: String? = null,
    initialIconUrl: String? = null,
    okHttpClient: OkHttpClient? = null,
    onIconUrlChange: (String?) -> Unit = {},
    onSave: (remark: String, urls: List<String>, lockedIndex: Int?, username: String, password: String) -> Unit = { _, _, _, _, _ -> },
    onRequestDelete: () -> Unit = {},
) {
    val colors = LgTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val iconPackStore = remember(context) { ServerIconPackStore.fromContext(context) }
    var remark by remember(initialRemark) { mutableStateOf(initialRemark) }
    var urls by remember(initialUrls) { mutableStateOf(initialUrls) }
    var lockedIndex by remember(initialLockedIndex) { mutableStateOf(initialLockedIndex) }
    var newLine by remember { mutableStateOf("") }
    var username by remember(initialUsername) { mutableStateOf(initialUsername) }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var iconUrlText by remember(initialIconUrl) { mutableStateOf(initialIconUrl.orEmpty()) }
    var showIconPicker by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!isActiveServer) {
            LgSecondaryButton(
                text = "切换为当前服务器",
                onClick = onSwitchToServer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        OutlinedTextField(
            value = remark,
            onValueChange = { remark = it },
            label = { Text("备注名（默认：$serverName）") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        // 0.3.1 服务器图标入口行（点击打开独立多链接可搜索图标选择器）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .clickable { showIconPicker = true }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (isGallery) LgColors.Dark.galleryAvatar else LgColors.Dark.otherServerAvatar),
                    contentAlignment = Alignment.Center,
                ) {
                    val preview = iconUrlText.trim()
                    if (preview.startsWith("http://", true) || preview.startsWith("https://", true)) {
                        AsyncImage(
                            model = preview,
                            contentDescription = "服务器图标预览",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = (remark.trim().ifBlank { serverName }).firstOrNull()?.uppercase() ?: "E",
                            style = LgTheme.type.headline,
                            color = Color.White,
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "服务器图标",
                        fontSize = LgType.subhead.fontSize,
                        fontWeight = FontWeight.Medium,
                        color = colors.label,
                    )
                    Text(
                        text = if (iconUrlText.isBlank()) "点击更换或导入多组图标库" else "已设置自定义图标 · 点击更换",
                        fontSize = LgType.caption1.fontSize,
                        color = colors.label2,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (iconUrlText.isNotBlank()) {
                    Text(
                        text = "恢复默认",
                        fontSize = LgType.footnote.fontSize,
                        color = colors.label2,
                        modifier = Modifier
                            .lgLiquidGlassButton(
                                onClick = {
                                        iconUrlText = ""
                                        onIconUrlChange(null)
                                },
                                shape = androidx.compose.foundation.shape.CircleShape,
                                inheritBackdrop = false,
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.accentBlue.copy(alpha = 0.18f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "更换图标",
                        fontSize = LgType.footnote.fontSize,
                        fontWeight = FontWeight.Medium,
                        color = colors.accentBlue,
                    )
                }
            }
        }

        if (showIconPicker) {
            LgBottomSheet(
                visible = true,
                onDismiss = { showIconPicker = false },
                title = "选择服务器图标",
                initialDetent = LgSheetDetent.Full,
            ) {
                ServerIconPickerSheetContent(
                    currentIconUrl = iconUrlText,
                    iconPackStore = iconPackStore,
                    okHttpClient = okHttpClient,
                    onSelectIcon = { selected ->
                        iconUrlText = selected.orEmpty()
                        onIconUrlChange(selected)
                        showIconPicker = false
                    },
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (isGallery) "服务器地址（固定主线路）" else "服务器线路",
                    fontSize = LgType.footnote.fontSize,
                    color = colors.label2,
                )
                if (!isGallery && lockedIndex != null) {
                    Text(
                        text = "恢复自动选线",
                        fontSize = LgType.footnote.fontSize,
                        color = colors.accentBlue,
                        modifier = Modifier
                            .lgLiquidGlassButton(
                                onClick = { lockedIndex = null },
                                shape = androidx.compose.foundation.shape.CircleShape,
                                inheritBackdrop = false,
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            urls.forEachIndexed { idx, url ->
                val isLocked = lockedIndex == idx
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .lgGlassSurface(
                            shape = RoundedCornerShape(12.dp),
                            fillColor = if (isLocked) colors.tintSoft else colors.glassFill,
                            borderColor = if (isLocked) colors.accentBlue else colors.glassBorderSubtle,
                        )
                        .clickable(enabled = !isGallery) { lockedIndex = idx }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = url,
                        fontSize = LgType.footnote.fontSize,
                        color = colors.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (isLocked) {
                        Text("已锁定", fontSize = LgType.caption1.fontSize, color = colors.accentBlue)
                    }
                    if (!isGallery && urls.size > 1) {
                        Text(
                            text = "删除",
                            fontSize = LgType.caption1.fontSize,
                            color = colors.danger,
                            modifier = Modifier
                                .lgLiquidGlassButton(
                                    onClick = {
                                            val next = urls.filterIndexed { i, _ -> i != idx }
                                            urls = next
                                            if (lockedIndex == idx) lockedIndex = null
                                            else if ((lockedIndex ?: -1) > idx) lockedIndex = lockedIndex!! - 1
                                    },
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    inheritBackdrop = false,
                                )
                                .padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            if (!isGallery) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newLine,
                        onValueChange = { newLine = it },
                        placeholder = { Text("添加线路地址") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f),
                    )
                    LgSecondaryButton(
                        text = "添加",
                        onClick = {
                            val candidate = ServerUrlParser.buildCandidateUrls(newLine).firstOrNull()
                            if (!candidate.isNullOrBlank()) {
                                urls = (urls + candidate).distinct()
                                newLine = ""
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                    )
                }
            }
        }

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            label = { Text("用户名") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text("密码（修改账号或重登时填写）") },
            singleLine = true,
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                com.liuguang.player.ui.components.lg.LgLiquidGlassIconButton(
                    onClick = { passwordVisible = !passwordVisible },
                    size = 40.dp,
                    style = com.liuguang.player.ui.components.lg.LgLiquidGlassStyle.Transparent,
                    inheritBackdrop = false,
                ) {
                    val eyeColor = if (passwordVisible) colors.tint else colors.label2
                    Canvas(modifier = Modifier.size(20.dp)) {
                        val w = size.width
                        val h = size.height
                        val stroke = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round)
                        val eyePath = Path().apply {
                            moveTo(w * 0.08f, h * 0.5f)
                            quadraticTo(w * 0.5f, h * 0.12f, w * 0.92f, h * 0.5f)
                            quadraticTo(w * 0.5f, h * 0.88f, w * 0.08f, h * 0.5f)
                            close()
                        }
                        drawPath(path = eyePath, color = eyeColor, style = stroke)
                        drawCircle(
                            color = eyeColor,
                            radius = w * 0.15f,
                            center = Offset(w * 0.5f, h * 0.5f),
                            style = stroke,
                        )
                        if (!passwordVisible) {
                            drawLine(
                                color = eyeColor,
                                start = Offset(w * 0.18f, h * 0.82f),
                                end = Offset(w * 0.82f, h * 0.18f),
                                strokeWidth = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        if (!errorMessage.isNullOrBlank()) {
            Text(
                text = errorMessage,
                fontSize = LgType.footnote.fontSize,
                color = colors.danger,
            )
        }

        LgPrimaryButton(
            text = if (saving) "保存中..." else "保存修改",
            enabled = !saving,
            onClick = { onSave(remark, urls, lockedIndex, username, password) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            LgTextButton(
                text = "删除服务器",
                destructive = true,
                onClick = onRequestDelete,
            )
        }
    }
}

/**
 * 0.3.1 独立服务器图标选择器：
 * - 顶部实时搜索框（按图标名称 / 链接关键词过滤）
 * - 支持添加多个批量图标库链接（JSON / URL 列表），可逐个删除管理
 * - 支持直接填写单个自定义图片 URL
 * - 4 列整洁图标网格，点选即应用
 */
@Composable
private fun ServerIconPickerSheetContent(
    currentIconUrl: String,
    iconPackStore: ServerIconPackStore,
    okHttpClient: OkHttpClient?,
    onSelectIcon: (String?) -> Unit,
) {
    val colors = LgTheme.colors
    val scope = rememberCoroutineScope()
    var packs by remember { mutableStateOf(iconPackStore.loadPacks()) }
    var searchQuery by remember { mutableStateOf("") }
    var newPackUrl by remember { mutableStateOf("") }
    var directUrl by remember(currentIconUrl) { mutableStateOf(currentIconUrl) }
    var importing by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val allIcons = remember(packs) { iconPackStore.mergedIcons(packs) }
    val filteredIcons = remember(allIcons, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            allIcons
        } else {
            allIcons.filter {
                it.name.contains(q, ignoreCase = true) || it.url.contains(q, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 搜索框
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("搜索图标（共 ${allIcons.size} 个）") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        // 添加批量图标库链接（支持多个）
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = newPackUrl,
                onValueChange = { newPackUrl = it },
                placeholder = { Text("添加图标库链接（可添加多个 JSON/URL）") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .lgLiquidGlassButton(
                        onClick = {
                                val client = okHttpClient ?: OkHttpClient()
                                importing = true
                                statusMsg = null
                                scope.launch {
                                    runCatching { iconPackStore.addOrRefreshPack(client, newPackUrl) }
                                        .onSuccess { (added, updated) ->
                                            packs = updated
                                            newPackUrl = ""
                                            statusMsg = "已添加「${added.name}」（${added.icons.size} 个图标）"
                                        }
                                        .onFailure { err ->
                                            statusMsg = err.message ?: "导入失败，请检查链接"
                                        }
                                    importing = false
                                }
                        },
                        shape = RoundedCornerShape(12.dp),
                        enabled = !importing && newPackUrl.isNotBlank(),
                        fillColor = if (importing) colors.fill else colors.accentBlue,
                        inheritBackdrop = false,
                    )
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (importing) "导入中" else "添加",
                    style = LgTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    color = Color.White,
                )
            }
        }

        // 已添加的多组图标库标签（支持逐个移除）
        if (packs.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                items(packs, key = { it.url }) { pack ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "${pack.name} (${pack.icons.size})",
                            fontSize = LgType.caption1.fontSize,
                            color = colors.label,
                            maxLines = 1,
                        )
                        Text(
                            text = "×",
                            fontSize = LgType.footnote.fontSize,
                            fontWeight = FontWeight.Bold,
                            color = colors.label2,
                            modifier = Modifier
                                .lgLiquidGlassButton(
                                    onClick = {
                                            packs = iconPackStore.removePack(pack.url)
                                            statusMsg = "已移除「${pack.name}」"
                                    },
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    inheritBackdrop = false,
                                )
                                .padding(horizontal = 8.dp),
                        )
                    }
                }
            }
        }

        // 直接输入单张图标链接 + 恢复默认
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = directUrl,
                onValueChange = { directUrl = it },
                placeholder = { Text("或直接输入单张图标 URL") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .lgLiquidGlassButton(
                        onClick = {
                                onSelectIcon(directUrl.trim().takeIf { it.isNotEmpty() })
                        },
                        shape = RoundedCornerShape(12.dp),
                        fillColor = Color.White.copy(alpha = 0.12f),
                        inheritBackdrop = false,
                    )
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "应用",
                    style = LgTheme.type.footnote.copy(fontWeight = FontWeight.Medium),
                    color = Color.White,
                )
            }
        }

        if (!statusMsg.isNullOrBlank()) {
            Text(
                text = statusMsg!!,
                fontSize = LgType.caption1.fontSize,
                color = if (statusMsg!!.startsWith("已")) colors.success else colors.danger,
            )
        }

        // 4 列整洁图标网格
        if (filteredIcons.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (allIcons.isEmpty()) "请先在上方添加图标库链接" else "没有匹配的图标",
                    style = LgTheme.type.subhead,
                    color = colors.label2,
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 240.dp, max = 420.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                gridItems(filteredIcons, key = { it.url }) { iconItem ->
                    val selected = currentIconUrl.trim() == iconItem.url
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                if (selected) colors.accentBlue.copy(alpha = 0.16f)
                                else Color.White.copy(alpha = 0.045f),
                            )
                            .then(
                                if (selected) {
                                    Modifier.border(1.5.dp, colors.accentBlue, RoundedCornerShape(14.dp))
                                } else {
                                    Modifier
                                },
                            )
                            .clickable { onSelectIcon(iconItem.url) }
                            .padding(horizontal = 6.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.08f)),
                        ) {
                            AsyncImage(
                                model = iconItem.url,
                                contentDescription = iconItem.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Text(
                            text = iconItem.name.ifBlank { "图标" },
                            fontSize = LgType.caption2.fontSize,
                            color = if (selected) colors.label else colors.label2,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
