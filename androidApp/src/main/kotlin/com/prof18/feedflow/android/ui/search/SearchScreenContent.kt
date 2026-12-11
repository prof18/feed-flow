package com.prof18.feedflow.android.ui.search

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.ui.home.components.list.FeedItemContainer
import com.prof18.feedflow.android.ui.home.components.list.FeedItemView
import com.prof18.feedflow.android.ui.home.components.list.FeedListItem
import com.prof18.feedflow.android.ui.home.components.list.FeedListMaxContentWidth
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.ConditionalAnimatedVisibility
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.LocalReduceMotion
import com.prof18.feedflow.android.ui.utils.revealItemConditionally
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedItemDisplaySettings
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedItemUrlTitle
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.SearchFilter
import com.prof18.feedflow.core.model.SearchState
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.i18n.FeedFlowStrings
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed

private val SearchGridContentPadding = Spacing.regular
private val SearchCardGridMinCellWidth = (FeedListMaxContentWidth - Spacing.regular) / 2
private val SearchBigImageGridMinCellWidth = SearchCardGridMinCellWidth -
    Spacing.xlarge -
    Spacing.medium -
    Spacing.regular

@Composable
fun SearchScreenContent(
    searchState: SearchState,
    searchQuery: String,
    searchFilter: SearchFilter,
    currentFeedFilter: FeedFilter?,
    feedFontSizes: FeedFontSizes,
    shareMenuLabel: String,
    shareCommentsMenuLabel: String,
    updateSearchQuery: (String) -> Unit,
    onSearchFilterSelected: (SearchFilter) -> Unit,
    navigateBack: () -> Unit,
    onFeedItemClick: (FeedItemUrlInfo) -> Unit,
    onBookmarkClick: (FeedItemId, Boolean) -> Unit,
    onReadStatusClick: (FeedItemId, Boolean) -> Unit,
    onMarkAllAboveAsRead: (String) -> Unit,
    onMarkAllBelowAsRead: (String) -> Unit,
    onCommentClick: (FeedItemUrlInfo) -> Unit,
    onShareClick: (FeedItemUrlTitle) -> Unit,
    onOpenFeedSettings: (com.prof18.feedflow.core.model.FeedSource) -> Unit,
    onOpenFeedWebsite: (String) -> Unit,
    swipeActions: SwipeActions,
    onOpenInBrowser: (FeedItemUrlInfo) -> Unit,
    modifier: Modifier = Modifier,
    isGridLayoutEnabled: Boolean = true,
    feedItemDisplaySettings: FeedItemDisplaySettings = FeedItemDisplaySettings(),
    snackbarHost: @Composable () -> Unit = {
    },
    isSearchInFlight: Boolean = false,
    revealArticleId: String? = null,
    onArticleRevealed: () -> Unit = {},
) {
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    var textFieldValue by remember { mutableStateOf(TextFieldValue(searchQuery, TextRange(searchQuery.length))) }

    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        // Sometimes is crashing because the focusRequester is done too ealy
        delay(100.milliseconds)
        focusRequester.requestFocus()
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = snackbarHost,
    ) { padding ->
        val layoutDir = LocalLayoutDirection.current
        Column(
            modifier = Modifier
                .padding(top = padding.calculateTopPadding())
                .padding(start = padding.calculateLeftPadding(layoutDir))
                .padding(end = padding.calculateRightPadding(layoutDir)),
        ) {
            SearchBar(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(Spacing.regular),
                searchQuery = textFieldValue,
                onSearchQueryChange = {
                    textFieldValue = it
                    updateSearchQuery(it.text)
                },
                focusRequester = focusRequester,
                clearFocus = {
                    focusManager.clearFocus()
                },
                navigateBack = navigateBack,
            )

            SearchFilterChipsRow(
                selectedFilter = searchFilter,
                currentFeedFilter = currentFeedFilter,
                onFilterSelected = onSearchFilterSelected,
            )

            BoxWithConstraints(
                modifier = Modifier
                    .padding(top = Spacing.regular)
                    .fillMaxSize(),
            ) {
                val itemFeedLayout = when {
                    searchState is SearchState.DataFound -> searchState.feedLayout.normalizeForSearchList()
                    else -> FeedLayout.LIST
                }
                val gridContentPadding = PaddingValues(
                    start = SearchGridContentPadding,
                    end = SearchGridContentPadding,
                    bottom = padding.calculateBottomPadding(),
                )
                val isGridArrangement = searchState is SearchState.DataFound &&
                    searchState.isGridLayoutEnabled &&
                    isGridLayoutEnabled &&
                    itemFeedLayout.supportsSearchGridArrangement() &&
                    maxWidth >= itemFeedLayout.searchGridMinContentWidth()

                RevealSearchResultEffect(
                    revealArticleId = revealArticleId,
                    searchState = searchState,
                    isSearchInFlight = isSearchInFlight,
                    isGridArrangement = isGridArrangement,
                    listState = listState,
                    gridState = gridState,
                    onArticleRevealed = onArticleRevealed,
                )

                if (isGridArrangement && searchState is SearchState.DataFound) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = itemFeedLayout.searchGridMinCellWidth()),
                        contentPadding = gridContentPadding,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.regular),
                        verticalArrangement = Arrangement.spacedBy(Spacing.regular),
                    ) {
                        gridItemsIndexed(searchState.items) { _, item ->
                            SearchFeedItem(
                                item = item,
                                feedFontSizes = feedFontSizes,
                                feedLayout = itemFeedLayout,
                                isGridCell = true,
                                currentFeedFilter = currentFeedFilter,
                                shareCommentsMenuLabel = shareCommentsMenuLabel,
                                shareMenuLabel = shareMenuLabel,
                                onFeedItemClick = onFeedItemClick,
                                onBookmarkClick = onBookmarkClick,
                                onReadStatusClick = onReadStatusClick,
                                onCommentClick = onCommentClick,
                                onOpenFeedSettings = onOpenFeedSettings,
                                onOpenFeedWebsite = onOpenFeedWebsite,
                                onShareClick = onShareClick,
                                onMarkAllAboveAsRead = onMarkAllAboveAsRead,
                                onMarkAllBelowAsRead = onMarkAllBelowAsRead,
                                feedItemDisplaySettings = feedItemDisplaySettings,
                            )
                        }
                    }
                } else {
                    LazyColumn(state = listState) {
                        when (searchState) {
                            is SearchState.EmptyState -> {
                                // The state stays empty while a typed query is still debouncing.
                                if (searchQuery.isBlank()) {
                                    item {
                                        SearchEmptyHint()
                                    }
                                }
                            }

                            is SearchState.NoDataFound -> {
                                item {
                                    NoDataFoundView(searchState)
                                }
                            }

                            is SearchState.DataFound -> {
                                itemsIndexed(searchState.items) { _, item ->
                                    FeedListItem(
                                        item = item,
                                        feedFontSize = feedFontSizes,
                                        feedLayout = itemFeedLayout,
                                        currentFeedFilter = currentFeedFilter ?: FeedFilter.Timeline,
                                        shareCommentsMenuLabel = shareCommentsMenuLabel,
                                        shareMenuLabel = shareMenuLabel,
                                        swipeActions = swipeActions,
                                        onFeedItemClick = onFeedItemClick,
                                        onOpenInBrowser = onOpenInBrowser,
                                        onBookmarkClick = onBookmarkClick,
                                        onReadStatusClick = onReadStatusClick,
                                        onCommentClick = onCommentClick,
                                        onOpenFeedSettings = onOpenFeedSettings,
                                        onOpenFeedWebsite = onOpenFeedWebsite,
                                        onShareClick = onShareClick,
                                        onMarkAllAboveAsRead = onMarkAllAboveAsRead,
                                        onMarkAllBelowAsRead = onMarkAllBelowAsRead,
                                        feedItemDisplaySettings = feedItemDisplaySettings,
                                    )
                                }
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(padding.calculateBottomPadding()))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchFeedItem(
    item: com.prof18.feedflow.core.model.FeedItem,
    feedFontSizes: FeedFontSizes,
    feedLayout: FeedLayout,
    currentFeedFilter: FeedFilter?,
    shareCommentsMenuLabel: String,
    shareMenuLabel: String,
    onFeedItemClick: (FeedItemUrlInfo) -> Unit,
    onBookmarkClick: (FeedItemId, Boolean) -> Unit,
    onReadStatusClick: (FeedItemId, Boolean) -> Unit,
    onCommentClick: (FeedItemUrlInfo) -> Unit,
    onOpenFeedSettings: (com.prof18.feedflow.core.model.FeedSource) -> Unit,
    onOpenFeedWebsite: (String) -> Unit,
    onShareClick: (FeedItemUrlTitle) -> Unit,
    onMarkAllAboveAsRead: (String) -> Unit,
    onMarkAllBelowAsRead: (String) -> Unit,
    feedItemDisplaySettings: FeedItemDisplaySettings,
    isGridCell: Boolean = false,
) {
    FeedItemContainer(
        feedLayout = feedLayout,
        isGridCell = isGridCell,
    ) {
        FeedItemView(
            feedItem = item,
            feedFontSize = feedFontSizes,
            shareCommentsMenuLabel = shareCommentsMenuLabel,
            shareMenuLabel = shareMenuLabel,
            onFeedItemClick = onFeedItemClick,
            onBookmarkClick = onBookmarkClick,
            onReadStatusClick = onReadStatusClick,
            onCommentClick = onCommentClick,
            onOpenFeedSettings = onOpenFeedSettings,
            onOpenFeedWebsite = onOpenFeedWebsite,
            feedLayout = feedLayout,
            currentFeedFilter = currentFeedFilter ?: FeedFilter.Timeline,
            onShareClick = onShareClick,
            onMarkAllAboveAsRead = onMarkAllAboveAsRead,
            onMarkAllBelowAsRead = onMarkAllBelowAsRead,
            feedItemDisplaySettings = feedItemDisplaySettings,
        )
    }
}

private fun FeedLayout.normalizeForSearchList(): FeedLayout =
    if (this == FeedLayout.GRID) FeedLayout.BIG_IMAGE else this

private fun FeedLayout.supportsSearchGridArrangement(): Boolean =
    this == FeedLayout.CARD || this == FeedLayout.BIG_IMAGE

private fun FeedLayout.searchGridMinCellWidth(): Dp = when (this) {
    FeedLayout.BIG_IMAGE -> SearchBigImageGridMinCellWidth
    else -> SearchCardGridMinCellWidth
}

private fun FeedLayout.searchGridMinContentWidth(): Dp =
    searchGridMinCellWidth() * 2 + Spacing.regular

@Composable
private fun SearchEmptyHint() {
    val strings = LocalFeedFlowStrings.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.xlarge)
            .padding(horizontal = Spacing.regular),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Text(
            text = strings.searchEmptyTitle,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            text = strings.searchEmptySubtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun NoDataFoundView(
    state: SearchState.NoDataFound,
) {
    Text(
        modifier = Modifier
            .padding(horizontal = Spacing.regular),
        text = LocalFeedFlowStrings.current.searchNoData(state.searchQuery),
    )
}

@Composable
private fun SearchBar(
    searchQuery: TextFieldValue,
    focusRequester: FocusRequester,
    onSearchQueryChange: (TextFieldValue) -> Unit,
    clearFocus: () -> Unit,
    modifier: Modifier = Modifier,
    navigateBack: () -> Unit,
) {
    OutlinedTextField(
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
            focusedContainerColor = MaterialTheme.colorScheme.surface,
        ),
        placeholder = {
            Text(LocalFeedFlowStrings.current.searchPlaceholder)
        },
        leadingIcon = {
            IconButton(
                onClick = {
                    clearFocus()
                    navigateBack()
                },
                modifier = Modifier
                    .testTag(SearchE2eIds.BACK_BUTTON)
                    .minimumInteractiveComponentSize(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = null,
                )
            }
        },
        modifier = modifier
            .testTag(SearchE2eIds.SEARCH_FIELD)
            .focusRequester(focusRequester)
            .fillMaxWidth(),
        value = searchQuery,
        singleLine = true,
        keyboardActions = KeyboardActions(
            onSearch = {
                clearFocus()
            },
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Search,
        ),
        onValueChange = onSearchQueryChange,
        trailingIcon = {
            ConditionalAnimatedVisibility(
                visible = searchQuery.text.isNotBlank(),
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                IconButton(
                    modifier = Modifier.testTag(SearchE2eIds.CLEAR_BUTTON),
                    onClick = { onSearchQueryChange(TextFieldValue("")) },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Clear,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        },
    )
}

@Composable
private fun SearchFilterChipsRow(
    selectedFilter: SearchFilter,
    currentFeedFilter: FeedFilter?,
    onFilterSelected: (SearchFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    val currentFeedLabel = remember(currentFeedFilter, strings) {
        currentFeedFilter?.getLabel(strings)
    }
    val filters = remember(currentFeedLabel) {
        buildList {
            if (currentFeedLabel != null) {
                add(SearchFilter.CurrentFeed)
            }
            add(SearchFilter.All)
            add(SearchFilter.Unread)
            add(SearchFilter.Read)
            add(SearchFilter.Bookmarks)
        }
    }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = Spacing.regular),
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        items(
            items = filters,
            key = { it.name },
        ) { filter ->
            SearchFilterChip(
                label = filter.getLabel(strings, currentFeedLabel),
                isSelected = filter == selectedFilter,
                onClick = { onFilterSelected(filter) },
                modifier = Modifier.testTag(SearchE2eIds.filter(filter)),
            )
        }
    }
}

@Composable
private fun SearchFilterChip(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = isSelected,
        onClick = onClick,
        label = { Text(text = label) },
        modifier = modifier,
        leadingIcon = if (isSelected) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}

private fun SearchFilter.getLabel(strings: FeedFlowStrings, currentFeedLabel: String?): String {
    return when (this) {
        SearchFilter.CurrentFeed -> currentFeedLabel ?: strings.searchFilterAll
        SearchFilter.All -> strings.searchFilterAll
        SearchFilter.Unread -> strings.searchFilterUnread
        SearchFilter.Read -> strings.searchFilterRead
        SearchFilter.Bookmarks -> strings.searchFilterBookmarks
    }
}

private fun FeedFilter.getLabel(strings: FeedFlowStrings): String {
    return when (this) {
        is FeedFilter.Category -> feedCategory.title
        is FeedFilter.Source -> feedSource.title
        FeedFilter.Uncategorized -> strings.noCategory
        FeedFilter.Timeline -> strings.searchFilterAll
        FeedFilter.Read -> strings.searchFilterRead
        FeedFilter.Bookmarks -> strings.searchFilterBookmarks
    }
}

@Composable
private fun RevealSearchResultEffect(
    revealArticleId: String?,
    searchState: SearchState,
    isSearchInFlight: Boolean,
    isGridArrangement: Boolean,
    listState: LazyListState,
    gridState: LazyGridState,
    onArticleRevealed: () -> Unit,
) {
    val reduceMotionEnabled = LocalReduceMotion.current
    val latestOnArticleRevealed by rememberUpdatedState(onArticleRevealed)
    LaunchedEffect(revealArticleId, isGridArrangement, searchState, isSearchInFlight) {
        val articleId = revealArticleId ?: return@LaunchedEffect
        // While a search is running, or none has produced results yet, the request waits.
        if (isSearchInFlight || searchState is SearchState.EmptyState) return@LaunchedEffect
        val index = (searchState as? SearchState.DataFound)?.items?.indexOfFirst { it.id == articleId } ?: -1
        if (index >= 0) {
            if (isGridArrangement) {
                gridState.revealItemConditionally(index, reduceMotionEnabled)
            } else {
                listState.revealItemConditionally(index, reduceMotionEnabled)
            }
        }
        latestOnArticleRevealed()
    }
}
