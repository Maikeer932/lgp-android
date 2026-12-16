package com.liuguang.player.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.liuguang.player.data.ApiException
import com.liuguang.player.data.DetailMemoryCache
import com.liuguang.player.data.CategorySortOption
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.EpisodeNavigation
import com.liuguang.player.data.ItemsResponse
import com.liuguang.player.data.SearchHint
import com.liuguang.player.data.SeriesEpisodesMemoryCache
import com.liuguang.player.player.watchparty.LobbyRoomItem
import com.liuguang.player.player.watchparty.WatchRoomFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CategoryUiState(
    val items: List<EmbyItem> = emptyList(),
    val totalCount: Int = 0,
    val reachedEnd: Boolean = false,
    val initialLoading: Boolean = true,
    val loadingMore: Boolean = false,
    val isPullRefreshing: Boolean = false,
    val initialError: String? = null,
    val loadMoreError: String? = null,
    val hasLoadedOnce: Boolean = false,
    val sortOption: CategorySortOption = CategorySortOption.DATE_CREATED,
    val sortDescending: Boolean = true,
)

/**
 * NavBackStackEntry-scoped ViewModel for Category / BoxSet / Folder lists.
 * Preserves items, sort selection, and pagination state across forward/back navigation with 0 re-fetches and 0 spinners.
 */
class CategoryViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(CategoryUiState())
    val uiState: StateFlow<CategoryUiState> = _uiState.asStateFlow()

    private var boundKey: String = ""

    fun ensureLoaded(
        serverId: String,
        viewId: String,
        listMode: String,
        initialSortOption: CategorySortOption = CategorySortOption.DATE_CREATED,
        initialSortDescending: Boolean = initialSortOption.defaultDescending,
        scope: CoroutineScope = viewModelScope,
        fetcher: suspend (startIndex: Int, limit: Int) -> ItemsResponse,
    ) {
        val key = "$serverId::$viewId::$listMode"
        if (boundKey == key && _uiState.value.hasLoadedOnce) {
            // If user changed global sort in another category and returned, sync it
            val cur = _uiState.value
            if (cur.sortOption == initialSortOption && cur.sortDescending == initialSortDescending) {
                return
            }
            _uiState.value = cur.copy(
                sortOption = initialSortOption,
                sortDescending = initialSortDescending,
            )
            loadPageZero(isPullRefresh = false, clearExisting = true, scope = scope, fetcher = fetcher)
            return
        }
        boundKey = key
        _uiState.value = _uiState.value.copy(
            sortOption = initialSortOption,
            sortDescending = initialSortDescending,
        )
        loadPageZero(isPullRefresh = false, clearExisting = false, scope = scope, fetcher = fetcher)
    }

    fun applySort(
        option: CategorySortOption,
        descending: Boolean,
        scope: CoroutineScope = viewModelScope,
        fetcher: suspend (startIndex: Int, limit: Int) -> ItemsResponse,
    ) {
        _uiState.value = _uiState.value.copy(
            sortOption = option,
            sortDescending = descending,
        )
        loadPageZero(isPullRefresh = false, clearExisting = true, scope = scope, fetcher = fetcher)
    }

    fun refresh(
        scope: CoroutineScope = viewModelScope,
        fetcher: suspend (startIndex: Int, limit: Int) -> ItemsResponse,
    ) {
        loadPageZero(isPullRefresh = true, clearExisting = false, scope = scope, fetcher = fetcher)
    }

    private fun loadPageZero(
        isPullRefresh: Boolean,
        clearExisting: Boolean = false,
        scope: CoroutineScope,
        fetcher: suspend (startIndex: Int, limit: Int) -> ItemsResponse,
    ) {
        val cur = _uiState.value
        _uiState.value = cur.copy(
            items = if (clearExisting) emptyList() else cur.items,
            initialLoading = !isPullRefresh && (clearExisting || cur.items.isEmpty()),
            isPullRefreshing = isPullRefresh,
            initialError = null,
            loadMoreError = null,
            reachedEnd = false,
        )
        scope.launch {
            try {
                val resp = fetcher(0, PAGE_SIZE)
                val total = resp.totalRecordCount
                val end = resp.items.size < PAGE_SIZE || (total > 0 && resp.items.size >= total)
                val latest = _uiState.value
                _uiState.value = latest.copy(
                    items = resp.items,
                    totalCount = total,
                    reachedEnd = end,
                    initialLoading = false,
                    loadingMore = false,
                    isPullRefreshing = false,
                    initialError = null,
                    loadMoreError = null,
                    hasLoadedOnce = true,
                )
            } catch (_: Exception) {
                val latest = _uiState.value
                _uiState.value = latest.copy(
                    initialLoading = false,
                    isPullRefreshing = false,
                    initialError = if (latest.items.isEmpty()) "网络异常，点击重试" else null,
                )
            }
        }
    }

    fun loadMore(
        scope: CoroutineScope = viewModelScope,
        fetcher: suspend (startIndex: Int, limit: Int) -> ItemsResponse,
    ) {
        val cur = _uiState.value
        if (cur.loadingMore || cur.initialLoading || cur.reachedEnd) return
        if (cur.totalCount > 0 && cur.items.size >= cur.totalCount) {
            _uiState.value = cur.copy(reachedEnd = true)
            return
        }
        _uiState.value = cur.copy(loadingMore = true, loadMoreError = null)
        scope.launch {
            try {
                val startIndex = _uiState.value.items.size
                val resp = fetcher(startIndex, PAGE_SIZE)
                val prev = _uiState.value
                val nextTotal = if (resp.totalRecordCount > 0) resp.totalRecordCount else prev.totalCount
                val existingIds = prev.items.mapTo(HashSet()) { it.id }
                val added = resp.items.filter { existingIds.add(it.id) }
                val merged = prev.items + added
                val end = resp.items.size < PAGE_SIZE || added.isEmpty() || (nextTotal > 0 && merged.size >= nextTotal)
                _uiState.value = prev.copy(
                    items = merged,
                    totalCount = nextTotal,
                    reachedEnd = end,
                    loadingMore = false,
                    loadMoreError = null,
                )
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(
                    loadingMore = false,
                    loadMoreError = "网络异常，点击重试",
                )
            }
        }
    }

    companion object {
        const val PAGE_SIZE = 50
    }
}

