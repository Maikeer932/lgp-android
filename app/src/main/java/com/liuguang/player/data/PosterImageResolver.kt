package com.liuguang.player.data

sealed interface CardImageResult {
    data class Url(val url: String, val imageType: String) : CardImageResult
    data class Placeholder(val isFolder: Boolean) : CardImageResult
}

/**
 * Resolves card artwork without issuing doomed image requests:
 * 1. If item has ImageTags.Primary -> Primary URL (with tag).
 * 2. Else if item has ImageTags.Thumb -> Thumb URL (with tag).
 * 3. Else -> Placeholder (no network request).
 */
object PosterImageResolver {
    /**
     * 0.4.18 将全站离散的封面请求宽度收敛至 4 个固定缓存档位（180 / 360 / 720 / 1440），
     * 大幅提高 Emby 服务端图片缓存命中率并减少实时转码缩放毛刺。
     */
    fun normalizeMaxWidth(maxWidth: Int): Int = when {
        maxWidth <= 180 -> 180
        maxWidth <= 480 -> 360
        maxWidth <= 960 -> 720
        else -> 1440
    }

    fun resolveCardImage(
        baseUrl: String,
        item: EmbyItem,
        maxWidth: Int = 300,
        quality: Int = 85,
        preferThumb: Boolean = false,
    ): CardImageResult {
        val cleanBase = baseUrl.trimEnd('/')
        val bucketWidth = normalizeMaxWidth(maxWidth)
        val primaryTag = item.imageTags.entries
            .firstOrNull { it.key.equals("Primary", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }
        val thumbTag = item.imageTags.entries
            .firstOrNull { it.key.equals("Thumb", ignoreCase = true) }
            ?.value
            ?.takeIf { it.isNotBlank() }

        if (preferThumb) {
            if (thumbTag != null) {
                return CardImageResult.Url(
                    url = "$cleanBase/Items/${item.id}/Images/Thumb?maxWidth=$bucketWidth&quality=$quality&tag=$thumbTag",
                    imageType = "Thumb",
                )
            }
            if (primaryTag != null) {
                return CardImageResult.Url(
                    url = "$cleanBase/Items/${item.id}/Images/Primary?maxWidth=$bucketWidth&quality=$quality&tag=$primaryTag",
                    imageType = "Primary",
                )
            }
        } else {
            if (primaryTag != null) {
                return CardImageResult.Url(
                    url = "$cleanBase/Items/${item.id}/Images/Primary?maxWidth=$bucketWidth&quality=$quality&tag=$primaryTag",
                    imageType = "Primary",
                )
            }
            if (thumbTag != null) {
                return CardImageResult.Url(
                    url = "$cleanBase/Items/${item.id}/Images/Thumb?maxWidth=$bucketWidth&quality=$quality&tag=$thumbTag",
                    imageType = "Thumb",
                )
            }
        }

        val isFolderLike = item.isFolder ||
            item.type.equals("Folder", ignoreCase = true) ||
            item.type.equals("CollectionFolder", ignoreCase = true)
        return CardImageResult.Placeholder(isFolder = isFolderLike)
    }

    fun isGenericFolderCard(item: EmbyItem): Boolean {
        if (!item.isFolder) return false
        val t = item.type.trim().lowercase()
        return t != "boxset" && t != "series"
    }
}
