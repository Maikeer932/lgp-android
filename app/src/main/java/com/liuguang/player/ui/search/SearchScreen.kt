package com.liuguang.player.ui.search
import com.liuguang.player.ui.theme.LgType
import com.liuguang.player.ui.theme.LgColors

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.liuguang.player.R
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.SearchHint
import com.liuguang.player.data.SessionStore
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.NetworkErrorView
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgEmptyState
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.theme.tabularNums
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private const val RECENT_SEARCH_PREFS = "lg_recent_searches"
private const val KEY_RECENT_LIST = "items"
private const val MAX_RECENT_SEARCHES = 10

/**
 * 搜索防抖与同词去重策略（可单测）。
 */
object SearchQueryPolicy {
    const val DEBOUNCE_MS = 400L

    fun shouldExecute(rawQuery: String, lastExecutedQuery: String?): Boolean {
        val clean = rawQuery.trim()
        if (clean.isEmpty()) return false
        return clean != lastExecutedQuery?.trim()
    }

    fun recordRecent(existing: List<String>, term: String): List<String> {
        val clean = term.trim()
        if (clean.isEmpty()) return existing
        return (listOf(clean) + existing.filterNot { it == clean }).take(MAX_RECENT_SEARCHES)
    }
}

data class SearchResultCardUi(
    val id: String,
    val title: String,
    val year: String = "",
    val imageUrl: String? = null,
    val placeholderColor: Color = LgColors.toneCharcoal,
    val rawHint: SearchHint? = null,
    val serverId: String? = null,
)

data class SearchServerGroupUi(
    val serverId: String,
    val serverName: String,
    val isActive: Boolean = false,
    val cards: List<SearchResultCardUi> = emptyList(),
)

