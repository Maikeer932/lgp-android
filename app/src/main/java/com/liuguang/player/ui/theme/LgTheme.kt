package com.liuguang.player.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

private fun LgColorPalette.toMaterialDarkColorScheme() = darkColorScheme(
    primary = tint,
    onPrimary = label,
    primaryContainer = tintSoft,
    onPrimaryContainer = tint,
    secondary = tint,
    onSecondary = label,
    background = bg,
    onBackground = label,
    surface = bgElevated,
    onSurface = label,
    surfaceVariant = bgElevated2,
    onSurfaceVariant = label2,
    outline = separator,
    outlineVariant = fill,
    error = danger,
    onError = label,
)

private fun LgTypography.toMaterialTypography() = Typography(
    displaySmall = largeTitle,
    headlineLarge = title1,
    headlineMedium = title2,
    headlineSmall = title3,
    titleMedium = headline,
    bodyLarge = body,
    bodyMedium = callout,
    bodySmall = subhead,
    labelLarge = headline,
    labelMedium = footnote,
    labelSmall = caption2,
)

private fun LgShapeTokens.toMaterialShapes() = Shapes(
    extraSmall = xs,
    small = s,
    medium = m,
    large = l,
    extraLarge = l,
)

/**
 * 流光播放器 0.2.0 主题容器。
 * 映射 LgColors / LgType / LgShapes 至 MaterialTheme；暂不替换现有 LiuguangTheme。
 */
@Composable
fun LgTheme(
    colors: LgColorPalette = LgColors.Dark,
    typography: LgTypography = LgType,
    shapes: LgShapeTokens = LgShapes.Default,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(
        LocalLgColors provides colors,
        LocalLgTypography provides typography,
        LocalLgShapes provides shapes,
    ) {
        MaterialTheme(
            colorScheme = colors.toMaterialDarkColorScheme(),
            typography = typography.toMaterialTypography(),
            shapes = shapes.toMaterialShapes(),
            content = content,
        )
    }
}

object LgTheme {
    val colors: LgColorPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalLgColors.current

    val type: LgTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalLgTypography.current

    val shapes: LgShapeTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalLgShapes.current
}
