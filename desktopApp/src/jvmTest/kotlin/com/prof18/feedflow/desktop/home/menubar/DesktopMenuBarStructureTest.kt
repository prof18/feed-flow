package com.prof18.feedflow.desktop.home.menubar

import androidx.compose.runtime.Composable
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.window.MenuBar
import androidx.compose.ui.window.MenuBarScope
import androidx.compose.ui.window.Window
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.desktop.home.DesktopWorkspaceCommandAvailability
import com.prof18.feedflow.desktop.ui.DesktopUiEnvironment
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.i18n.ItFeedFlowStrings
import org.junit.Rule
import org.junit.Test
import javax.swing.JMenu
import javax.swing.JMenuItem
import javax.swing.SwingUtilities
import kotlin.test.assertEquals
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

    private fun render(languageTag: String = "en", menus: @Composable MenuBarScope.() -> Unit): ComposeWindow {
        var nativeWindow: ComposeWindow? = null
        rule.setContent {
            DesktopUiEnvironment(darkTheme = false, currentLanguageTag = languageTag) {
                Window(onCloseRequest = {}, title = EnFeedFlowStrings.appName) {
                    nativeWindow = window
                    MenuBar { menus() }
                }
            }
        }
        rule.waitForIdle()
        return requireNotNull(nativeWindow)
    }

    private fun menuState(isSyncUploadRequired: Boolean = false) = MenuBarState(
        showDebugMenu = false,
        feedFilter = FeedFilter.Timeline,
        isSyncUploadRequired = isSyncUploadRequired,
        commands = DesktopWorkspaceCommandAvailability(),
    )

    private val noActions = MenuBarActions({}, {}, {}, {}, {}, {}, {}, {})
    private val noFeedCallbacks = FeedMenuCallbacks(onAddFeed = {}, onEditFeed = {}, onFeedSuggestionsClick = {})

    private fun items(menu: JMenu): List<JMenuItem> = (0 until menu.itemCount).mapNotNull(menu::getItem)

    private fun itemTexts(menu: JMenu): List<String> = items(menu).map { it.text }
}
