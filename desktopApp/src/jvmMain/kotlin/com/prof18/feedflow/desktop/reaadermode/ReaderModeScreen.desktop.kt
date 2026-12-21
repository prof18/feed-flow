@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.foundation.TooltipPlacement
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.RssFeed
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import coil3.ImageLoader
import com.prof18.feedflow.core.model.ArticleReportUiState
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.ReaderFontFamily
import com.prof18.feedflow.core.model.ReaderModeDefaults
import com.prof18.feedflow.core.model.ReaderModeState
import com.prof18.feedflow.core.model.ShownContentSource
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.desktop.di.DI
import com.prof18.feedflow.desktop.home.toolbarHeight
import com.prof18.feedflow.desktop.main.ArticleMenuCommands
import com.prof18.feedflow.desktop.main.LocalDesktopMenuCommands
import com.prof18.feedflow.desktop.ui.DesktopFeedbackDuration
import com.prof18.feedflow.desktop.ui.DesktopFeedbackState
import com.prof18.feedflow.desktop.ui.DesktopFeedbackTone
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.DesktopDesignTokens
import com.prof18.feedflow.desktop.ui.components.DesktopPopupMenu
import com.prof18.feedflow.desktop.ui.components.DesktopPopupMenuEntry
import com.prof18.feedflow.desktop.ui.components.SnackbarHost
import com.prof18.feedflow.desktop.ui.components.floatingSurface
import com.prof18.feedflow.desktop.ui.components.onPointerPress
import com.prof18.feedflow.desktop.utils.copyToClipboard
import com.prof18.feedflow.desktop.utils.openUriSafely
import com.prof18.feedflow.shared.presentation.ReaderModeViewModel
import com.prof18.feedflow.shared.presentation.model.ArticleReadState
import com.prof18.feedflow.shared.utils.getArchiveISUrl
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.Icon
import org.jetbrains.jewel.ui.component.IconButton
import org.jetbrains.jewel.ui.component.PopupContainer
import org.jetbrains.jewel.ui.component.SelectableIconButton
import org.jetbrains.jewel.ui.component.Text
import org.jetbrains.jewel.ui.component.Tooltip
import org.jetbrains.jewel.ui.icon.IconKey
import org.jetbrains.jewel.ui.icons.AllIconsKeys.Actions
import org.jetbrains.jewel.ui.icons.AllIconsKeys.FileTypes
import org.jetbrains.jewel.ui.icons.AllIconsKeys.General
import org.jetbrains.jewel.ui.icons.AllIconsKeys.Toolwindows
import org.jetbrains.jewel.ui.theme.tooltipStyle
import org.koin.compose.viewmodel.koinViewModel

private val readerToolbarActionSize = 32.dp

// Jewel's default placement follows the pointer. In the window's bottom end corner it flips the tooltip under the
// pointer, where it takes the clicks meant for the button.
private val aboveButtonTooltipPlacement = TooltipPlacement.ComponentRect(
    anchor = Alignment.TopEnd,
    alignment = Alignment.TopStart,
    offset = DpOffset(x = 0.dp, y = (-8).dp),
)

