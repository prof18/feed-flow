package com.prof18.feedflow.desktop.shortcuts

import androidx.compose.ui.input.key.Key
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.i18n.FeedFlowStrings

/**
 * Every keyboard shortcut of the desktop app, as the Keyboard shortcuts window lists it for [os].
 *
 * Menu rows read [DesktopMenuShortcut]. The other rows describe keys handled inside the panes
 * (list, reader, sidebar, workspace, windows): change them together with those key handlers.
 */
internal fun keyboardShortcutSections(os: DesktopOS, strings: FeedFlowStrings): List<ShortcutSection> = listOf(
    generalSection(os, strings),
    articleSection(os, strings),
    articleListSection(os, strings),
    readerSection(os, strings),
    searchSection(os, strings),
    sidebarSection(os, strings),
    windowsSection(os, strings),
)

private fun generalSection(os: DesktopOS, strings: FeedFlowStrings) = ShortcutSection(
    title = strings.shortcutsSectionGeneral,
    rows = listOfNotNull(
        menuRow(os, strings.addFeed, DesktopMenuShortcut.AddFeed),
        menuRow(os, strings.refreshFeeds, DesktopMenuShortcut.Refresh),
        menuRow(os, strings.markAllReadButton, DesktopMenuShortcut.MarkAllRead),
        menuRow(os, strings.openFeedSettings, DesktopMenuShortcut.FeedSettings),
        menuRow(os, strings.shortcutsToggleSidebar, DesktopMenuShortcut.ToggleSidebar),
        menuRow(os, strings.settingsTitle, DesktopMenuShortcut.Settings),
        menuRow(os, strings.menuQuit, DesktopMenuShortcut.Quit),
        ShortcutRow(
            strings.shortcutsMoveBetweenPanes,
            listOf(ShortcutKeys(Key.F6).label(os), ShortcutKeys(Key.F6, shift = true).label(os)),
        ),
    ),
)

private fun articleSection(os: DesktopOS, strings: FeedFlowStrings) = ShortcutSection(
    title = strings.menuArticle,
    rows = listOfNotNull(
        menuRow(os, strings.previousArticle, DesktopMenuShortcut.PreviousArticle),
        menuRow(os, strings.nextArticle, DesktopMenuShortcut.NextArticle),
        menuRow(os, strings.shortcutsToggleBookmark, DesktopMenuShortcut.ToggleBookmark),
        menuRow(os, strings.shortcutsToggleRead, DesktopMenuShortcut.ToggleRead),
        menuRow(os, strings.readerModeBrowserButtonContentDescription, DesktopMenuShortcut.OpenInBrowser),
        menuRow(os, strings.menuCopyLink, DesktopMenuShortcut.CopyLink),
        menuRow(os, strings.shortcutsExpandReader, DesktopMenuShortcut.ExpandReader),
    ),
)

private fun articleListSection(os: DesktopOS, strings: FeedFlowStrings) = ShortcutSection(
    title = strings.shortcutsSectionArticleList,
    rows = listOf(
        ShortcutRow(strings.shortcutsListMove, listOf(UP, DOWN)),
        ShortcutRow(strings.shortcutsListPage, listOf(PAGE_UP, PAGE_DOWN)),
        ShortcutRow(strings.shortcutsListEnds, listOf(HOME, END)),
        ShortcutRow(strings.shortcutsListOpen, listOf(enter(os))),
        ShortcutRow(strings.shortcutsContextMenu, contextMenuKeys(os)),
    ),
)

private fun readerSection(os: DesktopOS, strings: FeedFlowStrings) = ShortcutSection(
    title = strings.shortcutsSectionReader,
    rows = listOf(
        ShortcutRow(strings.shortcutsReaderScroll, listOf(UP, DOWN)),
        ShortcutRow(
            strings.shortcutsReaderPage,
            listOf(
                ShortcutKeys(Key.Spacebar).label(os),
                ShortcutKeys(Key.Spacebar, shift = true).label(os),
                PAGE_DOWN,
                PAGE_UP,
            ),
        ),
        // ReaderKeyboardScroll reads only the meta modifier, so ⌘↑ and ⌘↓ exist on macOS only.
        ShortcutRow(
            strings.shortcutsReaderEnds,
            if (os.isMacOs()) {
                listOf(
                    HOME,
                    END,
                    ShortcutKeys(Key.DirectionUp, meta = true).label(os),
                    ShortcutKeys(Key.DirectionDown, meta = true).label(os),
                )
            } else {
                listOf(HOME, END)
            },
        ),
        ShortcutRow(strings.shortcutsReaderPreviousNext, listOf(LEFT, RIGHT)),
        ShortcutRow(strings.shortcutsReaderBack, listOf(esc(os))),
    ),
)

