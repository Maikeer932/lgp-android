package com.liuguang.player.ui.components.lg

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.liuguang.player.ui.theme.LgTheme

/**
 * 0.2.1.4 统一液态玻璃弹窗（替代所有 Material AlertDialog）。
 */
@Composable
fun LgGlassDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String? = null,
    onDismissButton: (() -> Unit)? = null,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(LgTheme.colors.modalScrim)
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            LgGlassDialogCard(
                title = title,
                confirmText = confirmText,
                onConfirm = onConfirm,
                dismissText = dismissText,
                onDismissButton = onDismissButton ?: onDismissRequest,
                confirmEnabled = confirmEnabled,
                destructive = destructive,
                content = content,
            )
        }
    }
}

@Composable
fun LgGlassDialogCard(
    title: String,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String? = null,
    onDismissButton: () -> Unit = {},
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = LgTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .lgGlassSurface(
                shape = RoundedCornerShape(24.dp),
                fillColor = colors.glassSheetBg,
                borderColor = Color.White.copy(alpha = 0.18f),
                topHighlightColor = Color.White.copy(alpha = 0.22f),
                blurRadius = 28.dp,
                backdrop = null,
                fallbackFillColor = LgGlassFallbackSheetFill,
                api31BackdropColor = LgGlassApi31SheetBackdrop,
            )
            .padding(20.dp),
    ) {
        Text(
            text = title,
            style = LgTheme.type.title3,
            color = colors.label,
        )
        Spacer(modifier = Modifier.height(12.dp))
        content()
        Spacer(modifier = Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!dismissText.isNullOrBlank()) {
                LgSecondaryButton(
                    text = dismissText,
                    onClick = onDismissButton,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
            }
            if (destructive) {
                LgSecondaryButton(
                    text = confirmText,
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
            } else {
                LgPrimaryButton(
                    text = confirmText,
                    onClick = onConfirm,
                    enabled = confirmEnabled,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
