package com.prof18.feedflow.desktop.home.menubar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.MenuBarScope
import androidx.compose.ui.window.Window
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.desktop.home.DesktopWorkspaceCommandAvailability
import com.prof18.feedflow.desktop.main.ArticleMenuCommands
import com.prof18.feedflow.desktop.main.DesktopMenuCommands
import com.prof18.feedflow.desktop.ui.DesktopUiEnvironment
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.i18n.ItFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.MenuBarSettingsState
import org.junit.Rule
import org.junit.Test
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import javax.swing.JMenu
import javax.swing.JMenuItem
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopMenuBarStructureTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `menus show the localized strings`() {
        val window = render(languageTag = "it") {
            FileMenu(DesktopOS.MAC, menuState(), noActions)
            FeedMenu(DesktopOS.MAC, menuState(), noFeedCallbacks)
        }

        SwingUtilities.invokeAndWait {
            val file = itemTexts(window.jMenuBar.getMenu(0))
            assertTrue(ItFeedFlowStrings.refreshFeeds in file, file.toString())
            assertTrue(ItFeedFlowStrings.importExportLabel in file, file.toString())
            assertTrue(ItFeedFlowStrings.addFeed in itemTexts(window.jMenuBar.getMenu(1)))
        }
    }

    @Test
    fun `Linux ends the File menu with Quit`() {
        val window = render { FileMenu(DesktopOS.LINUX, menuState(), noActions) }

        SwingUtilities.invokeAndWait {
            assertEquals(EnFeedFlowStrings.menuQuit, itemTexts(window.jMenuBar.getMenu(0)).last())
        }
    }

    @Test
    fun `Windows ends the File menu with Exit`() {
        val window = render { FileMenu(DesktopOS.WINDOWS, menuState(), noActions) }

        SwingUtilities.invokeAndWait {
            assertEquals(EnFeedFlowStrings.exitMenu, itemTexts(window.jMenuBar.getMenu(0)).last())
        }
    }

    @Test
    fun `Mark all as read lives in the Feed menu with Shift Command A`() {
        val window = render {
            FileMenu(DesktopOS.MAC, menuState(), noActions)
            FeedMenu(DesktopOS.MAC, menuState(), noFeedCallbacks)
        }

        SwingUtilities.invokeAndWait {
            assertFalse(EnFeedFlowStrings.markAllReadButton in itemTexts(window.jMenuBar.getMenu(0)))
            val markAllRead = items(window.jMenuBar.getMenu(1))
                .single { it.text == EnFeedFlowStrings.markAllReadButton }
            val accelerator = requireNotNull(markAllRead.accelerator)
            assertEquals(KeyEvent.VK_A, accelerator.keyCode)
            assertTrue(accelerator.modifiers and InputEvent.META_DOWN_MASK != 0)
            assertTrue(accelerator.modifiers and InputEvent.SHIFT_DOWN_MASK != 0)
        }
    }

    @Test
    fun `Back up now stays visible, follows pending uploads and has no shortcut`() {
        val uploadRequired = mutableStateOf(false)
        val window = render {
            FileMenu(
                DesktopOS.MAC,
                menuState(isSyncUploadRequired = uploadRequired.value),
                noActions,
            )
        }

        SwingUtilities.invokeAndWait {
            val file = items(window.jMenuBar.getMenu(0))
            val backUp = file.single { it.text == EnFeedFlowStrings.triggerFeedSync }
            assertFalse(backUp.isEnabled)
            assertNull(backUp.accelerator)
            assertNull(file.single { it.text == EnFeedFlowStrings.importExportLabel }.accelerator)
        }
        rule.runOnIdle { uploadRequired.value = true }
        rule.waitUntil(timeoutMillis = 5_000L) {
            var enabled = false
            SwingUtilities.invokeAndWait {
                enabled = items(window.jMenuBar.getMenu(0))
                    .single { it.text == EnFeedFlowStrings.triggerFeedSync }.isEnabled
            }
            enabled
        }
    }

    @Test
    fun `sidebar item reads Hide or Show from the sidebar state`() {
        val commands = DesktopMenuCommands().apply {
            toggleSidebar = {}
            isSidebarVisible = true
        }
        val window = render {
            ViewMenu(DesktopOS.MAC, MenuBarSettingsState(), ViewMenuCallbacks({}, {}), commands)
        }

        SwingUtilities.invokeAndWait {
            assertTrue(EnFeedFlowStrings.menuHideSidebar in itemTexts(window.jMenuBar.getMenu(0)))
        }
        rule.runOnIdle { commands.isSidebarVisible = false }
        rule.waitUntil(timeoutMillis = 5_000L) {
            var shown = false
            SwingUtilities.invokeAndWait {
                shown = EnFeedFlowStrings.menuShowSidebar in itemTexts(window.jMenuBar.getMenu(0))
            }
            shown
        }
    }

    @Test
    fun `Article menu toggles the open article between read and unread`() {
        val isRead = mutableStateOf(true)
        val window = render {
            ArticleMenu(
                DesktopOS.MAC,
                articleCommands(isRead = isRead.value, onToggleRead = { isRead.value = !isRead.value }),
            )
        }

        SwingUtilities.invokeAndWait {
            val toggle = items(window.jMenuBar.getMenu(0))
                .singleOrNull { it.text == EnFeedFlowStrings.menuMarkAsUnread }
            assertTrue(toggle != null, "The Article menu must offer Mark as unread")
            val accelerator = requireNotNull(toggle.accelerator)
            assertEquals(KeyEvent.VK_U, accelerator.keyCode)
            assertTrue(accelerator.modifiers and InputEvent.META_DOWN_MASK != 0)
            assertTrue(accelerator.modifiers and InputEvent.SHIFT_DOWN_MASK != 0)
            toggle.doClick()
        }
        awaitMenuItem(window, EnFeedFlowStrings.menuMarkAsRead)
    }

    @Test
    fun `Article menu offers to restore the list while the reader is expanded`() {
        val expanded = mutableStateOf(false)
        val window = render {
            ArticleMenu(DesktopOS.MAC, articleCommands(isReaderFullscreen = expanded.value))
        }

        SwingUtilities.invokeAndWait {
            assertTrue(EnFeedFlowStrings.desktopExpandReader in itemTexts(window.jMenuBar.getMenu(0)))
        }
        rule.runOnIdle { expanded.value = true }
        awaitMenuItem(window, EnFeedFlowStrings.desktopRestoreReaderLayout)
    }

    @Test
    fun `macOS File menu has Close with no accelerator`() {
        val window = render { FileMenu(DesktopOS.MAC, menuState(), noActions) }

        SwingUtilities.invokeAndWait {
            val close = items(window.jMenuBar.getMenu(0)).single { it.text == EnFeedFlowStrings.menuClose }
            // Each window handles Cmd+W itself; a menu accelerator would fire a second close.
            assertNull(close.accelerator)
        }
    }

    @Test
    fun `Windows File menu has no Close`() {
        val window = render { FileMenu(DesktopOS.WINDOWS, menuState(), noActions) }

        SwingUtilities.invokeAndWait {
            assertFalse(EnFeedFlowStrings.menuClose in itemTexts(window.jMenuBar.getMenu(0)))
        }
    }

    @Test
    fun `macOS Window menu ends with Bring all to front`() {
        val window = render { composeWindow -> WindowMenu(composeWindow) }

        SwingUtilities.invokeAndWait {
            assertEquals(
                listOf("Minimize", "Zoom", EnFeedFlowStrings.menuBringAllToFront),
                itemTexts(window.jMenuBar.getMenu(0)),
            )
        }
    }

    @Test
    fun `Help starts with Keyboard shortcuts and opens it`() {
        var opened = false
        val callbacks = HelpMenuCallbacks(
            onBugReportClick = {},
            onAboutClick = {},
            onKeyboardShortcutsClick = { opened = true },
        )
        val window = render { HelpMenu(DesktopOS.WINDOWS, callbacks) }

        SwingUtilities.invokeAndWait {
            val first = items(window.jMenuBar.getMenu(0)).first()
            assertEquals(EnFeedFlowStrings.keyboardShortcutsTitle, first.text)
            assertNull(first.accelerator)
            first.doClick()
        }
        rule.waitUntil(timeoutMillis = 5_000L) { opened }
    }

    private fun render(
        languageTag: String = "en",
        menus: @Composable MenuBarScope.(ComposeWindow) -> Unit,
    ): ComposeWindow {
        var nativeWindow: ComposeWindow? = null
        rule.setContent {
            DesktopUiEnvironment(darkTheme = false, currentLanguageTag = languageTag) {
                Window(onCloseRequest = {}, title = EnFeedFlowStrings.appName) {
                    nativeWindow = window
                    MenuBar { menus(window) }
                }
            }
        }
        rule.waitForIdle()
        return requireNotNull(nativeWindow)
    }

    private fun awaitMenuItem(window: ComposeWindow, text: String) {
        rule.waitUntil(timeoutMillis = 5_000L) {
            var shown = false
            SwingUtilities.invokeAndWait { shown = text in itemTexts(window.jMenuBar.getMenu(0)) }
            shown
        }
    }

    private fun articleCommands(
        isRead: Boolean? = null,
        isReaderFullscreen: Boolean = false,
        onToggleRead: (() -> Unit)? = null,
    ) = ArticleMenuCommands(
        articleId = "article",
        isBookmarked = false,
        isRead = isRead,
        isReaderFullscreen = isReaderFullscreen,
        canNavigatePrevious = false,
        canNavigateNext = false,
        onPrevious = {},
        onNext = {},
        onToggleBookmark = null,
        onToggleRead = onToggleRead,
        onOpenInBrowser = null,
        onCopyLink = null,
        onToggleReaderFullscreen = {},
    )

    private fun menuState(isSyncUploadRequired: Boolean = false) = MenuBarState(
        showDebugMenu = false,
        feedFilter = FeedFilter.Timeline,
        isSyncUploadRequired = isSyncUploadRequired,
        commands = DesktopWorkspaceCommandAvailability(),
    )

    private val noActions = MenuBarActions({}, {}, {}, {}, {}, {}, {}, {})
    private val noFeedCallbacks = FeedMenuCallbacks(
        onAddFeed = {},
        onEditFeed = {},
        onFeedSuggestionsClick = {},
        onMarkAllReadClick = {},
    )

    private fun items(menu: JMenu): List<JMenuItem> = (0 until menu.itemCount).mapNotNull(menu::getItem)

    private fun itemTexts(menu: JMenu): List<String> = items(menu).map { it.text }
}
