package com.liuguang.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.liuguang.player.R
import com.liuguang.player.player.watchparty.ChatDisplayMessage
import com.liuguang.player.player.watchparty.RoomMember
import com.liuguang.player.player.watchparty.WatchRoomConnectionState
import com.liuguang.player.player.watchparty.WatchRoomProtocol
import com.liuguang.player.player.watchparty.WatchRoomSnapshot
import com.liuguang.player.ui.components.UserAvatar
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgActionSheet
import com.liuguang.player.ui.components.lg.LgActionSheetItem
import com.liuguang.player.ui.components.lg.LgAvatarModel
import com.liuguang.player.ui.components.lg.LgAvatarStack
import com.liuguang.player.ui.components.lg.LgBottomSheet
import com.liuguang.player.ui.components.lg.LgRollingNumberText
import com.liuguang.player.ui.components.lg.LgSheetDetent
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import kotlinx.coroutines.launch

@Composable
fun WatchPartyTopPill(
    snapshot: WatchRoomSnapshot,
    chatExpanded: Boolean,
    hasUnreadChat: Boolean,
    onClickMembers: () -> Unit,
    onToggleChat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val avatarModels = remember(snapshot.members) {
        snapshot.members.map { m ->
            LgAvatarModel(id = m.userId, displayName = m.name, imageUrl = m.avatarUrl)
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
    ) {
        Row(
            modifier = Modifier
                .lgLiquidGlassButton(
                    onClick = onClickMembers,
                    shape = LgTheme.shapes.full,
                    fillColor = colors.playerScrim,
                    inheritBackdrop = false,
                )
                .padding(horizontal = LgSpacing.s12, vertical = LgSpacing.s4 + 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
        ) {
            if (avatarModels.isNotEmpty()) {
                LgAvatarStack(
                    members = avatarModels,
                    maxVisible = 3,
                    avatarSize = 22.dp,
                    overlap = 6.dp,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_lg_rooms_outline),
                    contentDescription = "房间成员",
                    tint = colors.tint,
                    modifier = Modifier.size(16.dp),
                )
            }
            when {
                snapshot.connectionState == WatchRoomConnectionState.RECONNECTING -> {
                    Text(
                        text = "一起看 · 重连中",
                        color = colors.label,
                        style = LgTheme.type.footnote,
                    )
                }
                snapshot.roomCode == null -> {
                    Text(
                        text = "一起看 · 连接中",
                        color = colors.label,
                        style = LgTheme.type.footnote,
                    )
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "一起看 · ",
                            color = colors.label,
                            style = LgTheme.type.footnote,
                        )
                        LgRollingNumberText(
                            value = snapshot.onlineCount.toLong(),
                            format = { "${it}人" },
                            style = LgTheme.type.footnote,
                            color = colors.label,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .lgLiquidGlassButton(
                    onClick = onToggleChat,
                    shape = LgTheme.shapes.full,
                    fillColor = if (chatExpanded) colors.tint else colors.playerScrim,
                    inheritBackdrop = false,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_chat),
                contentDescription = "聊天",
                tint = colors.label,
                modifier = Modifier.size(18.dp),
            )
            if (hasUnreadChat && !chatExpanded) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(7.dp)
                        .clip(LgTheme.shapes.full)
                        .background(colors.danger),
                )
            }
        }
    }
}

