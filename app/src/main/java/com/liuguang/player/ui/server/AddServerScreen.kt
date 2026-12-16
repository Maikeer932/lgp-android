package com.liuguang.player.ui.server

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import com.liuguang.player.ui.components.lg.LgGlassDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.liuguang.player.R
import com.liuguang.player.data.ApiException
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.ServerCertTrustStore
import com.liuguang.player.data.ServerProfile
import com.liuguang.player.data.ServerUrlParser
import com.liuguang.player.data.SessionStore
import com.liuguang.player.data.SystemPublicInfo
import com.liuguang.player.data.UntrustedServerCertException
import com.liuguang.player.ui.components.lg.LgLargeTitleTopBar
import com.liuguang.player.ui.components.lg.LgPrimaryButton
import com.liuguang.player.ui.components.lg.LgTextButton
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import kotlinx.coroutines.launch
import java.util.UUID

@Composable
fun AddServerScreen(
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    onBack: () -> Unit,
    onServerAdded: () -> Unit,
) {
    val colors = LgTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var address by remember { mutableStateOf("") }
    var port by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var remark by remember { mutableStateOf("") }
    var extraUrls by remember { mutableStateOf<List<String>>(emptyList()) }

    var pasteBanner by remember { mutableStateOf<String?>(null) }
    var detectedInfoText by remember { mutableStateOf<String?>(null) }
    var cleartextWarning by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf(false) }
    var pendingCertPrompt by remember { mutableStateOf<UntrustedServerCertException?>(null) }

    fun applyClipboard(silent: Boolean) {
        val raw = readClipboardSafely(context)
        if (raw.isNullOrBlank()) {
            if (!silent) pasteBanner = "剪贴板为空，无法识别"
            return
        }
        val parsed = ServerUrlParser.parseClipboardText(raw)
        if (!parsed.hasAnyField) {
            if (!silent) pasteBanner = "未从剪贴板识别出服务器信息"
            return
        }
        // Fill fields for user confirmation — NEVER auto-submit; NEVER log clipboard content
        if (parsed.address.isNotBlank()) address = parsed.address
        if (parsed.port.isNotBlank()) port = parsed.port
        if (parsed.username.isNotBlank()) username = parsed.username
        if (parsed.password.isNotBlank()) password = parsed.password
        if (parsed.remark.isNotBlank()) remark = parsed.remark
        if (parsed.extraUrls.isNotEmpty()) extraUrls = parsed.extraUrls
        cleartextWarning = ServerUrlParser.isCleartextHttp(address)
        pasteBanner = "已从剪贴板识别，请确认信息后点击连接"
    }

    // Read clipboard once on entering screen (foreground only; silently ignored if blocked)
    LaunchedEffect(Unit) {
        applyClipboard(silent = true)
    }

    fun connectAndLogin() {
        val candidates = ServerUrlParser.buildCandidateUrls(address, port)
        if (candidates.isEmpty()) {
            errorMessage = "请输入有效的服务器地址"
            return
        }
        val cleanUser = username.trim()
        if (cleanUser.isEmpty()) {
            errorMessage = "请输入用户名"
            return
        }
        if (connecting) return

        connecting = true
        errorMessage = null
        detectedInfoText = null

        scope.launch {
            try {
                // Step 1: Probe /System/Info/Public (at most 2 candidates: https then http)
                var resolvedUrl: String? = null
                var publicInfo: SystemPublicInfo? = null

                for (candidate in candidates.take(2)) {
                    try {
                        val info = apiClient.getPublicSystemInfo(candidate)
                        resolvedUrl = candidate
                        publicInfo = info
                        break
                    } catch (e: ApiException) {
                        // 401/403 means server is reachable via this protocol; don't downgrade to http
                        if (e.statusCode == 401 || e.statusCode == 403) {
                            resolvedUrl = candidate
                            break
                        }
                    } catch (e: Throwable) {
                        val certEx = ServerCertTrustStore.findUntrustedCertException(e)
                        if (certEx != null) {
                            if (ServerProfile.isGalleryUrl(candidate)) {
                                errorMessage = "证书校验失败（网络可能被拦截）"
                            } else {
                                pendingCertPrompt = certEx
                            }
                            connecting = false
                            return@launch
                        }
                    }
                }

                val targetUrl = resolvedUrl
                if (targetUrl == null) {
                    errorMessage = "连不上服务器，检查一下地址或端口"
                    connecting = false
                    return@launch
                }

                if (ServerUrlParser.isCleartextHttp(targetUrl)) {
                    cleartextWarning = true
                }

                if (publicInfo != null) {
                    val typeLabel = if (publicInfo.detectedServerType == "jellyfin") "Jellyfin" else "Emby"
                    val verPart = publicInfo.version.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
                    detectedInfoText = "已识别：${publicInfo.serverName.ifBlank { typeLabel }}（$typeLabel$verPart）"
                }

                // Step 2: AuthenticateByName
                val authResp = apiClient.authenticateByName(
                    username = cleanUser,
                    password = password,
                    baseUrl = targetUrl,
                )
                if (authResp.accessToken.isBlank() || authResp.user.id.isBlank()) {
                    errorMessage = "登录响应缺少凭据，请检查账号或服务器状态"
                    connecting = false
                    return@launch
                }

                // Collect normalized multi-route URLs (primary first + any extra routes)
                val allUrls = LinkedHashSet<String>()
                allUrls.add(targetUrl.trimEnd('/'))
                extraUrls.forEach { rawExtra ->
                    val built = ServerUrlParser.buildCandidateUrls(rawExtra).firstOrNull()
                    if (!built.isNullOrBlank()) allUrls.add(built.trimEnd('/'))
                }

                val isGallery = ServerProfile.isGalleryUrl(targetUrl)
                val profileId = if (isGallery) ServerProfile.GALLERY_SERVER_ID else UUID.randomUUID().toString()
                val resolvedServerName = publicInfo?.serverName?.trim().orEmpty()
                    .ifBlank { if (isGallery) "流光画廊" else "" }

                val profile = ServerProfile(
                    id = profileId,
                    name = remark.trim(),
                    serverName = resolvedServerName,
                    serverType = publicInfo?.detectedServerType ?: "emby",
                    serverVersion = publicInfo?.version.orEmpty(),
                    urls = allUrls.toList(),
                    activeUrlIndex = 0,
                    accessToken = authResp.accessToken,
                    userId = authResp.user.id,
                    username = authResp.user.name.ifBlank { cleanUser },
                )
                sessionStore.upsertServer(profile, setActive = true)
                onServerAdded()
            } catch (e: ApiException) {
                errorMessage = when (e.statusCode) {
                    401 -> "用户名或密码错误"
                    403 -> e.serverMessage.ifBlank { "该服务器不允许本客户端，请联系服主" }
                    else -> e.serverMessage.ifBlank { "连接失败，请稍后重试" }
                }
            } catch (e: Throwable) {
                val certEx = ServerCertTrustStore.findUntrustedCertException(e)
                if (certEx != null) {
                    pendingCertPrompt = certEx
                } else {
                    errorMessage = "连不上服务器，检查一下地址或换条线路"
                }
            } finally {
                connecting = false
            }
        }
    }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = colors.bgElevated2,
        unfocusedContainerColor = colors.bgElevated,
        focusedTextColor = colors.label,
        unfocusedTextColor = colors.label,
        focusedBorderColor = colors.tint,
        unfocusedBorderColor = colors.separator,
        focusedLabelColor = colors.tint,
        unfocusedLabelColor = colors.label2,
        cursorColor = colors.tint,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.detailDarkMatteBg),
    ) {
        LgLargeTitleTopBar(
            title = "添加服务器",
            collapseFraction = 1f,
            navigationIcon = {
                com.liuguang.player.ui.components.lg.LgGlassCircleButton(
                    iconRes = R.drawable.ic_lg_back,
                    contentDescription = "返回",
                    onClick = onBack,
                    iconTint = colors.label,
                    iconSize = LgSpacing.iconTopBar,
                )
            },
            actions = {
                LgTextButton(
                    text = "粘贴识别",
                    enabled = !connecting,
                    onClick = { applyClipboard(silent = false) },
                )
            },
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s12),
            verticalArrangement = Arrangement.spacedBy(LgSpacing.s12),
        ) {
            if (!pasteBanner.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(LgTheme.shapes.m)
                        .background(colors.tintSoft)
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                ) {
                    Text(
                        text = pasteBanner!!,
                        color = colors.tint,
                        style = LgTheme.type.footnote,
                    )
                }
            }

            if (cleartextWarning || ServerUrlParser.isCleartextHttp(address)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(LgTheme.shapes.m)
                        .background(colors.warning.copy(alpha = 0.14f))
                        .padding(horizontal = LgSpacing.s16, vertical = LgSpacing.s12),
                ) {
                    Text(
                        text = "这个地址不加密，密码可能被窃听",
                        color = colors.warning,
                        style = LgTheme.type.footnote,
                    )
                }
            }

            OutlinedTextField(
                value = address,
                onValueChange = {
                    address = it
                    cleartextWarning = ServerUrlParser.isCleartextHttp(it)
                },
                label = { Text("服务器地址") },
                placeholder = { Text("https://emby.example.com", color = colors.label3) },
                singleLine = true,
                enabled = !connecting,
                shape = LgTheme.shapes.m,
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = port,
                onValueChange = { port = it.filter(Char::isDigit).take(5) },
                label = { Text("端口（可选，默认 443）") },
                placeholder = { Text("如 8920 / 8096", color = colors.label3) },
                singleLine = true,
                enabled = !connecting,
                shape = LgTheme.shapes.m,
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("用户名") },
                singleLine = true,
                enabled = !connecting,
                shape = LgTheme.shapes.m,
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("密码") },
                singleLine = true,
                enabled = !connecting,
                shape = LgTheme.shapes.m,
                colors = textFieldColors,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = remark,
                onValueChange = { remark = it },
                label = { Text("备注名（可选）") },
                placeholder = { Text("留空则使用服务器名称", color = colors.label3) },
                singleLine = true,
                enabled = !connecting,
                shape = LgTheme.shapes.m,
                colors = textFieldColors,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                modifier = Modifier.fillMaxWidth(),
            )

            if (extraUrls.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(LgTheme.shapes.m)
                        .background(colors.bgElevated)
                        .padding(LgSpacing.s16),
                    verticalArrangement = Arrangement.spacedBy(LgSpacing.s8),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "已识别备用线路 (${extraUrls.size} 条)",
                            color = colors.label,
                            style = LgTheme.type.headline,
                        )
                        LgTextButton(
                            text = "清空",
                            onClick = { extraUrls = emptyList() },
                        )
                    }
                    extraUrls.forEachIndexed { i, url ->
                        Text(
                            text = "线路 ${i + 2}：$url",
                            color = colors.label2,
                            style = LgTheme.type.footnote,
                        )
                    }
                }
            }

            if (!detectedInfoText.isNullOrBlank()) {
                Text(
                    text = detectedInfoText!!,
                    color = colors.success,
                    style = LgTheme.type.footnote,
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(
                    text = errorMessage!!,
                    color = colors.danger,
                    style = LgTheme.type.footnote,
                )
            }

            Spacer(modifier = Modifier.height(LgSpacing.s8))

            LgPrimaryButton(
                text = if (connecting) "连接中..." else "连接",
                enabled = !connecting,
                onClick = { connectAndLogin() },
                leadingIcon = if (connecting) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(LgSpacing.iconListRow),
                            strokeWidth = 2.dp,
                            color = colors.label,
                        )
                    }
                } else {
                    null
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(LgSpacing.s20))
        }
    }

    val certEx = pendingCertPrompt
    if (certEx != null) {
        LgGlassDialog(
            title = "是否信任此服务器的证书？",
            onDismissRequest = { pendingCertPrompt = null },
            confirmText = "信任并连接",
            onConfirm = {
                apiClient.certTrustStore.trust(certEx.hostPortKey, certEx.sha256Fingerprint)
                pendingCertPrompt = null
                connectAndLogin()
            },
            dismissText = "取消",
            onDismissButton = { pendingCertPrompt = null },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(LgSpacing.s8)) {
                Text(
                    text = "该服务器使用自签名或未被系统信任的证书。信任后仅对 ${certEx.hostPortKey} 生效，若证书变更将重新询问。",
                    color = colors.label2,
                    style = LgTheme.type.footnote,
                )
                Text(
                    text = "SHA-256 指纹：\n${certEx.sha256Fingerprint}",
                    color = colors.label,
                    style = LgTheme.type.caption1.copy(fontFamily = FontFamily.Monospace),
                )
                if (certEx.validUntil.isNotBlank()) {
                    Text(
                        text = "有效期至：${certEx.validUntil}",
                        color = colors.label2,
                        style = LgTheme.type.footnote,
                    )
                }
            }
        }
    }
}

private fun readClipboardSafely(context: Context): String? {
    return try {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        clip.getItemAt(0)?.coerceToText(context)?.toString()
    } catch (_: Exception) {
        null
    }
}
