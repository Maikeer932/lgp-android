package com.liuguang.player.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * LGplayer 0.2.1 语义色表（玻璃质感 + 氛围底）。
 */
@Immutable
data class LgColorPalette(
    val bg: Color,
    val bgElevated: Color,
    val bgElevated2: Color,
    val fill: Color,
    val separator: Color,
    val label: Color,
    val label2: Color,
    val label3: Color,
    val warmLabel: Color,
    val tint: Color,
    val primaryBlue: Color,
    val accentBlue: Color,
    val progressBlue: Color,
    val tintSoft: Color,
    val success: Color,
    val onlineDot: Color,
    val warning: Color,
    val danger: Color,
    val chromeSurface: Color,
    val playerScrim: Color,
    val modalScrim: Color,
    val glassFill: Color,
    val glassFillLight: Color,
    val glassFillGroup: Color,
    val glassFillActive: Color,
    val glassFillButton: Color,
    val glassBorder: Color,
    val glassBorderLight: Color,
    val glassBorderSubtle: Color,
    val glassHighlight: Color,
    val glassHighlightStrong: Color,
    val glassSeparator: Color,
    val glassSheetBg: Color,
    val glassFallbackBase: Color = Color(0xFF1E2230),
    val glassFallbackPrimaryBase: Color = Color(0xFF2C3244),
    val glassFallbackPrimaryPressedBase: Color = Color(0xFF3A4258),
    val glassBorderTopBright: Color = Color.White.copy(alpha = 0.34f),
    val glassBorderMid: Color = Color.White.copy(alpha = 0.14f),
    val glassBorderBottomDark: Color = Color.Black.copy(alpha = 0.24f),
    val detailPlayPillBg: Color = Color(0xFFEDEDEF),
    val detailPlayPillProgressBg: Color = Color(0xFFD3D5DA),
    val detailPlayPillPressedBg: Color = Color(0xFFE0E0E5),
    val detailPlayPillContent: Color = Color(0xFF18181B),
    val ratingStarCoral: Color = Color(0xFFFF5A52),
    val ratingBadgeBg: Color = Color(0xFFF5C518),
    val ratingBadgeContent: Color = Color(0xFF050508),
    val detailDarkMatteBg: Color = Color(0xFF111215),
    val glassPrismCyan: Color = Color(0xFF78B9FF),
    val glassPrismPink: Color = Color(0xFFFF8CD2),
    val bluRayFoilStart: Color = Color(0xFFFDE68A),
    val bluRayFoilMid: Color = Color(0xFFFEF9C3),
    val bluRayFoilEnd: Color = Color(0xFFFCD34D),
    val bluRayBackTop: Color = Color(0xFF13151D),
    val bluRayBackBottom: Color = Color(0xFF090A0F),
    val favoritePink: Color = Color(0xFFFF5C8A),
    val otherServerAvatar: Color = Color(0xFF3A5A40),
    val galleryAvatar: Color = Color(0xFF2C3244),
    val detailHeroBg: Color = Color(0xFF26303E),
    val detailHeroScrimEnd: Color = Color(0xFF141A24),
    val detailPosterPlaceholder: Color = Color(0xFF343F50),
    val detailOverviewText: Color = Color(0xFFC7C7CC),
    val detailMetaValueText: Color = Color(0xFFE4E4E7),
    val detailDivider: Color = Color(0xFF26262B),
    val navScrimCool: Color = Color(0xFF0A0D15),
    val navScrimWarm: Color = Color(0xFF0F0B07),
    val liuguangStart: Color,
    val liuguangMid: Color,
    val liuguangEnd: Color,
) {
    val liuguangColors: List<Color>
        get() = listOf(liuguangStart, liuguangMid, liuguangEnd)

    fun liuguangBrush(): Brush = Brush.linearGradient(liuguangColors)
}