data class SeriesUiState(
    val seriesItem: EmbyItem? = null,
    val episodes: List<EmbyItem> = emptyList(),
    val loading: Boolean = true,
    val isPullRefreshing: Boolean = false,
    val errorMsg: String? = null,
    val hasLoadedOnce: Boolean = false,
)

/**
 * NavBackStackEntry-scoped ViewModel for SeriesScreen.
 */
class SeriesViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(SeriesUiState())
    val uiState: StateFlow<SeriesUiState> = _uiState.asStateFlow()

    private var boundKey: String = ""

    fun ensureLoaded(
        serverId: String,
        seriesId: String,
        detailMemoryCache: DetailMemoryCache,
        seriesEpisodesMemoryCache: SeriesEpisodesMemoryCache,
        scope: CoroutineScope = viewModelScope,
        fetchDetail: suspend () -> EmbyItem,
        fetchEpisodes: suspend () -> List<EmbyItem>,
    ) {
        val key = "$serverId::$seriesId"
        if (boundKey == key && _uiState.value.hasLoadedOnce) {
            return
        }
        boundKey = key
        val cachedDetail = detailMemoryCache.get(seriesId, serverId)
        val cachedEps = seriesEpisodesMemoryCache.get(seriesId, serverId).orEmpty()
        _uiState.value = _uiState.value.copy(
            seriesItem = cachedDetail ?: _uiState.value.seriesItem,
            episodes = cachedEps.ifEmpty { _uiState.value.episodes },
            loading = cachedDetail == null && cachedEps.isEmpty(),
        )
        loadInternal(
            serverId = serverId,
            seriesId = seriesId,
            isPullRefresh = false,
            detailMemoryCache = detailMemoryCache,
            seriesEpisodesMemoryCache = seriesEpisodesMemoryCache,
            scope = scope,
            fetchDetail = fetchDetail,
            fetchEpisodes = fetchEpisodes,
        )
    }

    fun refresh(
        serverId: String,
        seriesId: String,
        detailMemoryCache: DetailMemoryCache,
        seriesEpisodesMemoryCache: SeriesEpisodesMemoryCache,
        scope: CoroutineScope = viewModelScope,
        fetchDetail: suspend () -> EmbyItem,
        fetchEpisodes: suspend () -> List<EmbyItem>,
    ) {
        loadInternal(
            serverId = serverId,
            seriesId = seriesId,
            isPullRefresh = true,
            detailMemoryCache = detailMemoryCache,
            seriesEpisodesMemoryCache = seriesEpisodesMemoryCache,
            scope = scope,
            fetchDetail = fetchDetail,
            fetchEpisodes = fetchEpisodes,
        )
    }

    private fun loadInternal(
        serverId: String,
        seriesId: String,
        isPullRefresh: Boolean,
        detailMemoryCache: DetailMemoryCache,
        seriesEpisodesMemoryCache: SeriesEpisodesMemoryCache,
        scope: CoroutineScope,
        fetchDetail: suspend () -> EmbyItem,
        fetchEpisodes: suspend () -> List<EmbyItem>,
    ) {
        _uiState.value = _uiState.value.copy(
            isPullRefreshing = isPullRefresh,
            errorMsg = null,
        )
        scope.launch {
            try {
                coroutineScope {
                    val detailDef = async { runCatching { fetchDetail() } }
                    val episodesDef = async { fetchEpisodes() }
                    val detail = detailDef.await().getOrNull()
                    if (detail != null) {
                        detailMemoryCache.put(detail, serverId)
                    }
                    val sorted = EpisodeNavigation.sortEpisodes(episodesDef.await())
                    seriesEpisodesMemoryCache.put(seriesId, sorted, serverId)
                    _uiState.value = _uiState.value.copy(
                        seriesItem = detail ?: _uiState.value.seriesItem,
                        episodes = sorted,
                        loading = false,
                        isPullRefreshing = false,
                        errorMsg = null,
                        hasLoadedOnce = true,
                    )
                }
            } catch (_: Exception) {
                val cur = _uiState.value
                _uiState.value = cur.copy(
                    loading = false,
                    isPullRefreshing = false,
                    errorMsg = if (cur.episodes.isEmpty()) "网络异常，点击重试" else null,
                )
            }
        }
    }
}

