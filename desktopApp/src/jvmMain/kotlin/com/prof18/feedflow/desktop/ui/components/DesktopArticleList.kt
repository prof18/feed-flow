package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedFontSizes
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemDisplaySettings
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedItemUrlTitle
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.core.model.VisibleFeedItem
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.LocalReduceMotion
import com.prof18.feedflow.desktop.ui.LocalSurfaceKeyFallback
import com.prof18.feedflow.desktop.ui.revealItem
import com.prof18.feedflow.shared.presentation.model.NextFeedDisplayState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text
import androidx.compose.foundation.lazy.staggeredgrid.items as gridItems

@OptIn(ExperimentalFoundationApi::class)
@Suppress("LongMethod")
@Composable
internal fun DesktopArticleList(
    feedItems: ImmutableList<FeedItem>,
    nextFeedState: NextFeedDisplayState,
    feedFontSize: FeedFontSizes,
    feedLayout: FeedLayout,
    currentFeedFilter: FeedFilter,
    shareMenuLabel: String,
    shareCommentsMenuLabel: String,
    swipeActions: SwipeActions,
    onVisibleFeedItemsChanged: (List<VisibleFeedItem>) -> Unit,
    requestMoreItems: () -> Unit,
    onFeedItemClick: (FeedItemUrlInfo) -> Unit,
    onOpenInBrowser: (FeedItemUrlInfo) -> Unit,
    onBookmarkClick: (FeedItemId, Boolean) -> Unit,
    onReadStatusClick: (FeedItemId, Boolean) -> Unit,
    onCommentClick: (FeedItemUrlInfo) -> Unit,
    markAllAsRead: () -> Unit,
    onShareClick: (FeedItemUrlTitle) -> Unit,
    onOpenFeedSettings: (com.prof18.feedflow.core.model.FeedSource) -> Unit,
    onOpenFeedWebsite: (String) -> Unit,
    onNavigateNext: () -> Unit,
    modifier: Modifier = Modifier,
    onGridArrangementChanged: (Boolean) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    gridState: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentPadding: PaddingValues = PaddingValues(),
    showNextFeedButton: Boolean = false,
    isGridLayoutEnabled: Boolean = true,
    isGridLayoutAllowed: Boolean = true,
    onMarkAllAboveAsRead: (String) -> Unit = {},
    onMarkAllBelowAsRead: (String) -> Unit = {},
    feedItemDisplaySettings: FeedItemDisplaySettings = FeedItemDisplaySettings(),
    showFooter: Boolean = true,
    selectedArticleId: String? = null,
    markAllAsReadEnabled: Boolean = true,
    revealArticleId: String? = null,
    onArticleRevealed: () -> Unit = {},
    focusArticleId: String? = null,
    onArticleFocused: () -> Unit = {},
    onKeyboardArticleSelected: ((FeedItemUrlInfo) -> Unit)? = null,
) {
    val ids = remember(feedItems) { feedItems.map { it.id }.toImmutableList() }
    val normalizedLayout = if (feedLayout == FeedLayout.GRID) FeedLayout.BIG_IMAGE else feedLayout
    val latestItems by rememberUpdatedState(feedItems)
    val latestVisibility by rememberUpdatedState(onVisibleFeedItemsChanged)
    val latestRequestMore by rememberUpdatedState(requestMoreItems)
    val latestIds by rememberUpdatedState(ids)
    val focusRequesters = remember { mutableMapOf<String, FocusRequester>() }
    var focusedId by remember { mutableStateOf<String?>(null) }
    val pendingOpen = remember { PendingKeyboardOpen() }
    val focusTracking = remember { ArticleFocusTracking() }
    val latestGridChanged by rememberUpdatedState(onGridArrangementChanged)

    SideEffect(ids) { focusRequesters.keys.retainAll(ids.toSet()) }

    val listBackground = if (normalizedLayout == FeedLayout.LIST) {
        JewelTheme.globalColors.panelBackground
    } else {
        articleCardContainerColor()
    }
    BoxWithConstraints(modifier = modifier.background(listBackground)) {
        val useGrid = isGridLayoutEnabled && isGridLayoutAllowed &&
            normalizedLayout != FeedLayout.LIST && maxWidth >= GridMinimumWidth
        SideEffect(useGrid) { latestGridChanged(useGrid) }
        RevealArticleEffect(
            revealArticleId = revealArticleId,
            ids = latestIds,
            useGrid = useGrid,
            listState = listState,
            gridState = gridState,
            onArticleRevealed = onArticleRevealed,
        )

        val visibleKeys = { visibleArticleKeys(useGrid, listState, gridState, latestIds) }
        FollowRemovedArticleEffect(
            ids = ids,
            focusedId = focusedId,
            onFocusedIdChange = { focusedId = it },
            focusTracking = focusTracking,
            focusRequesters = focusRequesters,
            visibleKeys = visibleKeys,
        )
        FocusArticleEffect(
            focusArticleId = focusArticleId,
            ids = latestIds,
            fallbackId = focusedId,
            useGrid = useGrid,
            listState = listState,
            gridState = gridState,
            focusRequesters = focusRequesters,
            onFocusTarget = {
                focusedId = it
                focusTracking.gapIndex = null
            },
            onArticleFocused = onArticleFocused,
        )
        SurfaceKeyFallbackEffect(
            visibleKeys = visibleKeys,
            focusedId = focusedId,
            onTarget = { id ->
                focusedId = id
                focusTracking.gapIndex = null
                pendingOpen.id = id
                focusRequesters[id]?.requestFocus()
            },
        )
        LaunchedEffect(listState, gridState, useGrid, currentFeedFilter) {
            snapshotFlow { visibleArticles(latestIds, visibleKeys()) }
                .distinctUntilChanged()
                .collect { latestVisibility(it) }
        }
        LaunchedEffect(listState, gridState, useGrid, currentFeedFilter) {
            snapshotFlow { articlePageRequest(latestIds, visibleKeys()) }
                .distinctUntilChanged()
                .collect { if (it != null) latestRequestMore() }
        }

        var keyScroll by remember { mutableStateOf<Job?>(null) }
        val bringIntoViewSpec = remember { KeyboardBringIntoViewSpec { keyScroll?.isActive == true } }
        val keyboardModifier = rememberArticleKeyboardModifier(
            ids = ids,
            focusedId = focusedId,
            onFocusedIdChange = { focusedId = it },
            useGrid = useGrid,
            visibleKeys = visibleKeys,
            keyScroll = keyScroll,
            onKeyScroll = { keyScroll = it },
            pendingOpen = pendingOpen,
            focusTracking = focusTracking,
            onKeyReleased = onKeyboardArticleSelected?.let { select ->
                { id: String ->
                    latestItems.firstOrNull { it.id == id }?.toArticleUrlInfo()?.let { article ->
                        focusTracking.keyboardOpened = article
                        select(article)
                    }
                }
            },
            onOpenArticle = onFeedItemClick,
            requestFocus = { focusRequesters[it]?.requestFocus() },
            listState = listState,
            gridState = gridState,
        )

        @Composable
        fun Article(item: FeedItem) {
            val requester = focusRequesters.getOrPut(item.id) { FocusRequester() }
            ArticleSwipeRow(
                item = item,
                swipeActions = swipeActions,
                enableSwipe = !useGrid,
                onOpenInBrowser = onOpenInBrowser,
                onBookmarkClick = onBookmarkClick,
                onReadStatusClick = onReadStatusClick,
            ) {
                ArticleRow(
                    feedItem = item,
                    feedFontSize = feedFontSize,
                    shareMenuLabel = shareMenuLabel,
                    shareCommentsMenuLabel = shareCommentsMenuLabel,
                    feedLayout = normalizedLayout,
                    currentFeedFilter = currentFeedFilter,
                    feedItemDisplaySettings = feedItemDisplaySettings,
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
                    isGridCell = useGrid,
                    isSelected = item.id == selectedArticleId,
                    modifier = Modifier
                        .focusRequester(requester)
                        .onFocusChanged {
                            focusTracking.rowFocusChanged(item.id, it.isFocused)
                            if (it.isFocused) focusedId = focusTracking.rowFocused(item.id, focusedId)
                        },
                )
            }
        }

        CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoViewSpec) {
            if (useGrid) {
                LazyVerticalStaggeredGrid(
                    modifier = keyboardModifier.fillMaxSize(),
                    columns = StaggeredGridCells.Adaptive(minSize = GridCellWidth),
                    state = gridState,
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        top = contentPadding.calculateTopPadding(),
                        end = 16.dp,
                        bottom = contentPadding.calculateBottomPadding(),
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalItemSpacing = 16.dp,
                ) {
                    // Unkeyed on purpose, like Android: the list keeps its position by index, so it stays at the
                    // top when the filter changes or a refresh prepends newer articles.
                    gridItems(feedItems, contentType = { normalizedLayout }) { Article(it) }
                    if (showFooter) {
                        item(span = StaggeredGridItemSpan.FullLine) {
                            ArticleFooter(
                                currentFeedFilter,
                                showNextFeedButton,
                                nextFeedState,
                                markAllAsRead,
                                onNavigateNext,
                                markAllAsReadEnabled,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = keyboardModifier.fillMaxSize(),
                    state = listState,
                    contentPadding = contentPadding,
                ) {
                    items(feedItems, contentType = { normalizedLayout }) { Article(it) }
                    if (showFooter) {
                        item {
                            ArticleFooter(
                                currentFeedFilter,
                                showNextFeedButton,
                                nextFeedState,
                                markAllAsRead,
                                onNavigateNext,
                                markAllAsReadEnabled,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun visibleArticleKeys(
    useGrid: Boolean,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
    ids: List<String>,
): List<Any> {
    val indexes = if (useGrid) {
        gridState.layoutInfo.visibleItemsInfo.sortedWith(compareBy({ it.offset.y }, { it.offset.x })).map { it.index }
    } else {
        listState.layoutInfo.visibleItemsInfo.sortedBy { it.offset }.map { it.index }
    }
    return indexes.map { index -> ids.getOrNull(index)?.let(::ArticleKey) ?: ArticleFooterKey }
}

@Composable
private fun rememberArticleKeyboardModifier(
    ids: ImmutableList<String>,
    focusedId: String?,
    onFocusedIdChange: (String?) -> Unit,
    useGrid: Boolean,
    visibleKeys: () -> List<Any>,
    keyScroll: Job?,
    onKeyScroll: (Job) -> Unit,
    pendingOpen: PendingKeyboardOpen,
    focusTracking: ArticleFocusTracking,
    onKeyReleased: ((String) -> Unit)?,
    onOpenArticle: (FeedItemUrlInfo) -> Unit,
    requestFocus: (String) -> Unit,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
): Modifier {
    val scope = rememberCoroutineScope()
    val reduceMotion = LocalReduceMotion.current
    val latestIds by rememberUpdatedState(ids)
    return Modifier.onFocusChanged { focusTracking.listHasFocus = it.hasFocus }.onPreviewKeyEvent { event ->
        if (event.type == KeyEventType.KeyUp) {
            val id = pendingOpen.id.takeIf { event.key in ArticleListKeys } ?: return@onPreviewKeyEvent false
            pendingOpen.id = null
            onKeyReleased?.invoke(id)
            return@onPreviewKeyEvent true
        }
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return@onPreviewKeyEvent false
        if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
            val opened = focusTracking.takeArticleLeftOpen() ?: return@onPreviewKeyEvent false
            onOpenArticle(opened)
            return@onPreviewKeyEvent true
        }
        val delta = articleFocusDelta(event.key, visibleArticles(ids, visibleKeys()).size, ids.size)
            ?: return@onPreviewKeyEvent false
        val nextId = focusTracking.move(ids, focusedId, delta) ?: return@onPreviewKeyEvent false
        val index = ids.indexOf(nextId)
        val animate = !reduceMotion && event.key != Key.MoveHome && event.key != Key.MoveEnd
        onFocusedIdChange(nextId)
        pendingOpen.id = nextId
        keyScroll?.cancel()
        onKeyScroll(
            scope.launch {
                launch {
                    // Stops waiting if the article leaves the list before the slide reaches it.
                    snapshotFlow { ArticleKey(nextId) in visibleKeys() || nextId !in latestIds }.first { it }
                    withFrameNanos { }
                    requestFocus(nextId)
                }
                if (useGrid) gridState.centerItem(index, animate) else listState.centerItem(index, animate)
            },
        )
        true
    }
}

// The article the last list key moved to. It opens once the key is released, so a held key loads only the one it
// stops on.
private class PendingKeyboardOpen {
    var id: String? = null
}

private class ArticleFocusTracking {
    // Focus stays in the list for an article a key opened, unlike one opened by a click.
    var keyboardOpened: FeedItemUrlInfo? = null
    var listHasFocus = false
    var shownIds: List<String> = emptyList()

    // Where the focused article was before it left the list; the next key moves from there.
    var gapIndex: Int? = null
    var refocusId: String? = null

    private var focusedRowId: String? = null

    fun rowFocusChanged(id: String, isFocused: Boolean) {
        if (isFocused) {
            focusedRowId = id
        } else if (focusedRowId == id) {
            focusedRowId = null
        }
    }

    // Enter on the row that took the opened article's place moves into that article, still open in the reader. Enter
    // on anything else in the list, such as a footer button, keeps its own action.
    fun takeArticleLeftOpen(): FeedItemUrlInfo? {
        if (focusedRowId == null) return null
        val article = keyboardOpened.takeIf { gapIndex != null } ?: return null
        gapIndex = null
        return article
    }

    // A key that goes nowhere, such as Down below the last row, keeps the gap and the article left open.
    fun move(ids: List<String>, focusedId: String?, delta: Int): String? {
        val gap = gapIndex ?: return moveArticleFocus(ids, focusedId, delta)
        return moveFromArticleGap(ids, gap, delta)?.also { gapIndex = null }
    }

    // Focus reaching another row, such as by a click, leaves the gap behind.
    fun rowFocused(id: String, focusedId: String?): String {
        if (id != focusedId) gapIndex = null
        return id
    }
}

// Focusing a row makes the list reveal it, which would fight the keyboard slide towards the middle.
private class KeyboardBringIntoViewSpec(private val isKeyScrolling: () -> Boolean) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        if (isKeyScrolling()) 0f else super.calculateScrollDistance(offset, size, containerSize)
}

@Composable
private fun ArticleFooter(
    currentFeedFilter: FeedFilter,
    showNextFeedButton: Boolean,
    nextFeedState: NextFeedDisplayState,
    markAllAsRead: () -> Unit,
    onNavigateNext: () -> Unit,
    markAllAsReadEnabled: Boolean,
) {
    val showsMarkAllRead = currentFeedFilter !is FeedFilter.Read && currentFeedFilter !is FeedFilter.Bookmarks
    if (!showsMarkAllRead && !showNextFeedButton) return
    val wrappingStyle = rememberWrappingOutlinedButtonStyle()
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showsMarkAllRead) {
            OutlinedButton(
                onClick = markAllAsRead,
                enabled = markAllAsReadEnabled,
                style = wrappingStyle,
                modifier = Modifier.heightIn(min = 36.dp),
            ) {
                Text(LocalFeedFlowStrings.current.markAllReadButton)
            }
        }
        if (showNextFeedButton && nextFeedState is NextFeedDisplayState.NextFeedDisplayEnabledState) {
            OutlinedButton(
                onClick = onNavigateNext,
                style = wrappingStyle,
                modifier = Modifier.heightIn(min = 36.dp),
            ) { Text(LocalFeedFlowStrings.current.nextFeedButton(nextFeedState.title)) }
        }
    }
}

private val GridCellWidth = 280.dp
private val GridMinimumWidth = 576.dp

@Composable
private fun FocusArticleEffect(
    focusArticleId: String?,
    ids: ImmutableList<String>,
    fallbackId: String?,
    useGrid: Boolean,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
    focusRequesters: Map<String, FocusRequester>,
    onFocusTarget: (String) -> Unit,
    onArticleFocused: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val latestOnFocusTarget by rememberUpdatedState(onFocusTarget)
    val latestOnArticleFocused by rememberUpdatedState(onArticleFocused)
    LaunchedEffect(focusArticleId, useGrid) {
        val requestedId = focusArticleId ?: return@LaunchedEffect
        // The article can leave the list while it is open (filters, mark as read); focus still returns to a row.
        val targetId = requestedId.takeIf { it in ids }
            ?: fallbackId?.takeIf { it in ids }
            ?: ids.firstOrNull()
        val requester = targetId?.let {
            latestOnFocusTarget(it)
            val index = ids.indexOf(it)
            if (useGrid) gridState.revealItem(index) else listState.revealItem(index)
            withFrameNanos { }
            focusRequesters[it]
        }
        // With no row to take focus, release the reader's so the window surface takes it instead.
        if (requester != null) requester.requestFocus() else focusManager.clearFocus(force = true)
        latestOnArticleFocused()
    }
    DisposableEffect(Unit) { onDispose { latestOnArticleFocused() } }
}

// Keeps the stored and the real focus in place when the focused article leaves the list. With read articles hidden
// right away, that happens as soon as a key opens it.
@Composable
private fun FollowRemovedArticleEffect(
    ids: ImmutableList<String>,
    focusedId: String?,
    onFocusedIdChange: (String?) -> Unit,
    focusTracking: ArticleFocusTracking,
    focusRequesters: Map<String, FocusRequester>,
    visibleKeys: () -> List<Any>,
) {
    val latestVisibleKeys by rememberUpdatedState(visibleKeys)
    val latestIds by rememberUpdatedState(ids)
    SideEffect(ids) {
        if (focusedId !in ids) {
            val removedIndex = focusTracking.shownIds.indexOf(focusedId)
            val replacement = ids.getOrNull(removedIndex.coerceAtMost(ids.lastIndex)) ?: ids.firstOrNull()
            onFocusedIdChange(replacement)
            val keptFocus = focusTracking.listHasFocus && focusedId == focusTracking.keyboardOpened?.id
            if (keptFocus && removedIndex >= 0 && replacement != null) {
                focusTracking.gapIndex = removedIndex
                focusTracking.refocusId = replacement
            }
        }
        focusTracking.shownIds = ids
    }
    LaunchedEffect(ids) {
        val id = focusTracking.refocusId ?: return@LaunchedEffect
        focusTracking.refocusId = null
        // The removed row detaches during the next layout, and a row the slide hasn't reached yet has nothing to focus.
        snapshotFlow { ArticleKey(id) in latestVisibleKeys() || id !in latestIds }.first { it }
        withFrameNanos { }
        focusRequesters[id]?.requestFocus()
    }
}

// A list key that reaches the window surface selects the visible article the list last had, or the top one, and opens
// it like a key moving through the list does.
@Composable
private fun SurfaceKeyFallbackEffect(
    visibleKeys: () -> List<Any>,
    focusedId: String?,
    onTarget: (String) -> Unit,
) {
    val fallback = LocalSurfaceKeyFallback.current ?: return
    val latestVisibleKeys by rememberUpdatedState(visibleKeys)
    val latestFocusedId by rememberUpdatedState(focusedId)
    val latestOnTarget by rememberUpdatedState(onTarget)
    DisposableEffect(fallback) {
        val unregister = fallback.register { key ->
            if (key !in ArticleListKeys) return@register false
            val visible = latestVisibleKeys().filterIsInstance<ArticleKey>().map { it.id }
            val target = latestFocusedId?.takeIf { it in visible } ?: visible.firstOrNull()
                ?: return@register false
            latestOnTarget(target)
            true
        }
        onDispose(unregister)
    }
}

@Composable
private fun RevealArticleEffect(
    revealArticleId: String?,
    ids: ImmutableList<String>,
    useGrid: Boolean,
    listState: LazyListState,
    gridState: LazyStaggeredGridState,
    onArticleRevealed: () -> Unit,
) {
    val latestOnArticleRevealed by rememberUpdatedState(onArticleRevealed)
    val reduceMotion = LocalReduceMotion.current
    // Previous and next in the reader move the list like the arrow keys do, keeping the open article centred.
    LaunchedEffect(revealArticleId, useGrid) {
        val articleId = revealArticleId ?: return@LaunchedEffect
        val index = ids.indexOf(articleId)
        if (index >= 0) {
            val animate = !reduceMotion
            if (useGrid) {
                gridState.revealItem(index, centre = true, animate = animate)
            } else {
                listState.revealItem(index, centre = true, animate = animate)
            }
        }
        latestOnArticleRevealed()
    }
}
