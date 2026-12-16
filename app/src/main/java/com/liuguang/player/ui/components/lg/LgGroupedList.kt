package com.liuguang.player.ui.components.lg
import com.liuguang.player.ui.theme.LgType

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.liuguang.player.R
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme

/**
 * 0.2.1 玻璃分组列表容器（Settings.dc.html / ServerSheet.dc.html）：
 * 圆角 24dp、白 7% 填、1dp 白 12% 描边、顶部白 14% 内高光。
 */
@Composable
fun LgGroupedSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    footer: String? = null,
    warmTint: Boolean = false,
    cornerRadius: androidx.compose.ui.unit.Dp = 24.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LgTheme.colors
    val headerColor = if (warmTint) colors.warmLabel.copy(alpha = 0.60f) else colors.label2
    Column(modifier = modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank()) {
            Text(
                text = header,
                fontSize = LgType.footnote.fontSize,
                lineHeight = LgType.footnote.lineHeight,
                fontWeight = FontWeight.Medium,
                color = headerColor,
                modifier = Modifier.padding(
                    start = LgSpacing.s16,
                    end = LgSpacing.s16,
                    bottom = LgSpacing.s8,
                ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .lgGlassSurface(
                    shape = RoundedCornerShape(cornerRadius),
                    fillColor = colors.glassFillGroup,
                    borderColor = colors.glassBorderSubtle,
                    topHighlightColor = Color.White.copy(alpha = 0.14f),
                    backdrop = null,
                ),
            content = content,
        )
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                style = LgTheme.type.footnote,
                color = headerColor,
                modifier = Modifier.padding(
                    start = LgSpacing.s16,
                    end = LgSpacing.s16,
                    top = LgSpacing.s8,
                ),
            )
        }
    }
}

sealed interface LgRowTrailing {
    data object None : LgRowTrailing
    data class Chevron(
        val value: String? = null,
        val showOnlineDot: Boolean = false,
    ) : LgRowTrailing
    data class Value(val text: String, val color: Color? = null) : LgRowTrailing
    data class Toggle(
        val checked: Boolean,
        val onCheckedChange: (Boolean) -> Unit,
        val enabled: Boolean = true,
    ) : LgRowTrailing
}

/**
 * 0.2.1 玻璃分组列表行（Settings.dc.html）：
 * 最小行高 52dp，左侧 22dp 线条图标，行间 1dp 白 9% 分割线从文字起点开始。
 */
@Composable
fun LgGroupedRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes leadingIconRes: Int? = null,
    leadingIconTint: Color? = null,
    titleColor: Color? = null,
    warmTint: Boolean = false,
    trailing: LgRowTrailing = LgRowTrailing.None,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
) {
    val colors = LgTheme.colors
    val primaryTextColor = titleColor ?: if (warmTint) colors.warmLabel else colors.label
    val secondaryTextColor = if (warmTint) colors.warmLabel.copy(alpha = 0.62f) else colors.label2
    val chevronTint = if (warmTint) colors.warmLabel.copy(alpha = 0.50f) else colors.label3
    val dividerStartPadding = if (leadingIconRes != null) 50.dp else 14.dp

    val rowModifier = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }

    Column(modifier = rowModifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIconRes != null) {
                Box(
                    modifier = Modifier.size(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(id = leadingIconRes),
                        contentDescription = null,
                        tint = leadingIconTint ?: primaryTextColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    fontSize = LgType.headline.fontSize,
                    lineHeight = LgType.headline.lineHeight,
                    fontWeight = FontWeight.Medium,
                    color = primaryTextColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = LgTheme.type.footnote,
                        color = secondaryTextColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            when (trailing) {
                LgRowTrailing.None -> Unit
                is LgRowTrailing.Value -> {
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = trailing.text,
                        style = LgTheme.type.callout.copy(fontFeatureSettings = "tnum"),
                        color = trailing.color ?: secondaryTextColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                is LgRowTrailing.Chevron -> {
                    Spacer(modifier = Modifier.width(10.dp))
                    if (trailing.showOnlineDot) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(colors.onlineDot.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(colors.onlineDot),
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (!trailing.value.isNullOrBlank()) {
                        Text(
                            text = trailing.value,
                            style = LgTheme.type.callout.copy(fontFeatureSettings = "tnum"),
                            color = secondaryTextColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Icon(
                        painter = painterResource(id = R.drawable.ic_lg_chevron_right),
                        contentDescription = null,
                        tint = chevronTint,
                        modifier = Modifier.size(16.dp),
                    )
                }
                is LgRowTrailing.Toggle -> {
                    Spacer(modifier = Modifier.width(12.dp))
                    LgSwitch(
                        checked = trailing.checked,
                        onCheckedChange = trailing.onCheckedChange,
                        enabled = trailing.enabled,
                    )
                }
            }
        }

        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = dividerStartPadding, end = 14.dp)
                    .height(1.dp)
                    .background(colors.glassSeparator),
            )
        }
    }
}

@Composable
internal fun LgGroupedListPreview() {
    LgTheme {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(LgTheme.colors.bg)
                .padding(LgSpacing.pageHorizontal),
        ) {
            LgGroupedSection(header = "播放设置", footer = "开启后会自动匹配线路") {
                LgGroupedRow(
                    title = "线路选择",
                    trailing = LgRowTrailing.Chevron(value = "默认主线"),
                    onClick = {},
                )
                LgGroupedRow(
                    title = "硬件解码",
                    subtitle = "降低发热与耗电",
                    trailing = LgRowTrailing.Toggle(checked = true, onCheckedChange = {}),
                )
                LgGroupedRow(
                    title = "当前版本",
                    trailing = LgRowTrailing.Value("0.2.0"),
                    showDivider = false,
                )
            }
        }
    }
}