data class SearchUiState(
    val query: String = "",
    val results: List<SearchHint> = emptyList(),
    val loading: Boolean = false,
    val hasSearched: Boolean = false,
    val errorMsg: String? = null,
)

/**
 * NavBackStackEntry-scoped ViewModel for SearchScreen.
 */
class SearchViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    fun updateQuery(newQuery: String) {
        _uiState.value = _uiState.value.copy(query = newQuery)
    }

    fun search(
        scope: CoroutineScope = viewModelScope,
        fetcher: suspend (term: String) -> List<SearchHint>,
    ) {
        val term = _uiState.value.query.trim()
        if (term.isEmpty()) return
        _uiState.value = _uiState.value.copy(
            loading = true,
            errorMsg = null,
            hasSearched = true,
        )
        scope.launch {
            try {
                val hints = fetcher(term)
                _uiState.value = _uiState.value.copy(
                    results = hints,
                    loading = false,
                    errorMsg = null,
                )
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(
                    loading = false,
                    errorMsg = "网络异常，点击重试",
                )
            }
        }
    }
}

data class RoomsUiState(
    val rooms: List<LobbyRoomItem> = emptyList(),
    val itemsById: Map<String, EmbyItem> = emptyMap(),
    val initialLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMsg: String? = null,
    val accessDeniedMsg: String? = null,
    val hasLoadedOnce: Boolean = false,
)

/**
 * NavBackStackEntry-scoped ViewModel for RoomsScreen.
 */
class RoomsViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(RoomsUiState())
    val uiState: StateFlow<RoomsUiState> = _uiState.asStateFlow()

    suspend fun fetchLobby(
        showSpinner: Boolean,
        fetchRooms: suspend () -> List<LobbyRoomItem>,
        fetchMissingItems: suspend (List<String>) -> List<EmbyItem>,
        onAuthExpired: () -> Unit,
    ): Boolean {
        if (showSpinner) {
            _uiState.value = _uiState.value.copy(isRefreshing = true)
        }
        try {
            val fetched = WatchRoomFormatter.preserveServerOrder(fetchRooms())
            val prevMap = _uiState.value.itemsById
            val missingIds = fetched.map { it.itemId }.distinct().filter { it !in prevMap }
            val mergedMap = if (missingIds.isNotEmpty()) {
                val details = runCatching { fetchMissingItems(missingIds) }.getOrDefault(emptyList())
                if (details.isNotEmpty()) prevMap + details.associateBy { it.id } else prevMap
            } else {
                prevMap
            }
            _uiState.value = _uiState.value.copy(
                rooms = fetched,
                itemsById = mergedMap,
                initialLoading = false,
                isRefreshing = false,
                errorMsg = null,
                accessDeniedMsg = null,
                hasLoadedOnce = true,
            )
            return true
        } catch (e: ApiException) {
            if (e.statusCode == 401) {
                _uiState.value = _uiState.value.copy(initialLoading = false, isRefreshing = false)
                onAuthExpired()
                return false
            }
            if (e.statusCode == 403 || e.statusCode == 426) {
                _uiState.value = _uiState.value.copy(
                    rooms = emptyList(),
                    initialLoading = false,
                    isRefreshing = false,
                    errorMsg = null,
                    accessDeniedMsg = e.serverMessage.ifBlank { "暂时无法使用一起看" },
                    hasLoadedOnce = true,
                )
                return false
            }
            val cur = _uiState.value
            _uiState.value = cur.copy(
                initialLoading = false,
                isRefreshing = false,
                errorMsg = if (cur.rooms.isEmpty()) e.serverMessage.ifBlank { "获取房间列表失败，点击重试" } else null,
            )
            return true
        } catch (_: Exception) {
            val cur = _uiState.value
            _uiState.value = cur.copy(
                initialLoading = false,
                isRefreshing = false,
                errorMsg = if (cur.rooms.isEmpty()) "网络异常，点击重试" else null,
            )
            return true
        }
    }
}