@Composable
fun SearchScreen(
    apiClient: EmbyApiClient,
    sessionStore: SessionStore? = null,
    onBack: () -> Unit,
    onOpenHint: (SearchHint) -> Unit,
    onOpenHintFromServer: ((serverId: String, hint: SearchHint) -> Unit)? = null,
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences(RECENT_SEARCH_PREFS, Context.MODE_PRIVATE) }

    var query by remember { mutableStateOf("") }
    var lastExecutedQuery by remember { mutableStateOf<String?>(null) }
    var searchTriggerKey by remember { mutableIntStateOf(0) }
    var serverGroups by remember { mutableStateOf<List<SearchServerGroupUi>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var recentSearches by remember {
        mutableStateOf(
            prefs.getString(KEY_RECENT_LIST, "")
                .orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(MAX_RECENT_SEARCHES),
        )
    }

    fun persistRecent(list: List<String>) {
        recentSearches = list
        prefs.edit().putString(KEY_RECENT_LIST, list.joinToString("\n")).apply()
    }

    suspend fun runSearch(term: String) {
        if (!SearchQueryPolicy.shouldExecute(term, lastExecutedQuery)) return
        val clean = term.trim()
        lastExecutedQuery = clean
        loading = true
        errorMsg = null
        try {
            val allServers = sessionStore?.getServers()?.filter { it.hasValidSession }.orEmpty()
            val activeId = sessionStore?.getActiveServer()?.id ?: apiClient.activeServerId()
            if (allServers.size > 1) {
                // 0.4.5 全局多服并发搜索：当前服排第一，其余已登录 Emby 服并行拉取，按服务器分组展示
                val ordered = allServers.sortedByDescending { it.id == activeId }
                val grouped = coroutineScope {
                    ordered.map { srv ->
                        async {
                            val hints = apiClient.searchHintsForServer(srv, clean, limit = 24)
                            val cards = hints.map { hint ->
                                SearchResultCardUi(
                                    id = "${srv.id}_${hint.resolvedId}",
                                    title = hint.name,
                                    year = hint.productionYear?.toString().orEmpty(),
                                    imageUrl = apiClient.imageUrlForServer(srv, hint.resolvedId, maxWidth = 300, quality = 80),
                                    rawHint = hint,
                                    serverId = srv.id,
                                )
                            }
                            SearchServerGroupUi(
                                serverId = srv.id,
                                serverName = srv.displayName,
                                isActive = srv.id == activeId,
                                cards = cards,
                            )
                        }
                    }.awaitAll().filter { it.cards.isNotEmpty() }
                }
                serverGroups = grouped
            } else {
                val found = apiClient.searchHints(clean, limit = 40)
                val singleSrv = allServers.firstOrNull()
                val cards = found.map { hint ->
                    SearchResultCardUi(
                        id = hint.resolvedId,
                        title = hint.name,
                        year = hint.productionYear?.toString().orEmpty(),
                        imageUrl = hint.primaryImageTag?.takeIf { it.isNotBlank() }?.let { tag ->
                            apiClient.imageUrl(hint.resolvedId, maxWidth = 360, quality = 80, tag = tag)
                        },
                        rawHint = hint,
                        serverId = singleSrv?.id ?: activeId,
                    )
                }
                serverGroups = if (cards.isNotEmpty()) {
                    listOf(
                        SearchServerGroupUi(
                            serverId = singleSrv?.id ?: activeId,
                            serverName = singleSrv?.displayName.orEmpty(),
                            isActive = true,
                            cards = cards,
                        ),
                    )
                } else {
                    emptyList()
                }
            }
            persistRecent(SearchQueryPolicy.recordRecent(recentSearches, clean))
        } catch (_: Exception) {
            errorMsg = "搜索失败，点击重试"
        } finally {
            loading = false
        }
    }

    // 400ms 防抖 + 支持按键盘搜索键/重试立即触发
    LaunchedEffect(query, searchTriggerKey) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            serverGroups = emptyList()
            errorMsg = null
            lastExecutedQuery = null
            return@LaunchedEffect
        }
        if (searchTriggerKey == 0) {
            delay(SearchQueryPolicy.DEBOUNCE_MS)
        }
        runSearch(clean)
    }

    val flatCards = remember(serverGroups) { serverGroups.flatMap { it.cards } }
    val showServerHeaders = remember(sessionStore, serverGroups) {
        (sessionStore?.getServers()?.count { it.hasValidSession } ?: 0) > 1 || serverGroups.size > 1
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        SearchScreenContent(
            query = query,
            recentSearches = recentSearches,
            results = flatCards,
            serverGroups = if (showServerHeaders) serverGroups else emptyList(),
            loading = loading,
            errorMsg = errorMsg,
            autoFocus = true,
            onBack = onBack,
            onQueryChange = { query = it },
            onClearQuery = { query = "" },
            onSelectRecent = { term -> query = term },
            onClearRecent = { persistRecent(emptyList()) },
            onClickResult = { card ->
                val hint = card.rawHint ?: return@SearchScreenContent
                val sid = card.serverId
                if (onOpenHintFromServer != null && !sid.isNullOrBlank()) {
                    onOpenHintFromServer(sid, hint)
                } else {
                    onOpenHint(hint)
                }
            },
            onRetry = {
                lastExecutedQuery = null
                searchTriggerKey++
            },
            onSubmitSearch = {
                lastExecutedQuery = null
                searchTriggerKey++
            },
        )
    }
}

