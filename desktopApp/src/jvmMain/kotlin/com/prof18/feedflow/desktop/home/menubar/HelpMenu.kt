package com.prof18.feedflow.desktop.home.menubar

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.MenuBarScope
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.Websites
import com.prof18.feedflow.core.utils.Websites.FEED_FLOW_WEBSITE
import com.prof18.feedflow.core.utils.Websites.TRANSLATION_WEBSITE
import com.prof18.feedflow.core.utils.isLinux
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.utils.openDesktopUriSafely

@Composable
internal fun MenuBarScope.HelpMenu(
    os: DesktopOS,
    callbacks: HelpMenuCallbacks,
) {
    val strings = LocalFeedFlowStrings.current
    Menu(strings.settingsHelpTitle, mnemonic = 'H') {
        Item(
            text = strings.keyboardShortcutsTitle,
            onClick = callbacks.onKeyboardShortcutsClick,
        )

        Separator()

        Item(
            text = strings.aboutMenuFaq,
            onClick = { openDesktopUriSafely(Websites.faqUrl(java.util.Locale.getDefault().language)) },
        )

        Item(
            text = strings.reportIssueButton,
            onClick = callbacks.onBugReportClick,
        )

        Separator()

        Item(
            text = strings.openWebsiteButton,
            onClick = { openDesktopUriSafely(FEED_FLOW_WEBSITE) },
        )

        Item(
            text = strings.aboutMenuContributeTranslations,
            onClick = { openDesktopUriSafely(TRANSLATION_WEBSITE) },
        )

        if (os.isLinux()) {
            Separator()

            Item(
                text = strings.supportTheProject,
                onClick = {
                    openDesktopUriSafely("https://www.paypal.me/MarcoGomiero")
                },
            )
        }

        if (!os.isMacOs()) {
            Separator()

            Item(
                text = strings.helpMenuAboutApp,
                onClick = callbacks.onAboutClick,
            )
        }
    }
}

internal data class HelpMenuCallbacks(
    val onBugReportClick: () -> Unit,
    val onAboutClick: () -> Unit,
    val onKeyboardShortcutsClick: () -> Unit,
)