@Composable
fun WatchPartyFloatingBubbles(
    messages: List<ChatDisplayMessage>,
    token: String? = null,
    modifier: Modifier = Modifier,
) {
    if (messages.isEmpty()) return
    val colors = LgTheme.colors
    Column(
        modifier = modifier.widthIn(max = 290.dp),
        verticalArrangement = Arrangement.spacedBy(LgSpacing.s8),
    ) {
        messages.takeLast(3).forEach { msg ->
            Row(
                modifier = Modifier
                    .clip(LgTheme.shapes.m)
                    .background(colors.playerScrim)
                    .padding(horizontal = LgSpacing.s8, vertical = LgSpacing.s4),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
            ) {
                UserAvatar(
                    userId = msg.fromUserId,
                    displayName = msg.fromName,
                    avatarUrl = msg.avatarUrl,
                    token = token,
                    size = 22.dp,
                )
                Text(
                    text = "${msg.fromName}：",
                    color = colors.tint,
                    style = LgTheme.type.footnote.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                )
                Text(
                    text = msg.text,
                    color = colors.label,
                    style = LgTheme.type.footnote,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun WatchPartyChatPanel(
    messages: List<ChatDisplayMessage>,
    token: String? = null,
    onSend: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LgTheme.colors
    val hairline = LgSpacing.hairline()
    val motionEnabled = rememberDecorativeMotionEnabled()
    val slideStartPx = with(LocalDensity.current) { 16.dp.toPx() }
    val seenMsgIds = remember { mutableSetOf<Long>() }

    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    fun submit() {
        val trimmed = inputText.trim()
        if (trimmed.isNotEmpty()) {
            onSend(trimmed.take(WatchRoomProtocol.MAX_CHAT_LENGTH))
            inputText = ""
        }
    }

    Column(
        modifier = modifier
            .width(276.dp)
            .fillMaxHeight()
            .background(colors.bgElevated.copy(alpha = 0.92f))
            .imePadding()
            .padding(horizontal = LgSpacing.s12, vertical = LgSpacing.s12),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "房间聊天",
                color = colors.label,
                style = LgTheme.type.headline,
            )
            com.liuguang.player.ui.components.lg.LgLiquidGlassIconButton(
                iconRes = R.drawable.ic_close,
                contentDescription = "收起聊天",
                onClick = onClose,
                size = 32.dp,
                iconSize = 16.dp,
                iconTint = colors.label,
                inheritBackdrop = false,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(hairline)
                .background(colors.separator),
        )
        Spacer(modifier = Modifier.height(LgSpacing.s8))

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LgSpacing.s8),
        ) {
            if (messages.isEmpty()) {
                item(key = "empty_chat") {
                    Text(
                        text = "发条消息和大家聊聊吧",
                        color = colors.label2,
                        style = LgTheme.type.caption1,
                        modifier = Modifier.padding(vertical = LgSpacing.s12),
                    )
                }
            } else {
                items(messages, key = { it.id }, contentType = { "chat_msg" }) { msg ->
                    val isNew = remember(msg.id) { seenMsgIds.add(msg.id) }
                    val offsetY = remember(msg.id) { Animatable(if (isNew && motionEnabled) slideStartPx else 0f) }
                    val alpha = remember(msg.id) { Animatable(if (isNew && motionEnabled) 0f else 1f) }
                    LaunchedEffect(msg.id) {
                        if (isNew && motionEnabled) {
                            launch { alpha.animateTo(1f, LgMotion.fadeFast()) }
                            offsetY.animateTo(0f, LgMotion.springStandard())
                        } else {
                            alpha.snapTo(1f)
                            offsetY.snapTo(0f)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                translationY = offsetY.value
                                this.alpha = alpha.value
                            }
                            .clip(LgTheme.shapes.s)
                            .background(colors.bgElevated2)
                            .padding(horizontal = LgSpacing.s8, vertical = LgSpacing.s8),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
                    ) {
                        UserAvatar(
                            userId = msg.fromUserId,
                            displayName = msg.fromName,
                            avatarUrl = msg.avatarUrl,
                            token = token,
                            size = 28.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = msg.fromName,
                                color = colors.tint,
                                style = LgTheme.type.caption2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = msg.text,
                                color = colors.label,
                                style = LgTheme.type.footnote,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(LgSpacing.s8))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(LgSpacing.s8),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { if (it.length <= WatchRoomProtocol.MAX_CHAT_LENGTH) inputText = it },
                placeholder = {
                    Text(
                        text = "说点什么...",
                        color = colors.label3,
                        style = LgTheme.type.footnote,
                    )
                },
                singleLine = true,
                shape = LgTheme.shapes.m,
                textStyle = LgTheme.type.footnote.copy(color = colors.label),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = colors.tint,
                    unfocusedBorderColor = colors.separator,
                    cursorColor = colors.tint,
                ),
                modifier = Modifier.weight(1f),
            )
            com.liuguang.player.ui.components.lg.LgLiquidGlassIconButton(
                onClick = { submit() },
                enabled = inputText.isNotBlank(),
                size = 38.dp,
                fillColor = if (inputText.isNotBlank()) colors.tint.copy(alpha = 0.85f) else colors.fill,
                inheritBackdrop = false,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_send),
                    contentDescription = "发送",
                    tint = colors.label,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
fun WatchPartyMembersDialog(
    roomCode: String?,
    hostUserId: String?,
    youUserId: String?,
    members: List<RoomMember>,
    token: String? = null,
    onDismiss: () -> Unit,
) {
    val colors = LgTheme.colors
    val codeSuffix = if (!roomCode.isNullOrBlank()) " #$roomCode" else ""

    LgBottomSheet(
        visible = true,
        onDismiss = onDismiss,
        title = "一起看成员 (${members.size})$codeSuffix",
        initialDetent = LgSheetDetent.Half,
    ) {
        if (members.isEmpty()) {
            Text(
                text = "正在同步成员列表...",
                style = LgTheme.type.callout,
                color = colors.label2,
                modifier = Modifier.padding(horizontal = LgSpacing.pageHorizontal, vertical = LgSpacing.s16),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LgSpacing.pageHorizontal),
                verticalArrangement = Arrangement.spacedBy(LgSpacing.s12),
            ) {
                items(members, key = { it.userId }, contentType = { "member" }) { member ->
                    val isHost = member.userId == hostUserId
                    val isYou = member.userId == youUserId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(LgTheme.shapes.s)
                            .background(colors.bgElevated2)
                            .padding(horizontal = LgSpacing.s12, vertical = LgSpacing.s12),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(LgSpacing.s12),
                            modifier = Modifier.weight(1f),
                        ) {
                            UserAvatar(
                                userId = member.userId,
                                displayName = member.name,
                                avatarUrl = member.avatarUrl,
                                token = token,
                                size = 32.dp,
                            )
                            Text(
                                text = if (isYou) "${member.name}（我）" else member.name,
                                style = if (isHost) LgTheme.type.headline else LgTheme.type.body,
                                color = colors.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (isHost) {
                            Spacer(modifier = Modifier.width(LgSpacing.s8))
                            Text(
                                text = "房主",
                                style = LgTheme.type.caption1,
                                color = colors.tint,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HostLeaveConfirmDialog(
    nextHostName: String?,
    onConfirmLeave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val msg = if (!nextHostName.isNullOrBlank()) {
        "你是房主，退出后房主交给 $nextHostName"
    } else {
        "退出后房间解散"
    }
    LgActionSheet(
        visible = true,
        title = "退出一起看",
        message = msg,
        actions = listOf(
            LgActionSheetItem(
                label = "退出房间",
                isDestructive = true,
                onClick = onConfirmLeave,
            ),
        ),
        cancelLabel = "留下",
        onDismiss = onDismiss,
    )
}
