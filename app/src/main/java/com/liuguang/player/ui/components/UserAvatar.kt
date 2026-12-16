package com.liuguang.player.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.liuguang.player.BuildConfig
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.ui.theme.LgTheme
import kotlin.math.abs

@Composable
fun UserAvatar(
    userId: String,
    displayName: String,
    avatarUrl: String?,
    token: String? = null,
    size: Dp = 28.dp,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val palette = remember(colors) {
        listOf(
            colors.tint,
            colors.liuguangMid,
            colors.liuguangEnd,
            colors.success,
            colors.bgElevated2,
        )
    }
    val bgColor = remember(userId, palette) {
        val idx = abs(userId.hashCode()) % palette.size
        palette[idx]
    }
    val initial = remember(displayName, userId) {
        val trimmed = displayName.trim()
        if (trimmed.isNotEmpty()) trimmed.substring(0, 1).uppercase() else "?"
    }
    val fullUrl = remember(avatarUrl) {
        val raw = avatarUrl?.trim().orEmpty()
        when {
            raw.isEmpty() -> null
            raw.startsWith("http://") || raw.startsWith("https://") -> raw
            raw.startsWith("/") -> "${EmbyApiClient.BASE_URL}$raw"
            else -> "${EmbyApiClient.BASE_URL}/$raw"
        }
    }

    var imageFailed by remember(fullUrl) { mutableStateOf(false) }
    val initialStyle = if (size >= 34.dp) LgTheme.type.footnote else LgTheme.type.caption1

    Box(
        modifier = modifier
            .size(size)
            .clip(LgTheme.shapes.full)
            .background(bgColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            color = colors.label,
            style = initialStyle.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
        )
        if (fullUrl != null && !imageFailed) {
            val ctx = LocalContext.current
            val request = remember(fullUrl, token) {
                ImageRequest.Builder(ctx)
                    .data(fullUrl)
                    .apply {
                        if (!token.isNullOrBlank()) {
                            addHeader("X-Emby-Token", token)
                        }
                        addHeader("X-LG-App-Version", BuildConfig.VERSION_CODE.toString())
                    }
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier
                    .size(size)
                    .clip(LgTheme.shapes.full),
            )
        }
    }
}
