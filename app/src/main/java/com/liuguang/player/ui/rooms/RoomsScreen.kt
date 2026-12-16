package com.liuguang.player.ui.rooms

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.SessionStore
import com.liuguang.player.data.TimeTicks
import com.liuguang.player.player.watchparty.WatchRoomFormatter
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.NetworkErrorView
import com.liuguang.player.ui.components.UserAvatar
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgLargeTitleHeader
import com.liuguang.player.ui.components.lg.LgLargeTitleTopBar
import com.liuguang.player.ui.components.lg.LgLiuguangRefreshIndicator
import com.liuguang.player.ui.components.lg.LgRollingNumberText
import com.liuguang.player.ui.components.lg.lgPressScale
import com.liuguang.player.ui.components.lg.rememberLgLargeTitleCollapseFraction
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.tabularNums
import com.liuguang.player.ui.viewmodel.RoomsViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomsScreen(
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    onJoinRoom: (
        roomCode: String,
        itemId: String,
        title: String,
        startPositionTicks: Long,
        initialPaused: Boolean,
        initialSpeed: Double,
        tapElapsedMs: Long,
    ) -> Unit,
    onLogout: () -> Unit,
    scrollToTopTrigger: Int = 0,
    viewModel: RoomsViewModel = viewModel(),
) {
    val colors = LgTheme.colors
    val uiState by viewModel.uiState.collectAsState()
    val listState = rememberLazyListState()
    var lastHandledTopTick by remember { mutableIntStateOf(scrollToTopTrigger) }
    LaunchedEffect(scrollToTopTrigger) {
        if (scrollToTopTrigger > lastHandledTopTick) {
            lastHandledTopTick = scrollToTopTrigger
            listState.animateScrollToItem(0)
        }
    }
    val collapseFraction by rememberLgLargeTitleCollapseFraction(listState)
    val pullState = rememberPullToRefreshState()

    val rooms = uiState.rooms
    val itemsById = uiState.itemsById
    val initialLoading = uiState.initialLoading
    val isRefreshing = uiState.isRefreshing
    val errorMsg = uiState.errorMsg
    val accessDeniedMsg = uiState.accessDeniedMsg
    var manualRefreshKey by remember { mutableIntStateOf(0) }

    suspend fun fetchLobby(showSpinner: Boolean): Boolean {
        val session = sessionStore.getSession()
        if (session == null) {
            onLogout()
            return false
        }
        return viewModel.fetchLobby(
            showSpinner = showSpinner,
            fetchRooms = { apiClient.getWatchRooms() },
            fetchMissingItems = { missingIds -> apiClient.getItemsByIds(session.userId, missingIds) },
            onAuthExpired = {
                sessionStore.clearSession()
                onLogout()
            },
        )
    }

    // Manual refresh + periodic 10s auto-refresh while on this tab (stops on 403/426)
    LaunchedEffect(manualRefreshKey) {
        val shouldContinue = fetchLobby(showSpinner = manualRefreshKey > 0)
        if (!shouldContinue) return@LaunchedEffect
        while (isActive) {
            delay(10_000L)
            if (!fetchLobby(showSpinner = false)) break
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
        LgLargeTitleTopBar(
            title = "房间",
            collapseFraction = collapseFraction,
            actions = {
                com.liuguang.player.ui.components.lg.LgGlassCircleButton(
                    iconRes = com.liuguang.player.R.drawable.ic_lg_refresh,
                    contentDescription = "刷新",
                    onClick = { manualRefreshKey++ },
                    iconTint = colors.label,
                )
            },
        )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                initialLoading && rooms.isEmpty() -> LoadingView()
                accessDeniedMsg != null -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    LgEmptyState(
                        title = "暂不可用",
                        description = accessDeniedMsg,
                        illustrationRes = R.drawable.ic_lg_rooms_outline,
                    )
                }
                errorMsg != null && rooms.isEmpty() -> NetworkErrorView(
                    message = errorMsg,
                    onRetry = { manualRefreshKey++ },
                )
                else -> {
                    PullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = { manualRefreshKey++ },
                        state = pullState,
                        indicator = {
                            LgLiuguangRefreshIndicator(
                                pullProgress = pullState.distanceFraction.coerceIn(0f, 1f),
                                isRefreshing = isRefreshing,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (rooms.isEmpty()) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                LgLargeTitleHeader(title = "房间", collapseFraction = 0f)
                                Box(
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LgEmptyState(
                                        title = "现在没有人在一起看",
                                        description = "去详情页点「一起看」开一个房间吧",
                                        illustrationRes = R.drawable.ic_lg_rooms_outline,
                                    )
                                }
                            }
                        } else {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 128.dp),
                                verticalArrangement = Arrangement.spacedBy(LgSpacing.cardGap),
                            ) {
                                item(key = "rooms_large_title", contentType = "large_title") {
                                    LgLargeTitleHeader(
                                        title = "房间",
                                        subtitle = "正在一起看",
                                        collapseFraction = collapseFraction,
                                    )
                                }
                                items(rooms, key = { it.roomCode }, contentType = { "room_card" }) { room ->
                                    val item = itemsById[room.itemId]
                                    val thumbUrl = item?.let { apiClient.thumbImageUrl(it, maxWidth = 480, quality = 85) }
                                    val coverUrl = (thumbUrl ?: if (item != null) {
                                        apiClient.primaryImageUrl(item, maxWidth = 360, quality = 85)
                                    } else {
                                        apiClient.imageUrl(room.itemId, maxWidth = 360, quality = 80, imageType = "Primary")
                                    }).orEmpty()
                                    val title = item?.name?.takeIf { it.isNotBlank() } ?: "影片 #${room.itemId}"
                                    val durationSec = item?.runTimeTicks?.takeIf { it > 0L }?.let { TimeTicks.ticksToSeconds(it) }
                                    val progressText = WatchRoomFormatter.formatLobbyProgress(
                                        positionSec = room.positionSec,
                                        durationSec = durationSec,
                                        paused = room.paused,
                                    )
                                    val currentToken = sessionStore.getSession()?.accessToken
                                    RoomLobbyCard(
                                        title = title,
                                        coverUrl = coverUrl,
                                        hostUserId = room.hostUserId,
                                        hostName = room.hostName.ifBlank { "房主" },
                                        hostAvatarUrl = room.avatarUrl,
                                        token = currentToken,
                                        memberCount = room.memberCount,
                                        progressText = progressText,
                                        onClick = {
                                            onJoinRoom(
                                                room.roomCode,
                                                room.itemId,
                                                title,
                                                TimeTicks.secondsToTicks(room.positionSec),
                                                room.paused,
                                                room.speed,
                                                SystemClock.elapsedRealtime(),
                                            )
                                        },
                                        modifier = Modifier.padding(horizontal = LgSpacing.pageHorizontal),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun RoomLobbyCard(
    title: String,
    coverUrl: String,
    hostUserId: String,
    hostName: String,
    hostAvatarUrl: String?,
    token: String?,
    memberCount: Int,
    progressText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .lgPressScale(interactionSource = interactionSource)
            .clip(LgTheme.shapes.m)
            .background(colors.bgElevated)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(LgSpacing.s12),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .width(128.dp)
                .aspectRatio(1.5f)
                .clip(LgTheme.shapes.s)
                .background(colors.bgElevated2),
        )
        Spacer(modifier = Modifier.width(LgSpacing.s12))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(LgSpacing.s8),
        ) {
            Text(
                text = title,
                style = LgTheme.type.headline,
                color = colors.label,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
            ) {
                UserAvatar(
                    userId = hostUserId,
                    displayName = hostName,
                    avatarUrl = hostAvatarUrl,
                    token = token,
                    size = 20.dp,
                )
                Text(
                    text = "$hostName · ",
                    style = LgTheme.type.footnote,
                    color = colors.label2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LgRollingNumberText(
                    value = memberCount.toLong(),
                    format = { "${it}人在看" },
                    style = LgTheme.type.footnote,
                    color = colors.label2,
                )
            }
            Text(
                text = progressText,
                style = LgTheme.type.caption1.tabularNums(),
                color = colors.tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
