package com.liuguang.player.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 0.2.1.1 横竖版卡片判定策略：
 * 一行/分类中若有效 PrimaryImageAspectRatio >= 1.2 的条目占多数，自动采用横版卡片（200x112dp / 2 列网格），
 * 否则采用竖版海报（100x150dp / 3 列网格）。
 */
object CardLayoutPolicy {
    const val LANDSCAPE_ASPECT_THRESHOLD = 1.2

    fun shouldUseLandscape(items: List<EmbyItem>): Boolean =
        shouldUseLandscapeRatios(items.map { it.primaryImageAspectRatio })

    fun shouldUseLandscapeRatios(ratios: List<Double?>): Boolean {
        val valid = ratios.filterNotNull().filter { it > 0.0 && it.isFinite() }
        if (valid.isEmpty()) return false
        val landscapeCount = valid.count { it >= LANDSCAPE_ASPECT_THRESHOLD }
        return landscapeCount * 2 > valid.size
    }
}

/**
 * 收藏变更事件总线：详情/合集/女优页变更收藏后递增版本号，首页下次展示时按需刷新「我的收藏」行（不轮询）。
 */
object FavoritesRefreshBus {
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    fun notifyChanged() {
        _version.value = _version.value + 1
    }
}

/**
 * 收藏乐观更新与失败回滚辅助器（便于单测与界面复用）。
 */
object FavoriteTogglePolicy {
    suspend fun toggleOptimistically(
        currentFavorite: Boolean,
        applyLocal: (Boolean) -> Unit,
        remoteCall: suspend (Boolean) -> Unit,
        onError: (Throwable) -> Unit,
    ): Boolean {
        val target = !currentFavorite
        applyLocal(target)
        return try {
            remoteCall(target)
            FavoritesRefreshBus.notifyChanged()
            target
        } catch (t: Throwable) {
            applyLocal(currentFavorite)
            onError(t)
            currentFavorite
        }
    }
}
