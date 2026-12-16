package com.liuguang.player.ui.components.lg

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.liuguang.player.ui.theme.LgMotion
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.rememberDecorativeMotionEnabled
import com.liuguang.player.ui.theme.tabularNums
import kotlinx.coroutines.launch
import kotlin.math.abs

@Immutable
data class LgAvatarModel(
    val id: String,
    val displayName: String,
    val imageUrl: String? = null,
)

/**
 * 圆形头像组件（DESIGN.md §3 / §9）。
 * 无图片或加载失败时使用语义色池中的确定性底色 + 首字占位。
 */
@Composable
fun LgAvatar(
    model: LgAvatarModel,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    borderColor: Color? = null,
) {
    val colors = LgTheme.colors
    val palette = listOf(
        colors.tint,
        colors.liuguangMid,
        colors.liuguangEnd,
        colors.success,
        colors.bgElevated2,
    )
    val fallbackBg = remember(model.id, palette) {
        palette[abs(model.id.hashCode()) % palette.size]
    }
    val initial = remember(model.displayName) {
        model.displayName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    }
    var imageFailed by remember(model.imageUrl) { mutableStateOf(false) }

    val borderMod = if (borderColor != null) {
        Modifier.border(width = 1.5.dp, color = borderColor, shape = LgTheme.shapes.full)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(LgTheme.shapes.full)
            .background(fallbackBg)
            .then(borderMod),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = LgTheme.type.footnote,
            color = colors.label,
            maxLines = 1,
        )
        if (!model.imageUrl.isNullOrBlank() && !imageFailed) {
            AsyncImage(
                model = model.imageUrl,
                contentDescription = model.displayName,
                contentScale = ContentScale.Crop,
                onError = { imageFailed = true },
                modifier = Modifier
                    .size(size)
                    .clip(LgTheme.shapes.full),
            )
        }
    }
}

/**
 * 头像堆叠组件（DESIGN.md §9）。
 * - 超过 [maxVisible]（默认 3）个时显示 `+N` 徽章（等宽数字）；
 * - 新成员进入时从右侧滑入（仅对新头像做 graphicsLayer.translationX / alpha，不引起列表重排）。
 */
@Composable
fun LgAvatarStack(
    members: List<LgAvatarModel>,
    modifier: Modifier = Modifier,
    maxVisible: Int = 3,
    avatarSize: Dp = 28.dp,
    overlap: Dp = 8.dp,
) {
    if (members.isEmpty()) return

    val colors = LgTheme.colors
    val safeMax = maxVisible.coerceAtLeast(1)
    val visibleMembers = members.take(safeMax)
    val overflowCount = (members.size - visibleMembers.size).coerceAtLeast(0)
    val motionEnabled = rememberDecorativeMotionEnabled()
    val slideInPx = with(LocalDensity.current) { 18.dp.toPx() }
    val seenIds = remember { mutableSetOf<String>() }

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(-overlap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        visibleMembers.forEach { member ->
            val isNew = remember(member.id) { seenIds.add(member.id) }
            val offsetX = remember(member.id) { Animatable(if (isNew && motionEnabled) slideInPx else 0f) }
            val alpha = remember(member.id) { Animatable(if (isNew && motionEnabled) 0f else 1f) }

            LaunchedEffect(member.id) {
                if (isNew && motionEnabled) {
                    launch { alpha.animateTo(1f, LgMotion.fadeFast()) }
                    offsetX.animateTo(0f, LgMotion.springStandard())
                } else {
                    alpha.snapTo(1f)
                    offsetX.snapTo(0f)
                }
            }

            LgAvatar(
                model = member,
                size = avatarSize,
                borderColor = colors.bg,
                modifier = Modifier.graphicsLayer {
                    translationX = offsetX.value
                    this.alpha = alpha.value
                },
            )
        }

        if (overflowCount > 0) {
            Box(
                modifier = Modifier
                    .size(avatarSize)
                    .clip(LgTheme.shapes.full)
                    .background(colors.bgElevated2)
                    .border(width = 1.5.dp, color = colors.bg, shape = LgTheme.shapes.full),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+$overflowCount",
                    style = LgTheme.type.caption2.tabularNums(),
                    color = colors.label,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun LgAvatarPreview() {
    LgTheme {
        Row(
            modifier = Modifier
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.s16),
            horizontalArrangement = Arrangement.spacedBy(LgSpacing.s16),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LgAvatar(model = LgAvatarModel("u1", "流光"))
            LgAvatarStack(
                members = listOf(
                    LgAvatarModel("u1", "阿明"),
                    LgAvatarModel("u2", "小红"),
                    LgAvatarModel("u3", "星河"),
                    LgAvatarModel("u4", "青鸟"),
                    LgAvatarModel("u5", "晚风"),
                ),
            )
        }
    }
}