@Composable
internal fun ReaderModeScreen(
    feedItemUrlInfo: FeedItemUrlInfo,
    navigateBack: () -> Unit,
    showBackButton: Boolean = true,
    isDetailFullscreen: Boolean = false,
    onToggleDetailFullscreen: (() -> Unit)? = null,
    onEscape: ((articleId: String?) -> Unit)? = null,
    focus: ReaderFocus = ReaderFocus(),
) {
    val readerModeViewModel = koinViewModel<ReaderModeViewModel>()
    val imageLoader = remember { DI.koin.get<ImageLoader>() }
    val state by readerModeViewModel.readerModeState.collectAsState()
    val fontSettings by readerModeViewModel.readerFontSettingsState.collectAsState()
    val articleReportState by readerModeViewModel.articleReportState.collectAsState()
    val fontSize = fontSettings.fontSize
    val lineHeight = fontSettings.lineHeight
    val headlineFontFamily = rememberReaderComposeFontFamily(fontSettings.headlineFont)
    val bodyFontFamily = rememberReaderComposeFontFamily(fontSettings.bodyFont)

    SideEffect(feedItemUrlInfo.id) {
        readerModeViewModel.loadReaderContent(feedItemUrlInfo)
    }

    val strings = LocalFeedFlowStrings.current
    val snackbarHostState = remember { DesktopFeedbackState() }
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    fun openExternalUrl(url: String) =
        uriHandler.openOrReport(url, scope, snackbarHostState, strings.browserLaunchError)

    val canNavigatePrevious by readerModeViewModel.canNavigateToPreviousState.collectAsState()
    val canNavigateNext by readerModeViewModel.canNavigateToNextState.collectAsState()
    var hoveredLink by remember { mutableStateOf<String?>(null) }
    val showArticleNavigation = state is ReaderModeState.Success || state is ReaderModeState.ContentNotAvailable

    val focusRequester = remember { FocusRequester() }
    val currentArticle by readerModeViewModel.currentArticleState.collectAsState()
    // While the content loads, the selected article's own data keeps the toolbar and header in place.
    val loadingArticle = (currentArticle ?: feedItemUrlInfo).takeIf { state is ReaderModeState.Loading }
    var isBookmarked by remember(state, loadingArticle) {
        mutableStateOf(loadingArticle?.isBookmarked ?: state.getIsBookmarked)
    }
    val articleId = state.getId ?: loadingArticle?.id
    val articleUrl = (state.getUrl ?: loadingArticle?.url)?.takeIf(String::isNotBlank)
    val toggleBookmark: (() -> Unit)? = articleId?.let { id ->
        {
            isBookmarked = !isBookmarked
            readerModeViewModel.updateBookmarkStatus(FeedItemId(id), isBookmarked)
        }
    }
    val articleReadState by readerModeViewModel.articleReadState.collectAsState()
    val readState = articleReadState?.takeIf { it.articleId == articleId }
    val toggleRead = readState?.toggleAction(readerModeViewModel::updateReadStatus)
    val copyLink: (String) -> Unit = { url ->
        if (copyToClipboard(url)) {
            scope.launch {
                snackbarHostState.showFeedback(
                    message = strings.linkCopiedSuccess,
                    duration = DesktopFeedbackDuration.Short,
                    tone = DesktopFeedbackTone.Success,
                )
            }
        }
    }
    val menuCommands = LocalDesktopMenuCommands.current
    val articleCommands = articleId?.let { id ->
        ArticleMenuCommands(
            articleId = id,
            isBookmarked = isBookmarked,
            isRead = readState?.isRead,
            isReaderFullscreen = isDetailFullscreen,
            canNavigatePrevious = canNavigatePrevious,
            canNavigateNext = canNavigateNext,
            onPrevious = { readerModeViewModel.navigateToPreviousArticle() },
            onNext = { readerModeViewModel.navigateToNextArticle() },
            onToggleBookmark = toggleBookmark,
            onToggleRead = toggleRead,
            onOpenInBrowser = articleUrl?.let { url -> { openExternalUrl(url) } },
            onCopyLink = articleUrl?.let { url -> { copyLink(url) } },
            onToggleReaderFullscreen = onToggleDetailFullscreen,
        )
    }
    SideEffect { menuCommands.article = articleCommands }
    DisposableEffect(menuCommands) {
        onDispose { menuCommands.article = null }
    }

    SideEffect(state) { hoveredLink = null }

    LaunchedEffect(articleId, focus.request) {
        if (articleId != focus.keepOutFor) focusRequester.requestFocus()
    }

    val readerScrollState = rememberScrollState()
    // The no-content fallback has nothing to scroll.
    val readerScrollKeys = rememberReaderScrollKeys(
        scrollState = readerScrollState,
        enabled = state !is ReaderModeState.ContentNotAvailable,
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JewelTheme.globalColors.panelBackground)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { keyEvent -> handleEscapeKey(keyEvent, articleId, onEscape, navigateBack) }
            .onKeyEvent(readerScrollKeys)
            .onKeyEvent { keyEvent ->
                handleKeyEvent(
                    keyEvent = keyEvent,
                    state = state,
                    canNavigatePrevious = canNavigatePrevious,
                    canNavigateNext = canNavigateNext,
                    onNavigatePrevious = { readerModeViewModel.navigateToPreviousArticle() },
                    onNavigateNext = { readerModeViewModel.navigateToNextArticle() },
                )
            },
    ) {
        Column(Modifier.fillMaxSize()) {
            ReaderModeToolbar(
                readerModeState = state,
                loadingArticle = loadingArticle,
                fontSize = fontSize,
                navigateBack = navigateBack,
                showBackButton = showBackButton,
                onToggleDetailFullscreen = onToggleDetailFullscreen,
                isDetailFullscreen = isDetailFullscreen,
                openInBrowser = ::openExternalUrl,
                onShareClick = copyLink,
                onArchiveClick = { articleUrl -> openExternalUrl(getArchiveISUrl(articleUrl)) },
                onCommentsClick = ::openExternalUrl,
                onFontSizeChange = { readerModeViewModel.updateFontSize(it) },
                lineHeight = lineHeight,
                onLineHeightChange = { readerModeViewModel.updateLineHeight(it) },
                headlineFont = fontSettings.headlineFont,
                bodyFont = fontSettings.bodyFont,
                onHeadlineFontChange = readerModeViewModel::updateHeadlineFont,
                onBodyFontChange = readerModeViewModel::updateBodyFont,
                titleFontSize = fontSettings.titleFontSize,
                onTitleFontSizeChange = readerModeViewModel::updateTitleFontSize,
                isBookmarked = isBookmarked,
                onToggleBookmark = toggleBookmark ?: {},
                isRead = readState?.isRead,
                onToggleRead = toggleRead,
                onToggleContentSource = { readerModeViewModel.toggleContentSource() },
                articleReportState = articleReportState,
                onReportArticle = { readerModeViewModel.requestArticleReport() },
            )
            Box(
                Modifier.fillMaxWidth().height(1.dp)
                    .background(JewelTheme.globalColors.borders.normal.copy(alpha = 0.35f)),
            )
            DesktopReaderContent(
                state = state,
                loadingArticle = loadingArticle,
                fontSize = fontSize,
                lineHeight = lineHeight,
                titleFontSize = fontSettings.titleFontSize,
                imageLoader = imageLoader,
                onOpenInBrowser = ::openExternalUrl,
                onHoveredLinkChange = { hoveredLink = it },
                modifier = Modifier.weight(1f).fillMaxSize().onPointerPress { focusRequester.requestFocus() },
                bodyFontFamily = bodyFontFamily,
                headlineFontFamily = headlineFontFamily,
                scrollState = readerScrollState,
            )
        }

        ArticleReportDisclosure(
            state = articleReportState,
            feedbackState = snackbarHostState,
            onConfirm = { readerModeViewModel.confirmArticleReport() },
            onCancel = { readerModeViewModel.cancelArticleReport() },
            onDismissMessage = { readerModeViewModel.dismissArticleReportMessage() },
        )

        hoveredLink?.let { hoveredUrl ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = DesktopDesignTokens.spaceSection, bottom = DesktopDesignTokens.spaceSection)
                    .background(JewelTheme.globalColors.panelBackground)
                    .padding(horizontal = DesktopDesignTokens.spaceSection, vertical = DesktopDesignTokens.spaceMedium),
            ) {
                Text(
                    text = hoveredUrl,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .padding(
                            horizontal = DesktopDesignTokens.spaceSection,
                            vertical = DesktopDesignTokens.spaceMedium,
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        SnackbarHost(
            state = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        if (showArticleNavigation) {
            ReaderArticleNavigation(
                canNavigatePrevious = canNavigatePrevious,
                canNavigateNext = canNavigateNext,
                onPrevious = { readerModeViewModel.navigateToPreviousArticle() },
                onNext = { readerModeViewModel.navigateToNextArticle() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = DesktopDesignTokens.spaceSection, bottom = DesktopDesignTokens.spaceSection),
            )
        }
    }
}

@Composable
internal fun ReaderArticleNavigation(
    canNavigatePrevious: Boolean,
    canNavigateNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalFeedFlowStrings.current
    Row(
        modifier = modifier
            .floatingSurface()
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceMedium),
    ) {
        ReaderToolbarAction(
            iconKey = Actions.Back,
            description = strings.previousArticle,
            enabled = canNavigatePrevious,
            tooltipPlacement = aboveButtonTooltipPlacement,
            onClick = onPrevious,
        )
        ReaderToolbarAction(
            iconKey = Actions.Forward,
            description = strings.nextArticle,
            enabled = canNavigateNext,
            tooltipPlacement = aboveButtonTooltipPlacement,
            onClick = onNext,
        )
    }
}

private fun UriHandler.openOrReport(
    url: String,
    scope: CoroutineScope,
    feedbackState: DesktopFeedbackState,
    errorMessage: String,
) {
    if (openUriSafely(url)) return
    scope.launch {
        feedbackState.showFeedback(
            message = errorMessage,
            duration = DesktopFeedbackDuration.Short,
            tone = DesktopFeedbackTone.Error,
        )
    }
}

private fun handleEscapeKey(
    keyEvent: androidx.compose.ui.input.key.KeyEvent,
    articleId: String?,
    onEscape: ((articleId: String?) -> Unit)?,
    navigateBack: () -> Unit,
): Boolean {
    if (keyEvent.type != KeyEventType.KeyDown || keyEvent.key != Key.Escape) return false
    if (onEscape != null) onEscape(articleId) else navigateBack()
    return true
}

private fun handleKeyEvent(
    keyEvent: androidx.compose.ui.input.key.KeyEvent,
    state: ReaderModeState,
    canNavigatePrevious: Boolean,
    canNavigateNext: Boolean,
    onNavigatePrevious: () -> Unit,
    onNavigateNext: () -> Unit,
): Boolean {
    val canNavigate = state is ReaderModeState.Success || state is ReaderModeState.ContentNotAvailable
    if (keyEvent.type == KeyEventType.KeyDown && canNavigate) {
        return when (keyEvent.key) {
            Key.DirectionLeft -> {
                if (canNavigatePrevious) {
                    onNavigatePrevious()
                    true
                } else {
                    false
                }
            }
            Key.DirectionRight -> {
                if (canNavigateNext) {
                    onNavigateNext()
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }
    return false
}

@Composable
internal fun ReaderModeToolbar(
    readerModeState: ReaderModeState,
    fontSize: Int,
    navigateBack: () -> Unit,
    showBackButton: Boolean,
    onToggleDetailFullscreen: (() -> Unit)?,
    isDetailFullscreen: Boolean,
    openInBrowser: (String) -> Unit,
    onShareClick: (String) -> Unit,
    onArchiveClick: (String) -> Unit,
    onCommentsClick: (String) -> Unit,
    onFontSizeChange: (Int) -> Unit,
    lineHeight: Int,
    onLineHeightChange: (Int) -> Unit,
    isBookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onToggleContentSource: () -> Unit,
    articleReportState: ArticleReportUiState,
    onReportArticle: () -> Unit,
    loadingArticle: FeedItemUrlInfo? = null,
    isRead: Boolean? = null,
    onToggleRead: (() -> Unit)? = null,
    headlineFont: ReaderFontFamily = ReaderModeDefaults.HEADLINE_FONT,
    bodyFont: ReaderFontFamily = ReaderModeDefaults.BODY_FONT,
    onHeadlineFontChange: (ReaderFontFamily) -> Unit = {},
    onBodyFontChange: (ReaderFontFamily) -> Unit = {},
    titleFontSize: Int = ReaderModeDefaults.TITLE_FONT_SIZE,
    onTitleFontSizeChange: (Int) -> Unit = {},
) {
    val strings = LocalFeedFlowStrings.current
    val url = (readerModeState.getUrl ?: loadingArticle?.url)?.takeIf(String::isNotBlank)
    val itemId = readerModeState.getId ?: loadingArticle?.id
    val success = readerModeState as? ReaderModeState.Success
    val showsArticle = success != null || loadingArticle != null
    val commentsUrl = success?.readerModeData?.commentsUrl ?: loadingArticle?.commentsUrl
    val contentSource = (readerModeState as? ReaderModeState.Success)?.readerModeData?.shownContentSource
    val canToggleContentSource = (readerModeState as? ReaderModeState.Success)
        ?.readerModeData?.canToggleContentSource == true

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(toolbarHeight)
            .background(JewelTheme.globalColors.panelBackground)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ReaderNavigationActions(
            navigateBack = navigateBack,
            showBackButton = showBackButton,
            onToggleDetailFullscreen = onToggleDetailFullscreen,
            isDetailFullscreen = isDetailFullscreen,
        )
        Spacer(Modifier.weight(1f))
        if (readerModeState !is ReaderModeState.Loading || loadingArticle != null) {
            // Ordered by intent: how the article is shown, what to do with it, where else to open it.
            if (contentSource != null && canToggleContentSource && readerModeState.getUrl?.isNotBlank() == true) {
                Tooltip(tooltip = { Text(strings.readerContentSourceFeed) }) {
                    SelectableIconButton(
                        selected = contentSource == ShownContentSource.FEED,
                        modifier = Modifier.size(readerToolbarActionSize),
                        onClick = onToggleContentSource,
                    ) {
                        Icon(
                            painter = rememberVectorPainter(Icons.Outlined.RssFeed),
                            contentDescription = strings.readerContentSourceFeed,
                            tint = JewelTheme.globalColors.text.normal,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            if (showsArticle) {
                ReaderTextSettingsAction(
                    fontSize = fontSize,
                    lineHeight = lineHeight,
                    onFontSizeChange = onFontSizeChange,
                    onLineHeightChange = onLineHeightChange,
                    headlineFont = headlineFont,
                    bodyFont = bodyFont,
                    onHeadlineFontChange = onHeadlineFontChange,
                    onBodyFontChange = onBodyFontChange,
                    titleFontSize = titleFontSize,
                    onTitleFontSizeChange = onTitleFontSizeChange,
                )
            }
            if (itemId != null) ReaderBookmarkAction(isBookmarked, onToggleBookmark)
            if (url != null) {
                ReaderToolbarAction(
                    Actions.Share,
                    strings.menuCopyLink,
                    shortcutHint = readerShortcut("C", shift = true),
                ) { onShareClick(url) }
            }
            if (showsArticle) {
                commentsUrl?.let { commentsUrl ->
                    ReaderToolbarAction(
                        Toolwindows.ToolWindowMessages,
                        strings.readerModeCommentsButtonContentDescription,
                    ) {
                        onCommentsClick(commentsUrl)
                    }
                }
                if (url != null) {
                    ReaderToolbarAction(
                        General.Language,
                        strings.readerModeBrowserButtonContentDescription,
                        shortcutHint = readerShortcut("O", shift = true),
                    ) {
                        openInBrowser(url)
                    }
                }
            }
            ReaderOverflowAction(
                isRead = isRead,
                onToggleRead = onToggleRead,
                archiveUrl = url.takeIf { showsArticle },
                onArchiveClick = onArchiveClick,
                canReport = articleReportState.canReport,
                onReportArticle = onReportArticle,
            )
        }
    }
}

@Composable
private fun ReaderBookmarkAction(isBookmarked: Boolean, onToggleBookmark: () -> Unit) {
    val strings = LocalFeedFlowStrings.current
    val description = if (isBookmarked) {
        strings.menuRemoveFromBookmark
    } else {
        strings.menuAddToBookmark
    }
    Tooltip(tooltip = { Text("$description  ${readerShortcut("D")}") }) {
        // The filled glyph already shows the state; a selected chip would read as a pressed button.
        IconButton(
            modifier = Modifier.size(readerToolbarActionSize).semantics { selected = isBookmarked },
            onClick = onToggleBookmark,
        ) {
            Icon(
                painter = rememberVectorPainter(
                    if (isBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                ),
                contentDescription = description,
                tint = JewelTheme.globalColors.text.normal,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ReaderOverflowAction(
    isRead: Boolean?,
    onToggleRead: (() -> Unit)?,
    archiveUrl: String?,
    onArchiveClick: (String) -> Unit,
    canReport: Boolean,
    onReportArticle: () -> Unit,
) {
    if (onToggleRead == null && archiveUrl == null) return
    val strings = LocalFeedFlowStrings.current
    val moreLabel = strings.moreOptionsButtonContentDescription
    val readLabel = if (isRead == false) strings.menuMarkAsRead else strings.menuMarkAsUnread
    val actions = buildList {
        if (onToggleRead != null) add(DesktopPopupMenuEntry.Action(readLabel, onClick = onToggleRead))
        if (archiveUrl != null) {
            add(
                DesktopPopupMenuEntry.Action(
                    strings.readerModeArchiveButton,
                    icon = Icons.Outlined.LockOpen,
                    onClick = { onArchiveClick(archiveUrl) },
                ),
            )
            if (canReport) {
                add(
                    DesktopPopupMenuEntry.Action(
                        strings.articleReportAction,
                        icon = Icons.Outlined.BugReport,
                        onClick = onReportArticle,
                    ),
                )
            }
        }
    }
    var open by remember { mutableStateOf(false) }
    var anchor by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    Box(Modifier.onGloballyPositioned { anchor = it }) {
        Tooltip(tooltip = { Text(moreLabel) }) {
            IconButton(onClick = { open = true }, modifier = Modifier.size(readerToolbarActionSize)) {
                Icon(
                    painter = rememberVectorPainter(Icons.Outlined.MoreHoriz),
                    contentDescription = moreLabel,
                    tint = JewelTheme.globalColors.text.normal,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
    DesktopPopupMenu(
        showMenu = open,
        menuPositionInWindow = anchor?.boundsInWindow()?.let { Offset(it.left, it.bottom) },
        menuEntries = actions.flatMapIndexed { index, entry ->
            if (index == 0) listOf(entry) else listOf(DesktopPopupMenuEntry.Divider, entry)
        }.toPersistentList(),
        closeMenu = { open = false },
    )
}

private fun ArticleReadState.toggleAction(onUpdate: (FeedItemId, Boolean) -> Unit): () -> Unit =
    { onUpdate(FeedItemId(articleId), !isRead) }

private fun readerShortcut(key: String, shift: Boolean = false): String {
    val mac = getDesktopOS().isMacOs()
    val modifier = if (mac) "⌘" else "Ctrl+"
    val shiftLabel = when {
        !shift -> ""
        mac -> "⇧"
        else -> "Shift+"
    }
    return if (mac) "$shiftLabel$modifier$key" else "$modifier$shiftLabel$key"
}

@Composable
private fun ReaderTextSettingsAction(
    fontSize: Int,
    lineHeight: Int,
    onFontSizeChange: (Int) -> Unit,
    onLineHeightChange: (Int) -> Unit,
    headlineFont: ReaderFontFamily,
    bodyFont: ReaderFontFamily,
    onHeadlineFontChange: (ReaderFontFamily) -> Unit,
    onBodyFontChange: (ReaderFontFamily) -> Unit,
    titleFontSize: Int,
    onTitleFontSizeChange: (Int) -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    var showSettings by remember { mutableStateOf(false) }
    val launcherFocusRequester = remember { FocusRequester() }
    val popupFocusRequester = remember { FocusRequester() }
    var popupWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(showSettings) {
        when {
            showSettings -> popupFocusRequester.requestFocus()
            popupWasOpen -> launcherFocusRequester.requestFocus()
        }
        popupWasOpen = showSettings
    }

    Box {
        Tooltip(tooltip = { Text(strings.readerModeTextSettings) }) {
            IconButton(
                onClick = { showSettings = true },
                modifier = Modifier.size(readerToolbarActionSize).focusRequester(launcherFocusRequester),
            ) {
                Icon(
                    painter = rememberVectorPainter(Icons.Outlined.TextFields),
                    contentDescription = strings.readerModeTextSettings,
                    tint = JewelTheme.globalColors.text.normal,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (showSettings) {
            PopupContainer(
                onDismissRequest = { showSettings = false },
                horizontalAlignment = Alignment.End,
                modifier = Modifier.widthIn(max = 400.dp).heightIn(max = 720.dp),
                popupProperties = PopupProperties(focusable = true),
            ) {
                Column {
                    ReaderTextSettingsControls(
                        title = strings.readerModeTextSettings,
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        onFontSizeChange = onFontSizeChange,
                        onLineHeightChange = onLineHeightChange,
                        headlineFont = headlineFont,
                        bodyFont = bodyFont,
                        onHeadlineFontChange = onHeadlineFontChange,
                        onBodyFontChange = onBodyFontChange,
                        titleFontSize = titleFontSize,
                        onTitleFontSizeChange = onTitleFontSizeChange,
                        modifier = Modifier
                            .focusRequester(popupFocusRequester)
                            .onPreviewKeyEvent { event ->
                                if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                                    showSettings = false
                                    true
                                } else {
                                    false
                                }
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun ReaderNavigationActions(
    navigateBack: () -> Unit,
    showBackButton: Boolean,
    onToggleDetailFullscreen: (() -> Unit)?,
    isDetailFullscreen: Boolean,
) {
    val strings = LocalFeedFlowStrings.current
    if (onToggleDetailFullscreen != null) {
        ReaderToolbarAction(
            iconKey = if (isDetailFullscreen) Actions.Collapseall else Actions.Expandall,
            description = if (isDetailFullscreen) strings.desktopRestoreReaderLayout else strings.desktopExpandReader,
            shortcutHint = readerShortcut(if (getDesktopOS().isMacOs()) "↩" else "Enter", shift = true),
            onClick = onToggleDetailFullscreen,
        )
    } else if (showBackButton) {
        ReaderToolbarAction(
            iconKey = Actions.Back,
            description = strings.desktopSearchBackButton,
            onClick = navigateBack,
        )
    }
}

@Composable
private fun ReaderToolbarAction(
    iconKey: IconKey,
    description: String,
    enabled: Boolean = true,
    shortcutHint: String? = null,
    tooltipPlacement: TooltipPlacement = JewelTheme.tooltipStyle.metrics.placement,
    onClick: () -> Unit,
) {
    Tooltip(
        tooltip = { Text(shortcutHint?.let { "$description  $it" } ?: description) },
        tooltipPlacement = tooltipPlacement,
    ) {
        IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(readerToolbarActionSize)) {
            val vector = when (iconKey) {
                Actions.Back -> Icons.AutoMirrored.Outlined.ArrowBack
                Actions.Forward -> Icons.AutoMirrored.Outlined.ArrowForward
                Actions.Share -> Icons.Outlined.Link
                FileTypes.Archive -> Icons.Outlined.LockOpen
                Toolwindows.ToolWindowMessages -> Icons.AutoMirrored.Outlined.Comment
                General.Language -> Icons.Outlined.Language
                Actions.Collapseall -> Icons.Outlined.CloseFullscreen
                else -> Icons.Outlined.OpenInFull
            }
            Icon(
                painter = rememberVectorPainter(vector),
                contentDescription = description,
                tint = if (enabled) JewelTheme.globalColors.text.normal else JewelTheme.globalColors.text.disabled,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

// The reader takes focus when it opens an article or [request] changes, except for [keepOutFor]: an article opened
// with the list's arrow keys leaves focus in the list, so the arrows keep moving.
internal data class ReaderFocus(
    val keepOutFor: String? = null,
    val request: Int = 0,
)
