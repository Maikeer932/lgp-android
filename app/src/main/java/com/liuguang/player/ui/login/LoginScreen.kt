package com.liuguang.player.ui.login
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.ui.theme.LgColors

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.ApiException
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.PosterWallCache
import com.liuguang.player.data.ServerCertTrustStore
import com.liuguang.player.data.SessionStore
import com.liuguang.player.data.UserSession
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LgPrimaryButton
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import kotlinx.coroutines.launch

private val LOGIN_WALL_TONES = listOf(
    LgColors.toneSlate, LgColors.toneUmber, LgColors.tonePine, LgColors.toneIris,
    LgColors.toneNavy, LgColors.toneBronze, LgColors.toneCharcoal, LgColors.toneTeal,
)

@Composable
fun LoginScreen(
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    onLoginSuccess: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val wallCache = remember(context) { PosterWallCache.fromContext(context) }
    var posterUrls by remember { mutableStateOf(wallCache.loadUrls()) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val needsTmdbRefresh = posterUrls.isEmpty() || posterUrls.none { it.contains("image.tmdb.org") }
        if (needsTmdbRefresh) {
            val fetched = PosterWallCache.fetchPublicWallUrls(apiClient.okHttpClient)
            if (fetched.isNotEmpty()) {
                wallCache.saveUrls(fetched)
                posterUrls = fetched
            }
        }
    }

    fun submit() {
        val u = username.trim()
        if (u.isEmpty()) {
            errorMessage = "请输入用户名"
            return
        }
        if (loading) return
        loading = true
        errorMessage = null
        scope.launch {
            try {
                val resp = apiClient.authenticateByName(
                    username = u,
                    password = password,
                    baseUrl = EmbyApiClient.BASE_URL,
                )
                if (resp.accessToken.isBlank() || resp.user.id.isBlank()) {
                    errorMessage = "登录响应缺少凭据"
                } else {
                    sessionStore.saveSession(
                        UserSession(
                            accessToken = resp.accessToken,
                            userId = resp.user.id,
                            username = resp.user.name.ifBlank { u },
                        ),
                    )
                    // 登录后查询 /lgroom/me 同步白线资格
                    runCatching { apiClient.refreshGalleryLine2Entitlement() }
                    onLoginSuccess()
                }
            } catch (e: ApiException) {
                errorMessage = e.serverMessage
            } catch (e: Throwable) {
                errorMessage = if (ServerCertTrustStore.findUntrustedCertException(e) != null) {
                    "证书校验失败（网络可能被拦截）"
                } else {
                    "连不上服务器，检查一下地址或换条线路"
                }
            } finally {
                loading = false
            }
        }
    }

    LoginScreenContent(
        posterUrls = posterUrls,
        username = username,
        password = password,
        loading = loading,
        errorMessage = errorMessage,
        onUsernameChange = { username = it },
        onPasswordChange = { password = it },
        onSubmit = ::submit,
        onBack = onBack,
    )
}

/**
 * 0.2.1.2 流光画廊登录页：
 * 海报墙压暗背景 + 顶部 ic_gallery_logo 与大号“流光画廊”（无副标题）+ 玻璃输入框 + 主液态玻璃按钮“登录”。
 */
@Composable
fun LoginScreenContent(
    posterUrls: List<String> = emptyList(),
    username: String = "",
    password: String = "",
    loading: Boolean = false,
    errorMessage: String? = null,
    onUsernameChange: (String) -> Unit = {},
    onPasswordChange: (String) -> Unit = {},
    onSubmit: () -> Unit = {},
    onBack: (() -> Unit)? = null,
) {
    val colors = LgTheme.colors

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.detailDarkMatteBg),
    ) {
        // 复用动态 TMDB 热门竖版海报墙并压暗
        com.liuguang.player.ui.welcome.AnimatedTmdbPosterWall(
            posterUrls = posterUrls,
            alpha = 0.52f,
            modifier = Modifier.fillMaxSize(),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to colors.detailDarkMatteBg.copy(alpha = 0.62f),
                        0.45f to colors.detailDarkMatteBg.copy(alpha = 0.84f),
                        1f to colors.detailDarkMatteBg.copy(alpha = 0.96f),
                    ),
                ),
        )

        if (onBack != null) {
            LgGlassCircleButton(
                iconRes = R.drawable.ic_lg_back,
                contentDescription = "返回",
                onClick = onBack,
                size = 36.dp,
                iconSize = 20.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 10.dp),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_gallery_logo),
                contentDescription = "流光画廊 Logo",
                modifier = Modifier.size(64.dp),
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "流光画廊",
                fontSize = LgType.displayMedium.fontSize,
                lineHeight = LgType.displayMedium.lineHeight,
                fontWeight = FontWeight.Bold,
                color = colors.label,
            )

            Spacer(modifier = Modifier.height(32.dp))

            GlassInputField(
                value = username,
                onValueChange = onUsernameChange,
                placeholder = "用户名",
                enabled = !loading,
                imeAction = ImeAction.Next,
            )
            Spacer(modifier = Modifier.height(12.dp))
            GlassInputField(
                value = password,
                onValueChange = onPasswordChange,
                placeholder = "密码",
                enabled = !loading,
                isPassword = true,
                imeAction = ImeAction.Done,
                onDone = onSubmit,
            )

            if (!errorMessage.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = errorMessage,
                    color = colors.danger,
                    style = LgTheme.type.footnote,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
            LgPrimaryButton(
                text = if (loading) "登录中..." else "登录",
                enabled = !loading,
                onClick = onSubmit,
                shape = RoundedCornerShape(26.dp),
                leadingIcon = if (loading) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(LgSpacing.iconListRow),
                            strokeWidth = 2.dp,
                            color = colors.label,
                        )
                    }
                } else null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun GlassInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    enabled: Boolean,
    isPassword: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    onDone: () -> Unit = {},
) {
    val colors = LgTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .lgGlassSurface(
                shape = RoundedCornerShape(16.dp),
                fillColor = colors.glassFill,
                borderColor = colors.glassBorder,
                topHighlightColor = Color.White.copy(alpha = 0.16f),
            )
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                fontSize = LgType.callout.fontSize,
                color = colors.label3,
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = true,
            textStyle = TextStyle(color = colors.label, fontSize = LgType.callout.fontSize),
            cursorBrush = SolidColor(Color.White),
            visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(
                keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
                imeAction = imeAction,
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