private fun searchSection(os: DesktopOS, strings: FeedFlowStrings) = ShortcutSection(
    title = strings.shortcutsSectionSearch,
    rows = listOfNotNull(
        menuRow(os, strings.searchButtonContentDescription, DesktopMenuShortcut.Search),
        ShortcutRow(strings.shortcutsSearchBack, listOf(esc(os))),
        ShortcutRow(strings.shortcutsSearchSettings, listOf(command(os, Key.F).label(os))),
        ShortcutRow(strings.shortcutsSettingsResults, listOf(UP, DOWN, enter(os))),
        ShortcutRow(strings.shortcutsSettingsEscape, listOf(esc(os))),
    ),
)

private fun sidebarSection(os: DesktopOS, strings: FeedFlowStrings) = ShortcutSection(
    title = strings.shortcutsSectionSidebar,
    rows = listOf(
        ShortcutRow(strings.shortcutsSidebarOpen, listOf(enter(os))),
        ShortcutRow(
            strings.shortcutsSidebarAddToSelection,
            listOf(command(os, Key.Enter).label(os), command(os, Key.Spacebar).label(os)),
        ),
        ShortcutRow(
            strings.shortcutsSidebarSelectRange,
            listOf(
                ShortcutKeys(Key.Enter, shift = true).label(os),
                ShortcutKeys(Key.Spacebar, shift = true).label(os),
            ),
        ),
        ShortcutRow(strings.shortcutsSidebarClear, listOf(esc(os))),
        ShortcutRow(strings.shortcutsSidebarCloseOverlay, listOf(esc(os))),
        ShortcutRow(strings.shortcutsSidebarMove, listOf(UP, DOWN)),
        ShortcutRow(strings.shortcutsSidebarCollapseExpand, listOf(LEFT, RIGHT)),
        ShortcutRow(
            strings.shortcutsSidebarExtendSelection,
            listOf(
                ShortcutKeys(Key.DirectionUp, shift = true).label(os),
                ShortcutKeys(Key.DirectionDown, shift = true).label(os),
            ),
        ),
        ShortcutRow(strings.shortcutsContextMenu, contextMenuKeys(os)),
    ),
)

private fun windowsSection(os: DesktopOS, strings: FeedFlowStrings) = ShortcutSection(
    title = strings.shortcutsSectionWindows,
    rows = listOfNotNull(
        // ⌘W also closes the main window on macOS; Ctrl+W closes only secondary windows.
        ShortcutRow(
            if (os.isMacOs()) strings.shortcutsCloseWindow else strings.shortcutsCloseSecondaryWindow,
            listOf(command(os, Key.W).label(os)),
        ),
        // Settings ignores Escape on macOS; elsewhere it closes when nothing is pending (SettingsEscape.kt).
        ShortcutRow(
            if (os.isMacOs()) strings.shortcutsCloseDialog else strings.shortcutsCloseDialogOrWindow,
            listOf(esc(os)),
        ),
        menuRow(os, strings.menuMinimize, DesktopMenuShortcut.Minimize),
        ShortcutRow(
            strings.shortcutsResizePanes,
            listOf(
                LEFT,
                RIGHT,
                ShortcutKeys(Key.DirectionLeft, shift = true).label(os),
                ShortcutKeys(Key.DirectionRight, shift = true).label(os),
            ),
        ),
    ),
)

private fun menuRow(os: DesktopOS, description: String, shortcut: DesktopMenuShortcut): ShortcutRow? =
    shortcut.label(os)?.let { ShortcutRow(description, listOf(it)) }

private fun enter(os: DesktopOS) = ShortcutKeys(Key.Enter).label(os)

private fun esc(os: DesktopOS) = ShortcutKeys(Key.Escape).label(os)

private fun contextMenuKeys(os: DesktopOS) = listOfNotNull(
    ShortcutKeys(Key.F10, shift = true).label(os),
    // Mac keyboards have no Menu key.
    "Menu".takeUnless { os.isMacOs() },
)

private const val UP = "↑"
private const val DOWN = "↓"
private const val LEFT = "←"
private const val RIGHT = "→"
private const val PAGE_UP = "Page Up"
private const val PAGE_DOWN = "Page Down"
private const val HOME = "Home"
private const val END = "End"

internal data class ShortcutSection(val title: String, val rows: List<ShortcutRow>)

internal data class ShortcutRow(val description: String, val keys: List<String>)
