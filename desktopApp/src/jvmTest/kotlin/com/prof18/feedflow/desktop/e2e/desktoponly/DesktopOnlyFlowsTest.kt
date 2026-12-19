package com.prof18.feedflow.desktop.e2e.desktoponly

import com.prof18.feedflow.desktop.e2e.harness.DesktopE2eRule
import com.prof18.feedflow.desktop.e2e.harness.FIXTURE_FEED_PATH
import com.prof18.feedflow.desktop.e2e.harness.SEED_NEWEST_TITLE
import com.prof18.feedflow.desktop.e2e.harness.Seed
import com.prof18.feedflow.desktop.e2e.harness.articleRow
import com.prof18.feedflow.desktop.e2e.harness.awaitReaderTitle
import com.prof18.feedflow.desktop.e2e.harness.awaitTagIn
import com.prof18.feedflow.desktop.e2e.harness.awaitTextIn
import com.prof18.feedflow.desktop.e2e.harness.clickIn
import com.prof18.feedflow.desktop.e2e.harness.clickMenuItem
import com.prof18.feedflow.desktop.e2e.harness.clickReaderButton
import com.prof18.feedflow.desktop.e2e.harness.clickSidebar
import com.prof18.feedflow.desktop.e2e.harness.closeWindow
import com.prof18.feedflow.desktop.e2e.harness.isOnScreen
import com.prof18.feedflow.desktop.e2e.harness.nodesIn
import com.prof18.feedflow.desktop.e2e.harness.openAddFeed
import com.prof18.feedflow.desktop.e2e.harness.openArticle
import com.prof18.feedflow.desktop.e2e.harness.openSettings
import com.prof18.feedflow.desktop.e2e.harness.pressCloseShortcut
import com.prof18.feedflow.desktop.e2e.harness.scrollInWindow
import com.prof18.feedflow.desktop.e2e.harness.scrollToTag
import com.prof18.feedflow.desktop.e2e.harness.sidebarCount
import com.prof18.feedflow.desktop.e2e.harness.sidebarRow
import com.prof18.feedflow.desktop.e2e.harness.visibleArticleRows
import com.prof18.feedflow.desktop.settings.blocked.BlockedWordsE2eIds
import com.prof18.feedflow.desktop.testing.FeedFormE2eIds
import org.junit.Rule
import org.junit.Test
import java.awt.event.KeyEvent
import java.net.URLEncoder
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DesktopOnlyFlowsTest {

    @get:Rule
    val e2e = DesktopE2eRule()

    /**
     * settings search field and results: desktop settings/search/SettingsSearchSidebar.kt:52-159
     * (SETTINGS_SEARCH_FIELD_TAG, SETTINGS_SEARCH_RESULTS_TAG, SETTINGS_SEARCH_CLEAR_TAG); the reportIssueButton
     * row is indexed in settings/search/SettingsSearchIndex.kt.
     *
     * While a query is active the sidebar lists results instead of panes, so the flow checks the About pane
     * by its heading. The row highlight (SettingsSearchHighlight.kt) is a timed tint with no semantics, so it
     * is not asserted.
     */
    @Test
    fun `DSK-001 settings search`() {
        val flow = e2e.start(Seed.ContentRich)
        flow.awaitText(SEED_NEWEST_TITLE)

        flow.openSettings(flow.strings.settingsAppTitle)
        val settings = flow.strings.settingsTitle
        flow.typeInto(flow.awaitTagIn(settings, SEARCH_FIELD), flow.strings.reportIssueButton)
        val results = flow.awaitTagIn(settings, SEARCH_RESULTS)
        val result = flow.await("the Report issue result") {
            flow.nodesIn(settings).firstOrNull { node ->
                node.isOnScreen && node.role == "Button" && flow.strings.reportIssueButton in node.texts &&
                    node.bounds.x < results.bounds.x + results.bounds.width
            }
        }
        flow.click(result)
        flow.awaitTextIn(settings, flow.strings.settingsAboutAndHelp)
        flow.scrollInWindow(settings, "the Report issue row") {
            it.role == "Button" && flow.strings.reportIssueButton in it.texts
        }
        flow.click(flow.awaitTagIn(settings, SEARCH_CLEAR))
        flow.await("the query to clear") {
            flow.awaitTagIn(settings, SEARCH_FIELD).takeIf { it.editableText.isNullOrEmpty() }
        }
    }

    /**
     * The menu-bar shortcuts (Add feed, next and previous article, open in browser, sidebar) live in the
     * native macOS menu bar, which Spectre's synthetic keys do not reach (FACT shortcuts). All steps are
     * DEFERRED under T10.8; the flow checks the reader's in-window Next and Previous buttons, which back
     * the same Article menu actions.
     */
    @Test
    fun `DSK-002 menu-bar shortcuts`() {
        val flow = e2e.start(Seed.ContentRich)
        flow.awaitText(SEED_NEWEST_TITLE)

        flow.openArticle(NEWEST_ID)
        flow.awaitReaderTitle(SEED_NEWEST_TITLE)
        flow.click(flow.awaitContentDescription(flow.strings.nextArticle))
        flow.await("another article in the reader") {
            flow.nodes().firstOrNull { it.isSelected && it.testTag?.startsWith("article_row_") == true }
                ?.takeIf { SEED_NEWEST_TITLE !in it.texts }
        }
    }

    /**
     * Feed tree keyboard: desktop home/drawer/DesktopFeedTreeKeyboard.kt (Down and Up move focus only).
     * Activation is the row's own key handling: Enter on a focused, clickable row.
     */
    @Test
    fun `DSK-003 feed tree keyboard navigation`() {
        val flow = e2e.start(Seed.ContentRich)
        flow.awaitText(SEED_NEWEST_TITLE)

        flow.clickSidebar(ANDROID_CENTRAL)
        val rows = flow.treeRows()
        val start = rows.indexOf(ANDROID_CENTRAL)
        flow.key(KeyEvent.VK_DOWN)
        flow.awaitFocusedRow(rows[start + 1])
        flow.key(KeyEvent.VK_DOWN)
        flow.awaitFocusedRow(rows[start + 2])
        flow.key(KeyEvent.VK_UP)
        val target = rows[start + 1]
        flow.awaitFocusedRow(target)
        assertTrue(flow.sidebarRow(ANDROID_CENTRAL).isSelected)

        flow.key(KeyEvent.VK_ENTER)
        flow.await("'$target' selected") { flow.sidebarRow(target).takeIf { it.isSelected } }
        flow.await("the articles of '$target'") {
            flow.visibleArticleRows().takeIf { rows -> rows.isNotEmpty() && rows.all { target in it.texts } }
        }
    }

    // second-instance activation: desktop startup/InstanceActivation.kt and startup/AddFeedLinkInbox.kt
    @Test
    fun `DSK-004 second-instance add-feed link`() {
        val flow = e2e.start(Seed.Empty)
        flow.awaitText(flow.strings.emptyFeedMessage)

        val feedUrl = flow.fixtureUrl(FIXTURE_FEED_PATH)
        val exit = flow.launchSecondInstance(listOf("feedflow://add?url=" + URLEncoder.encode(feedUrl, Charsets.UTF_8)))
        assertEquals(0, exit)
        flow.awaitWindow(flow.strings.addFeed)
        flow.await("the pre-filled feed URL") {
            flow.nodesIn(flow.strings.addFeed).firstOrNull {
                it.testTag == FeedFormE2eIds.ADD_FEED_URL_INPUT && it.editableText == feedUrl
            }
        }
    }

    // report issue: desktop settings/AboutPane.kt:74 (reportIssueButton, openDesktopMailSafely)
    @Test
    fun `DSK-005 report issue mail`() {
        val flow = e2e.start(Seed.ContentRich)
        flow.awaitText(SEED_NEWEST_TITLE)

        flow.openSettings(flow.strings.settingsAboutAndHelp)
        flow.click(
            flow.scrollInWindow(flow.strings.settingsTitle, "the Report issue button") {
                it.role == "Button" && flow.strings.reportIssueButton in it.texts
            },
        )
        flow.awaitOpenedUri { it.startsWith("mailto:") }
    }

    /**
     * Markdown reader: desktop reaadermode/DesktopReaderContent.kt (buildReaderModeMarkdown) and
     * DesktopReaderMarkdownRenderer.kt. The reader-mode seed stores the article as Markdown on desktop,
     * the format the desktop reader caches, so the paragraph must render as text and not as source.
     * Jewel's Markdown renderer exposes an inline image to accessibility by its Markdown source, so the
     * image is found by its alt text in a node of its own.
     */
    @Test
    fun `DSK-006 Markdown reader rendering`() {
        val flow = e2e.start(Seed.ReaderMode)

        flow.openArticle(READER_SUCCESS_ID)
        flow.awaitReaderTitle(READER_SUCCESS_TITLE)
        val paragraph = flow.awaitText(READER_PARAGRAPH)
        val image = flow.await("the inline image") {
            flow.nodes().firstOrNull { node -> node.texts.any { it.trim().startsWith("![$READER_IMAGE_ALT](") } }
        }
        assertTrue(image.key != paragraph.key)
        assertTrue(flow.nodes().none { node -> node.texts.any { "<article>" in it || "<img" in it } })
    }

    /**
     * Empty category: desktop home/DesktopHomeScreenContent.kt (EmptyTimeline, isCategoryWithoutFeeds) and
     * home/drawer/DesktopDrawerFeedSourcesByCategories.kt (showDisclosure). The content-rich seed has a
     * category with no feeds.
     */
    @Test
    fun `DSK-007 empty category state`() {
        val flow = e2e.start(Seed.ContentRich)
        flow.awaitText(SEED_NEWEST_TITLE)

        flow.awaitText(flow.strings.emptyCategoryHint)
        flow.clickSidebar(EMPTY_CATEGORY)
        flow.awaitText(flow.strings.emptyCategoryMessage)
        flow.awaitText(flow.strings.addFeed)
        flow.assertAbsent(flow.strings.refreshFeeds)
        val disclosures = setOf(
            flow.strings.desktopCollapseFeedCategory(EMPTY_CATEGORY),
            flow.strings.desktopExpandFeedCategory(EMPTY_CATEGORY),
        )
        assertTrue(flow.nodes().none { node -> node.contentDescriptions.any { it in disclosures } })
    }

    /**
     * Close shortcut: desktop ui/components/DesktopDialogWindow.kt (onPreviewKeyEvent with
     * isWindowCloseShortcut). Cmd+W closes the focused secondary window and leaves the main window open.
     */
    @Test
    fun `DSK-008 Cmd+W closes Settings and Add feed and keeps the main window`() {
        val flow = e2e.start(Seed.ContentRich)
        flow.awaitText(SEED_NEWEST_TITLE)

        flow.openSettings(flow.strings.settingsFeedListTitle)
        flow.pressCloseShortcut()
        flow.awaitWindowGone(flow.strings.settingsTitle)

        flow.openAddFeed()
        flow.pressCloseShortcut()
        flow.awaitWindowGone(flow.strings.addFeed)

        assertTrue(flow.windows().any { it.title == flow.strings.appName && it.isShowing })
        flow.awaitText(SEED_NEWEST_TITLE)
    }

    @Test
    fun `DSK-009 Escape in Settings goes back and keeps Settings open`() {
        val flow = e2e.start(Seed.ContentRich)
        flow.awaitText(SEED_NEWEST_TITLE)

        flow.openSettings(flow.strings.feedsTitle)
        flow.clickIn(flow.strings.settingsTitle, flow.strings.settingsBlockedWords)
        flow.awaitTag(BlockedWordsE2eIds.INPUT)

        flow.key(KeyEvent.VK_ESCAPE)
        flow.awaitTagGone(BlockedWordsE2eIds.INPUT)
        flow.awaitText(flow.strings.settingsBlockedWords)
        flow.awaitWindow(flow.strings.settingsTitle)

        flow.key(KeyEvent.VK_ESCAPE)
        flow.awaitWindow(flow.strings.settingsTitle)
        flow.awaitText(flow.strings.settingsBlockedWords)

        flow.closeWindow(flow.strings.settingsTitle)
    }

    /**
     * Reader and article list keyboard: desktop reaadermode/ReaderKeyboardScroll.kt (Page Down, Home),
     * ReaderModeScreen.desktop.kt (Escape) and ui/components/DesktopArticleList.kt (focusArticleId, Up, Home).
     * Up opens the previous article in the reader on key release while focus stays in the list; Enter then moves
     * focus into the reader.
     * The long cached article is the one seed article taller than the 1280x800 reader.
     */
    @Test
    fun `DSK-010 reader and article list keyboard`() {
        val flow = e2e.start(Seed.ReaderMode)
        val firstRow = flow.awaitTagPrefix("article_row_").minBy { it.bounds.y }.testTag
        // Nothing has focus after launch, and the arrow keys still reach the list without a click.
        flow.key(KeyEvent.VK_DOWN)
        flow.awaitFocusedArticleRow("the top article row focused without a click") { it == firstRow }

        flow.openArticle(READER_LONG_ID)
        flow.awaitText(READER_LONG_PARAGRAPH, exact = false)
        val titleY = flow.awaitReaderTitle(READER_LONG_TITLE).bounds.y
        flow.key(KeyEvent.VK_PAGE_DOWN)
        flow.await("the reader scrolled down") {
            flow.readerTitle()?.takeIf { !it.isOnScreen || it.bounds.y < titleY }
        }
        flow.key(KeyEvent.VK_HOME)
        flow.await("the reader back at the top") {
            flow.readerTitle()?.takeIf { it.isOnScreen && it.bounds.y == titleY }
        }

        flow.key(KeyEvent.VK_ESCAPE)
        val openRow = flow.articleRow(READER_LONG_ID)
        flow.awaitFocusedArticleRow("the open article's row focused") { it == openRow }
        flow.key(KeyEvent.VK_UP)
        val previousRow = flow.articleRow(READER_FALLBACK_ID)
        flow.awaitFocusedArticleRow("the previous article row focused") { it == previousRow }
        val listRight = flow.nodesWithTagPrefix("article_row_").maxOf { it.bounds.x + it.bounds.width }
        flow.await("the previous article open in the reader") {
            flow.nodes().firstOrNull {
                it.isOnScreen && it.texts == listOf(READER_FALLBACK_TITLE) && it.bounds.x >= listRight
            }
        }
        flow.awaitFocusedArticleRow("focus kept in the article list") { it == previousRow }
        flow.key(KeyEvent.VK_ENTER)
        flow.await("focus moved into the reader") {
            Unit.takeIf { flow.nodes().none { it.isFocused && it.testTag?.startsWith("article_row_") == true } }
        }
        flow.key(KeyEvent.VK_ESCAPE)
        flow.awaitFocusedArticleRow("focus back on the previous article's row") { it == previousRow }
        flow.key(KeyEvent.VK_HOME)
        flow.awaitFocusedArticleRow("the first article row focused") { it == firstRow }
    }

    /**
     * The seed marks rows as read on scroll, so opening the article can lower the count by more than one:
     * the toggle is checked against the count after opening.
     */
    @Test
    fun `DSK-011 mark the open article as unread from the reader`() {
        val flow = e2e.start(Seed.ReaderMode)
        flow.scrollToTag(flow.articleRow(READER_LONG_ID))
        fun unread() = flow.sidebarCount(flow.strings.drawerTitleTimeline)?.toIntOrNull() ?: 0
        val before = unread()
        flow.openArticle(READER_LONG_ID)
        flow.awaitText(READER_LONG_PARAGRAPH, exact = false)
        val afterOpening = flow.await("a lower unread count after opening") { unread().takeIf { it < before } }

        flow.clickReaderButton(flow.strings.moreOptionsButtonContentDescription)
        flow.clickMenuItem(flow.strings.menuMarkAsUnread)

        flow.await("one more unread article") { unread().takeIf { it == afterOpening + 1 } }
        flow.awaitReaderTitle(READER_LONG_TITLE)
        flow.clickReaderButton(flow.strings.moreOptionsButtonContentDescription)
        flow.awaitText(flow.strings.menuMarkAsRead)
    }

    private fun com.prof18.feedflow.desktop.e2e.harness.Flow.readerTitle() =
        nodes().firstOrNull { it.texts == listOf(READER_LONG_TITLE) && it.key.startsWith(MAIN_WINDOW_KEY) }

    private fun com.prof18.feedflow.desktop.e2e.harness.Flow.awaitFocusedArticleRow(
        what: String,
        matches: (String) -> Boolean,
    ) {
        await(what) {
            nodes().firstOrNull { node ->
                node.isFocused && node.testTag?.let { it.startsWith("article_row_") && matches(it) } == true
            }
        }
    }

    /**
     * Collapsible `<details>`: desktop reaadermode/DetailsProcessorExtension.kt and DetailsRendererExtension.kt.
     * The seeded feed content is HTML, so the flow also covers Klead's conversion to Markdown.
     */
    @Test
    fun `DSK-012 details block expands and collapses`() {
        val flow = e2e.start(Seed.FeedContent)

        flow.openArticle(DETAILS_ARTICLE_ID)
        flow.awaitText(DETAILS_FOLLOWING_PARAGRAPH)
        flow.assertAbsent(DETAILS_BODY)

        flow.click(DETAILS_SUMMARY)
        flow.awaitText(DETAILS_BODY)
        flow.key(KeyEvent.VK_ENTER)
        flow.awaitGone(DETAILS_BODY)
        flow.awaitText(DETAILS_FOLLOWING_PARAGRAPH)
    }

    private fun com.prof18.feedflow.desktop.e2e.harness.Flow.treeRows(): List<String> =
        nodes().filter { it.role == "Tab" && it.key.startsWith("window:1:0:") && it.isOnScreen }
            .sortedBy { it.bounds.y }
            .map { it.texts.first() }

    private fun com.prof18.feedflow.desktop.e2e.harness.Flow.awaitFocusedRow(name: String) {
        await("sidebar row '$name' focused") {
            nodes().firstOrNull { it.role == "Tab" && it.texts.firstOrNull() == name && it.isFocused }
        }
    }

    private companion object {
        const val SEARCH_FIELD = "settings-search-field"
        const val SEARCH_RESULTS = "settings-search-results"
        const val SEARCH_CLEAR = "settings-search-clear"
        const val NEWEST_ID = "e2e-article-newest-unread"
        const val ANDROID_CENTRAL = "Android Central RSS Feed"
        const val EMPTY_CATEGORY = "Empty Category"
        const val READER_SUCCESS_ID = "e2e-article-reader-success"
        const val READER_SUCCESS_TITLE = "E2E Reader Mode Success Article: Interstitium"
        const val READER_PARAGRAPH = "E2E cached reader content loaded from the seed fixture."
        const val READER_IMAGE_ALT = "E2E reader image"
        const val READER_LONG_ID = "e2e-article-reader-long"
        const val READER_FALLBACK_ID = "e2e-article-reader-fallback"
        const val READER_FALLBACK_TITLE = "E2E Reader Mode Fallback Article: The Witcher 3"
        const val DETAILS_ARTICLE_ID = "e2e-article-feed-content-no-url"
        const val DETAILS_SUMMARY = "E2E details summary"
        const val DETAILS_BODY = "E2E details body hidden until the summary is opened."
        const val DETAILS_FOLLOWING_PARAGRAPH = "E2E paragraph after the details block."
        const val MAIN_WINDOW_KEY = "window:1:"
        const val READER_LONG_PARAGRAPH = "E2E long reader filler paragraph 01."
        const val READER_LONG_TITLE = "E2E Reader Mode Long Article: Scroll Retention"
    }
}
