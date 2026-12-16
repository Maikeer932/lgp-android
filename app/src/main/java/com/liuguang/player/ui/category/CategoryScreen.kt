package com.liuguang.player.ui.category

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.liuguang.player.R
import com.liuguang.player.data.CardImageResult
import com.liuguang.player.data.CardLayoutPolicy
import com.liuguang.player.data.CategoryListMode
import com.liuguang.player.data.CategorySortOption
import com.liuguang.player.data.EmbyApiClient
import com.liuguang.player.data.EmbyItem
import com.liuguang.player.data.FavoriteTogglePolicy
import com.liuguang.player.data.PosterImageResolver
import com.liuguang.player.data.SessionStore
import com.liuguang.player.ui.components.LoadingView
import com.liuguang.player.ui.components.MediaPosterCard
import com.liuguang.player.ui.components.NetworkErrorView
import com.liuguang.player.ui.components.lg.lgLiquidGlassButton
import com.liuguang.player.ui.components.lg.LgAmbientBackdrop
import com.liuguang.player.ui.components.lg.LgAmbientPreset
import com.liuguang.player.ui.components.lg.LgBannerTone
import com.liuguang.player.ui.components.lg.LgGlassCircleButton
import com.liuguang.player.ui.components.lg.LgLiuguangRefreshIndicator
import com.liuguang.player.ui.components.lg.LgTextButton
import com.liuguang.player.ui.components.lg.LocalLgBackdrop
import com.liuguang.player.ui.components.lg.LocalLgBannerState
import com.liuguang.player.ui.components.lg.lgGlassSurface
import com.liuguang.player.ui.theme.LgSpacing
import com.liuguang.player.ui.theme.LgTheme
import com.liuguang.player.ui.viewmodel.CategoryViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryScreen(
    viewId: String,
    viewName: String,
    listMode: String = CategoryListMode.MOVIES,
    apiClient: EmbyApiClient,
    sessionStore: SessionStore,
    onBack: () -> Unit,
    onOpenItem: (EmbyItem) -> Unit,
    viewModel: CategoryViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsState()
    val gridState = rememberLazyGridState()
    val serverId = apiClient.activeServerId()
    val isBoxSetsList = listMode == CategoryListMode.BOXSETS
    var userPickedBoxSetSort by remember(serverId, viewId, listMode) { mutableStateOf(false) }
    // 0.4.6 从女优馆(BoxSet)点进女优时，按名称匹配 Emby PersonId，改用 PersonIds 查询全部作品，确保与作品详情页点进数量 100% 一致
    var resolvedPersonId by remember(serverId, viewId, listMode) { mutableStateOf<String?>(null) }

    fun fetchPage(
        startIndex: Int,
        limit: Int,
        sortOption: CategorySortOption = uiState.sortOption,
        sortDescending: Boolean = uiState.sortDescending,
        explicitPersonId: String? = resolvedPersonId,
        explicitUserSort: Boolean = userPickedBoxSetSort,
    ): suspend () -> com.liuguang.player.data.ItemsResponse = {
        val session = sessionStore.getSession() ?: throw IllegalStateException("No session")
        val useServerWorkCountOrder = isBoxSetsList && !explicitUserSort
        val isDefaultOrderOnFolder = listMode == CategoryListMode.FOLDER &&
            sortOption == CategorySortOption.DATE_CREATED && sortDescending
        val effectiveParentId = if (listMode == CategoryListMode.BOXSET_CHILDREN && !explicitPersonId.isNullOrBlank()) {
            explicitPersonId
        } else {
            viewId
        }
        val effectiveListMode = if (listMode == CategoryListMode.BOXSET_CHILDREN && !explicitPersonId.isNullOrBlank()) {
            CategoryListMode.PERSON_MOVIES
        } else {
            listMode
        }
        apiClient.getCategoryItems(
            userId = session.userId,
            parentId = effectiveParentId,
            startIndex = startIndex,
            limit = limit,
            listMode = effectiveListMode,
            sortBy = if (useServerWorkCountOrder || isDefaultOrderOnFolder) null else sortOption.sortBy,
            sortOrder = if (useServerWorkCountOrder || isDefaultOrderOnFolder) null else sortOption.sortOrderParam(sortDescending),
        )
    }

    LaunchedEffect(serverId, viewId, listMode) {
        if (sessionStore.getSession() == null) return@LaunchedEffect
        val matchedPid = if (listMode == CategoryListMode.BOXSET_CHILDREN) {
            apiClient.findPersonByName(viewName)?.id
        } else {
            null
        }
        resolvedPersonId = matchedPid
        val savedOption = if (isBoxSetsList) CategorySortOption.TITLE else sessionStore.getCategorySortOption()
        val savedDesc = if (isBoxSetsList) false else sessionStore.isCategorySortDescending()
        viewModel.ensureLoaded(
            serverId = serverId,
            viewId = if (!matchedPid.isNullOrBlank()) "$viewId::$matchedPid" else viewId,
            listMode = listMode,
            initialSortOption = savedOption,
            initialSortDescending = savedDesc,
            fetcher = { start, limit ->
                fetchPage(
                    start,
                    limit,
                    sortOption = savedOption,
                    sortDescending = savedDesc,
                    explicitPersonId = matchedPid,
                    explicitUserSort = false,
                )()
            },
        )
    }

    val shouldLoadMore by remember {
        derivedStateOf {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            val totalLoaded = gridState.layoutInfo.totalItemsCount
            totalLoaded > 0 && lastVisible >= totalLoaded - 9
        }
    }

    LaunchedEffect(shouldLoadMore, uiState.items.size, uiState.totalCount, uiState.reachedEnd) {
        if (shouldLoadMore && !uiState.reachedEnd && !uiState.loadingMore && uiState.loadMoreError == null) {
            if (sessionStore.getSession() != null) {
                viewModel.loadMore(
                    fetcher = { start, limit -> fetchPage(start, limit)() },
                )
            }
        }
    }

    val colors = LgTheme.colors
    val pullState = rememberPullToRefreshState()

    val scope = rememberCoroutineScope()
    val bannerState = LocalLgBannerState.current
    val isBoxSetPage = listMode == CategoryListMode.BOXSET_CHILDREN
    var isBoxSetFavorite by remember(viewId) { mutableStateOf(false) }

    LaunchedEffect(viewId, isBoxSetPage) {
        if (!isBoxSetPage) return@LaunchedEffect
        val session = sessionStore.getSession() ?: return@LaunchedEffect
        runCatching { apiClient.getItemDetail(session.userId, viewId) }
            .onSuccess { isBoxSetFavorite = it.userData?.isFavorite == true }
    }

    val autoLandscape = remember(uiState.items) { CardLayoutPolicy.shouldUseLandscape(uiState.items) }
    // 0.4.14 支持分类页手动一键切换横版(2列16:9)/竖版(3列2:3)，默认自动按封面比例智能适配
    var manualLandscapeOverride by remember(serverId, viewId, listMode) { mutableStateOf<Boolean?>(null) }
    val useLandscape = manualLandscapeOverride ?: autoLandscape
    val gridColumns = if (useLandscape) 2 else 3

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            CategoryGlassHeader(
                title = viewName,
                onBack = onBack,
                trailing = {
                    if (isBoxSetPage) {
                        LgGlassCircleButton(
                            iconRes = if (isBoxSetFavorite) R.drawable.ic_lg_heart_filled else R.drawable.ic_lg_heart_outline,
                            contentDescription = if (isBoxSetFavorite) "取消收藏" else "收藏",
                            iconTint = if (isBoxSetFavorite) colors.favoritePink else colors.label,
                            onClick = {
                                val session = sessionStore.getSession() ?: return@LgGlassCircleButton
                                scope.launch {
                                    FavoriteTogglePolicy.toggleOptimistically(
                                        currentFavorite = isBoxSetFavorite,
                                        applyLocal = { isBoxSetFavorite = it },
                                        remoteCall = { target -> apiClient.setFavorite(session.userId, viewId, target) },
                                        onError = { bannerState?.show("收藏操作失败，请重试", LgBannerTone.Danger) },
                                    )
                                }
                            },
                            size = 36.dp,
                            iconSize = 20.dp,
                        )
                    }
                },
            )

            // 0.3.4 分类排序栏（女优馆默认按作品数量降序，普通分类默认按加入日期降序）+ 0.4.14 横/竖版一键切换
            CategorySortBar(
                currentOption = uiState.sortOption,
                descending = uiState.sortDescending,
                totalCount = uiState.totalCount,
                useLandscape = useLandscape,
                onToggleLandscape = { manualLandscapeOverride = !useLandscape },
                onSelectSort = { option, nextDescending ->
                    if (sessionStore.getSession() == null) return@CategorySortBar
                    if (isBoxSetsList) {
                        userPickedBoxSetSort = true
                    } else {
                        sessionStore.setCategorySort(option, nextDescending)
                    }
                    scope.launch {
                        runCatching { gridState.scrollToItem(0) }
                    }
                    viewModel.applySort(
                        option = option,
                        descending = nextDescending,
                        fetcher = { start, limit ->
                            fetchPage(
                                start,
                                limit,
                                sortOption = option,
                                sortDescending = nextDescending,
                                explicitUserSort = true,
                            )()
                        },
                    )
                },
            )

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                uiState.initialLoading && uiState.items.isEmpty() -> LoadingView()
                uiState.initialError != null && uiState.items.isEmpty() -> NetworkErrorView(
                    message = uiState.initialError!!,
                    onRetry = {
                        viewModel.refresh(fetcher = { start, limit -> fetchPage(start, limit)() })
                    },
                )
                else -> {
                    PullToRefreshBox(
                        isRefreshing = uiState.isPullRefreshing,
                        onRefresh = {
                            viewModel.refresh(fetcher = { start, limit -> fetchPage(start, limit)() })
                        },
                        state = pullState,
                        indicator = {
                            LgLiuguangRefreshIndicator(
                                pullProgress = pullState.distanceFraction.coerceIn(0f, 1f),
                                isRefreshing = uiState.isPullRefreshing,
                                modifier = Modifier.align(Alignment.TopCenter),
                            )
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(gridColumns),
                            state = gridState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(LgSpacing.cardGap),
                            horizontalArrangement = Arrangement.spacedBy(LgSpacing.cardGap),
                            verticalArrangement = Arrangement.spacedBy(LgSpacing.s16),
                        ) {
                            items(uiState.items, key = { it.id }, contentType = { "poster_card" }) { item ->
                                val itemIsLandscape = (item.primaryImageAspectRatio ?: 0.0) >= CardLayoutPolicy.LANDSCAPE_ASPECT_THRESHOLD
                                val imgRes = apiClient.resolveCardImage(
                                    item,
                                    maxWidth = if (useLandscape || itemIsLandscape) 480 else 320,
                                    preferThumb = useLandscape && !itemIsLandscape,
                                )
                                val imgUrl = (imgRes as? CardImageResult.Url)?.url
                                val isFolder = PosterImageResolver.isGenericFolderCard(item) ||
                                    (imgRes as? CardImageResult.Placeholder)?.isFolder == true
                                MediaPosterCard(
                                    title = item.name,
                                    imageUrl = imgUrl,
                                    cardWidth = null,
                                    imageAspectRatio = if (useLandscape) 16f / 9f else 0.72f,
                                    itemIsLandscape = itemIsLandscape,
                                    isFolder = isFolder,
                                    onClick = { onOpenItem(item) },
                                )
                            }

                            if (uiState.loadingMore) {
                                item(span = { GridItemSpan(gridColumns) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(LgSpacing.s16),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(color = colors.tint)
                                    }
                                }
                            } else if (uiState.loadMoreError != null) {
                                item(span = { GridItemSpan(gridColumns) }) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(LgSpacing.s12),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LgTextButton(
                                            text = uiState.loadMoreError!!,
                                            onClick = {
                                                viewModel.loadMore(
                                                    fetcher = { start, limit -> fetchPage(start, limit)() },
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

data class CategoryPosterCardUi(
    val id: String,
    val title: String,
    val imageUrl: String? = null,
    val isFolder: Boolean = false,
)

@Composable
private fun CategoryGlassHeader(
    title: String,
    onBack: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val colors = LgTheme.colors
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
            text = title,
            style = LgTheme.type.pageTitle,
            color = colors.label,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
private fun CategorySortBar(
    currentOption: CategorySortOption,
    descending: Boolean,
    totalCount: Int,
    useLandscape: Boolean = false,
    onToggleLandscape: () -> Unit = {},
    onSelectSort: (CategorySortOption, Boolean) -> Unit,
) {
    val colors = LgTheme.colors
    var expanded by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Box {
            Row(
                modifier = Modifier
                    .lgLiquidGlassButton(
                        onClick = { expanded = true },
                        shape = CircleShape,
                        fillColor = Color.White.copy(alpha = 0.12f),
                        blurRadius = 16.dp,
                        fallbackFillColor = Color.White.copy(alpha = 0.11f),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // 3-bar sort glyph matching the reference UI
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.5.dp),
                    horizontalAlignment = Alignment.Start,
                ) {
                    Box(
                        modifier = Modifier
                            .width(13.dp)
                            .height(1.7.dp)
                            .clip(CircleShape)
                            .background(colors.label),
                    )
                    Box(
                        modifier = Modifier
                            .width(9.dp)
                            .height(1.7.dp)
                            .clip(CircleShape)
                            .background(colors.label),
                    )
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(1.7.dp)
                            .clip(CircleShape)
                            .background(colors.label),
                    )
                }
                Text(
                    text = currentOption.label,
                    style = LgTheme.type.footnote,
                    color = colors.label,
                    fontWeight = FontWeight.Medium,
                )
                if (currentOption.supportsOrderToggle) {
                    Text(
                        text = if (descending) "↓" else "↑",
                        style = LgTheme.type.footnote,
                        color = colors.label2,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                shape = RoundedCornerShape(18.dp),
                containerColor = Color(0xFF1F2127),
                modifier = Modifier
                    .widthIn(min = 196.dp)
                    .heightIn(max = 460.dp)
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                    .padding(vertical = 4.dp),
            ) {
                CategorySortOption.entries.forEach { option ->
                    val isSelected = option == currentOption
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) Color.White.copy(alpha = 0.12f) else Color.Transparent,
                            )
                            .clickable {
                                expanded = false
                                val nextDesc = if (isSelected && option.supportsOrderToggle) {
                                    !descending
                                } else {
                                    option.defaultDescending
                                }
                                onSelectSort(option, nextDesc)
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = option.label,
                            style = LgTheme.type.body,
                            color = if (isSelected) colors.label else colors.label2,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (isSelected && option.supportsOrderToggle) {
                            Text(
                                text = if (descending) "↓" else "↑",
                                style = LgTheme.type.body,
                                color = colors.label,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (totalCount > 0) {
                Text(
                    text = "共 $totalCount 项",
                    style = LgTheme.type.caption1,
                    color = colors.label3,
                )
            }
            Box(
                modifier = Modifier
                    .lgLiquidGlassButton(
                        onClick = onToggleLandscape,
                        shape = CircleShape,
                        fillColor = Color.White.copy(alpha = 0.08f),
                        inheritBackdrop = false,
                    )
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    text = if (useLandscape) "横版" else "竖版",
                    style = LgTheme.type.caption1.copy(fontWeight = FontWeight.Medium),
                    color = colors.label,
                )
            }
        }
    }
}

/**
 * 纯 UI 列表页内容（供标签/片商/导演列表与截图测试复用，采用玻璃大标题样式 + 氛围底）。
 */
@Composable
fun CategoryGridPreviewContent(
    title: String,
    items: List<CategoryPosterCardUi>,
    useLandscape: Boolean = false,
    onBack: () -> Unit = {},
    onClickItem: (CategoryPosterCardUi) -> Unit = {},
) {
    val gridColumns = if (useLandscape) 2 else 3

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(LgTheme.colors.detailDarkMatteBg),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            CategoryGlassHeader(
                title = title,
                onBack = onBack,
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(gridColumns),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(LgSpacing.cardGap),
                horizontalArrangement = Arrangement.spacedBy(LgSpacing.cardGap),
                verticalArrangement = Arrangement.spacedBy(LgSpacing.s16),
            ) {
                items(items, key = { it.id }) { card ->
                    MediaPosterCard(
                        title = card.title,
                        imageUrl = card.imageUrl,
                        cardWidth = null,
                        imageAspectRatio = if (useLandscape) 16f / 9f else 0.72f,
                        isFolder = card.isFolder,
                        onClick = { onClickItem(card) },
                    )
                }
            }
        }
    }
}