val LgDarkColors = LgColorPalette(
    bg = Color(0xFF0B0B0D),
    bgElevated = Color(0xFF161618),
    bgElevated2 = Color(0xFF26262B),
    fill = Color.White.copy(alpha = 0.08f),
    separator = Color.White.copy(alpha = 0.09f),
    label = Color(0xFFF4F4F5),
    label2 = Color(0xFFA1A1AA),
    label3 = Color(0xFF8B8B94),
    warmLabel = Color(0xFFF7F4F0),
    tint = Color.White.copy(alpha = 0.88f),
    primaryBlue = Color.White.copy(alpha = 0.22f),
    accentBlue = Color.White.copy(alpha = 0.88f),
    progressBlue = Color.White.copy(alpha = 0.85f),
    tintSoft = Color.White.copy(alpha = 0.16f),
    success = Color(0xFF30D158),
    onlineDot = Color(0xFF3DD6A8),
    warning = Color(0xFFFFD60A),
    danger = Color(0xFFFF453A),
    chromeSurface = Color.White.copy(alpha = 0.10f),
    playerScrim = Color.Black.copy(alpha = 0.55f),
    modalScrim = Color.Black.copy(alpha = 0.55f),
    glassFill = Color.White.copy(alpha = 0.08f),
    glassFillLight = Color.White.copy(alpha = 0.10f),
    glassFillGroup = Color.White.copy(alpha = 0.07f),
    glassFillActive = Color.White.copy(alpha = 0.16f),
    glassFillButton = Color.White.copy(alpha = 0.12f),
    glassBorder = Color.White.copy(alpha = 0.14f),
    glassBorderLight = Color.White.copy(alpha = 0.18f),
    glassBorderSubtle = Color.White.copy(alpha = 0.12f),
    glassHighlight = Color.White.copy(alpha = 0.18f),
    glassHighlightStrong = Color.White.copy(alpha = 0.25f),
    glassSeparator = Color.White.copy(alpha = 0.09f),
    glassSheetBg = Color(0xFF262C3C).copy(alpha = 0.62f),
    liuguangStart = Color(0xFF5B8CFF),
    liuguangMid = Color(0xFFA86BFF),
    liuguangEnd = Color(0xFFFF8FB1),
)

object LgColors {
    val Dark: LgColorPalette = LgDarkColors

    /** 卡片 / 演员 / 海报墙柔和暗色占位调色板 */
    val placeholderTones: List<Color> = listOf(
        Color(0xFF2B3441),
        Color(0xFF3A2F2C),
        Color(0xFF3D2C33),
        Color(0xFF2D3A33),
        Color(0xFF3A3042),
        Color(0xFF2A3B3D),
        Color(0xFF2F3A48),
        Color(0xFF41382B),
        Color(0xFF33323B),
        Color(0xFF2E3340),
    )

    val defaultCardPlaceholder: Color = Color(0xFF33323B)
    val defaultHeroPlaceholder: Color = Color(0xFF2F3A48)
    val defaultStillPlaceholder: Color = Color(0xFF2B3441)
    val defaultArtPlaceholder: Color = Color(0xFF283240)
    val sheetHandleColor: Color = Color(0xFF48484F)
    val seriesHeroScrimEnd: Color = Color(0xFF221A2C)
    val serverBadgeNeutral: Color = Color(0xFF333338)
    val toneSlate: Color = Color(0xFF2B3441)
    val toneUmber: Color = Color(0xFF3A2F2C)
    val tonePlum: Color = Color(0xFF3D2C33)
    val tonePine: Color = Color(0xFF2D3A33)
    val toneIris: Color = Color(0xFF3A3042)
    val toneTeal: Color = Color(0xFF2A3B3D)
    val toneNavy: Color = Color(0xFF2F3A48)
    val toneBronze: Color = Color(0xFF41382B)
    val toneCharcoal: Color = Color(0xFF33323B)
    val toneSteel: Color = Color(0xFF2E3340)

    /** 氛围背景预设色板 */
    val ambientHomeTop: Color = Color(0xFF263B59)
    val ambientHomeMid: Color = Color(0xFF152031)
    val ambientHomeEnd: Color = Color(0xFF0B0E16)
    val ambientHomeGlowA: Color = Color(0xFF3B6CF6)
    val ambientHomeGlowB: Color = Color(0xFF7B61FF)

    val ambientDetailTop: Color = Color(0xFF2A3D58)
    val ambientDetailMid: Color = Color(0xFF172234)
    val ambientDetailEnd: Color = Color(0xFF0C1018)
    val ambientDetailGlowA: Color = Color(0xFF4F7FFF)
    val ambientDetailGlowB: Color = Color(0xFF304B7A)

    val ambientSettingsTop: Color = Color(0xFF3C2B1E)
    val ambientSettingsMid: Color = Color(0xFF221912)
    val ambientSettingsEnd: Color = Color(0xFF0E0B09)
    val ambientSettingsGlowA: Color = Color(0xFFD08952)
    val ambientSettingsGlowB: Color = Color(0xFF7A4E2D)

    val ambientSeriesTop: Color = Color(0xFF2E2744)
    val ambientSeriesMid: Color = Color(0xFF1A1629)
    val ambientSeriesEnd: Color = Color(0xFF0C0B12)
    val ambientSeriesGlowA: Color = Color(0xFF8B6BFF)
    val ambientSeriesGlowB: Color = Color(0xFF496BFF)

    val ambientDarkBase: Color = Color(0xFF0B0B0D)
    val ambientPhotoTintTop: Color = Color(0xFF090B10)
    val ambientPhotoTintMid: Color = Color(0xFF0B0D12)
    val ambientPhotoTintBottom: Color = Color(0xFF0A0B0F)
}

val LocalLgColors = staticCompositionLocalOf { LgDarkColors }