/**
 * 0.2.1.1 玻璃搜索页（大标题“搜索”、22dp 玻璃搜索框、自动聚焦、清除钮、本地最近搜索、多服分组网格结果）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreenContent(
    query: String,
    recentSearches: List<String> = emptyList(),
    results: List<SearchResultCardUi> = emptyList(),
    serverGroups: List<SearchServerGroupUi> = emptyList(),
    loading: Boolean = false,
    errorMsg: String? = null,
    useLandscape: Boolean = false,
    autoFocus: Boolean = false,
    onBack: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    onClearQuery: () -> Unit = {},
    onSelectRecent: (String) -> Unit = {},
    onClearRecent: () -> Unit = {},
    onClickResult: (SearchResultCardUi) -> Unit = {},
    onRetry: () -> Unit = {},
    onSubmitSearch: () -> Unit = {},
) {
    val colors = LgTheme.colors
    val backdrop = LocalLgBackdrop.current
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    if (autoFocus) {
        LaunchedEffect(Unit) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // 顶栏：返回 + 大标题「搜索」
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LgGlassCircleButton(
                iconRes = R.drawable.ic_lg_back,
                contentDescription = "返回",
                onClick = onBack,
                size = 36.dp,
                iconSize = 20.dp,
            )
            Text(
                text = "搜索",
                fontSize = LgType.displaySmall.fontSize,
                lineHeight = LgType.displaySmall.lineHeight,
                fontWeight = FontWeight.Bold,
                color = colors.label,
            )
        }

        // 玻璃搜索框（圆角 22dp）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .height(44.dp)
                .lgGlassSurface(
                    shape = RoundedCornerShape(22.dp),
                    fillColor = colors.glassFill,
                    borderColor = colors.glassBorder,
                    topHighlightColor = Color.White.copy(alpha = 0.16f),
                    backdrop = backdrop,
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_lg_search),
                contentDescription = null,
                tint = colors.label3,
                modifier = Modifier.size(18.dp),
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "搜索影片、演员、番号",
                        fontSize = LgType.subhead.fontSize,
                        lineHeight = LgType.subhead.lineHeight,
                        color = colors.label3,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = colors.label,
                        fontSize = LgType.subhead.fontSize,
                        lineHeight = LgType.subhead.lineHeight,
                    ),
                    cursorBrush = SolidColor(colors.accentBlue),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            keyboardController?.hide()
                            onSubmitSearch()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                )
            }
            if (query.isNotEmpty()) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "清除",
                    tint = colors.label2,
                    modifier = Modifier
                        .size(18.dp)
                        .lgLiquidGlassButton(
                            onClick = onClearQuery,
                            shape = RoundedCornerShape(9.dp),
                            inheritBackdrop = false,
                            style = com.liuguang.player.ui.components.lg.LgLiquidGlassStyle.Transparent,
                        ),
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                query.isBlank() -> {
                    if (recentSearches.isNotEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "最近搜索",
                                    fontSize = LgType.headline.fontSize,
                                    lineHeight = LgType.headline.lineHeight,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.label,
                                )
                                Text(
                                    text = "清空",
                                    fontSize = LgType.cardTitle.fontSize,
                                    color = colors.accentBlue,
                                    modifier = Modifier
                                        .lgLiquidGlassButton(
                                            onClick = onClearRecent,
                                            shape = androidx.compose.foundation.shape.CircleShape,
                                            inheritBackdrop = false,
                                        )
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                recentSearches.forEach { term ->
                                    Box(
                                        modifier = Modifier
                                            .lgLiquidGlassButton(
                                                onClick = { onSelectRecent(term) },
                                                shape = RoundedCornerShape(16.dp),
                                                fillColor = colors.glassFill,
                                                inheritBackdrop = false,
                                            )
                                            .padding(horizontal = 12.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = term,
                                            fontSize = LgType.cardTitle.fontSize,
                                            color = colors.label,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                loading && results.isEmpty() -> LoadingView()
                errorMsg != null && results.isEmpty() -> NetworkErrorView(message = errorMsg, onRetry = onRetry)
                results.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    LgEmptyState(title = "未找到相关内容", description = "")
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Fixed(if (useLandscape) 2 else 3),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (serverGroups.isNotEmpty()) {
                        serverGroups.forEachIndexed { groupIdx, group ->
                            item(
                                key = "srv_header_${group.serverId}",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (groupIdx == 0) 0.dp else 10.dp, bottom = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = group.serverName,
                                            style = LgTheme.type.headline.copy(fontWeight = FontWeight.Bold),
                                            color = colors.label,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (group.isActive) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color.White.copy(alpha = 0.12f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = "当前",
                                                    style = LgTheme.type.caption2,
                                                    color = colors.label2,
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${group.cards.size} 项",
                                        style = LgTheme.type.caption1.tabularNums(),
                                        color = colors.label3,
                                    )
                                }
                            }
                            items(group.cards, key = { it.id }) { card ->
                                SearchResultGridCard(
                                    card = card,
                                    useLandscape = useLandscape,
                                    onClick = { onClickResult(card) },
                                )
                            }
                        }
                    } else {
                        items(results, key = { it.id }) { card ->
                            SearchResultGridCard(
                                card = card,
                                useLandscape = useLandscape,
                                onClick = { onClickResult(card) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchResultGridCard(
    card: SearchResultCardUi,
    useLandscape: Boolean,
    onClick: () -> Unit,
) {
    val colors = LgTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(if (useLandscape) 16f / 9f else 2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(card.placeholderColor),
        ) {
            if (!card.imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = card.imageUrl,
                    contentDescription = card.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = card.title,
            fontSize = LgType.footnote.fontSize,
            lineHeight = LgType.footnote.lineHeight,
            fontWeight = FontWeight.Medium,
            color = colors.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (card.year.isNotBlank()) {
            Text(
                text = card.year,
                fontSize = LgType.caption1.fontSize,
                lineHeight = LgType.caption1.lineHeight,
                color = colors.label3,
                style = LgTheme.type.caption1.tabularNums(),
            )
        }
    }
}
