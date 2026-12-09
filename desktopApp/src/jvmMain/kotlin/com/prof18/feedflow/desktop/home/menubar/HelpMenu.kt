package com.prof18.feedflow.desktop.home.menubar

import androidx.compose.runtime.Composable
import androidx.compose.ui.window.MenuBarScope
import com.prof18.feedflow.core.utils.Websites
import com.prof18.feedflow.core.utils.Websites.FEED_FLOW_WEBSITE
import com.prof18.feedflow.core.utils.Websites.TRANSLATION_WEBSITE
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isLinux
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.utils.openDesktopUriSafely

@Composable
internal fun MenuBarScope.HelpMenu(
    isMacOS: Boolean,
    callbacks: HelpMenuCallbacks,
) {
    Menu(LocalFeedFlowStrings.current.settingsHelpTitle, mnemonic = 'H') {
        Item(
            text = LocalFeedFlowStrings.current.aboutMenuFaq,
            onClick = { openDesktopUriSafely(Websites.faqUrl(java.util.Locale.getDefault().language)) },
        )

        Item(
            text = LocalFeedFlowStrings.current.reportIssueButton,
            onClick = callbacks.onBugReportClick,
        )

        Separator()

        Item(
            text = LocalFeedFlowStrings.current.openWebsiteButton,
            onClick = { openDesktopUriSafely(FEED_FLOW_WEBSITE) },
        )

        Item(
            text = LocalFeedFlowStrings.current.aboutMenuContributeTranslations,
            onClick = { openDesktopUriSafely(TRANSLATION_WEBSITE) },
        )

        if (getDesktopOS().isLinux()) {
            Separator()

            Item(
                text = LocalFeedFlowStrings.current.supportTheProject,
                onClick = {
                    openDesktopUriSafely("https://www.paypal.me/MarcoGomiero")
                },
            )
        }

        if (!isMacOS) {
            Separator()

            Item(
                text = LocalFeedFlowStrings.current.helpMenuAboutApp,
                onClick = callbacks.onAboutClick,
            )
        }
    }
}

internal data class HelpMenuCallbacks(
    val onBugReportClick: () -> Unit,
    val onAboutClick: () -> Unit,
)
