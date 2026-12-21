package com.prof18.feedflow.desktop.main

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.desktop.settings.DesktopSettingsCategory
import com.prof18.feedflow.desktop.settings.DesktopSettingsSection

internal enum class DesktopDialogWindowDestination {
    AddFeed,
    EditFeed,
    FeedSuggestions,
    KeyboardShortcuts,
    Settings,
}

internal class DesktopDialogWindowNavigator {
    private val openedWindows = mutableStateMapOf<DesktopDialogWindowDestination, Boolean>()
    var settingsCategory by mutableStateOf(DesktopSettingsCategory.GENERAL)
        private set
    var settingsSection by mutableStateOf<DesktopSettingsSection?>(null)
        private set
    var settingsActivationRequest by mutableIntStateOf(0)
        private set
    var feedSuggestionsActivationRequest by mutableIntStateOf(0)
        private set
    var keyboardShortcutsActivationRequest by mutableIntStateOf(0)
        private set
    var addFeedInitialUrl by mutableStateOf<String?>(null)
        private set
    var addFeedRequestRevision by mutableIntStateOf(0)
        private set
    var isFeedImportRequested by mutableStateOf(false)
        private set
    var requestedAccount by mutableStateOf<SyncAccounts?>(null)
        private set

    fun openSettings(category: DesktopSettingsCategory? = null, section: DesktopSettingsSection? = null) {
        if (category != null) selectSettingsCategory(category)
        if (section != null) settingsSection = section
        settingsActivationRequest++
        open(DesktopDialogWindowDestination.Settings)
    }

    fun openFeedSuggestions() {
        feedSuggestionsActivationRequest++
        open(DesktopDialogWindowDestination.FeedSuggestions)
    }

    fun openKeyboardShortcuts() {
        keyboardShortcutsActivationRequest++
        open(DesktopDialogWindowDestination.KeyboardShortcuts)
    }

    fun openAddFeed(initialUrl: String?) {
        addFeedInitialUrl = initialUrl
        addFeedRequestRevision++
        open(DesktopDialogWindowDestination.AddFeed)
    }

    fun openFeedImport() {
        isFeedImportRequested = true
        openSettings(DesktopSettingsCategory.FEEDS, DesktopSettingsSection.IMPORT_EXPORT)
    }

    fun consumeFeedImportRequest() {
        isFeedImportRequested = false
    }

    fun openAccount(account: SyncAccounts) {
        requestedAccount = account
        openSettings(DesktopSettingsCategory.SYNC, DesktopSettingsSection.ACCOUNTS)
    }

    fun consumeRequestedAccount() {
        requestedAccount = null
    }

    fun selectSettingsCategory(category: DesktopSettingsCategory) {
        settingsCategory = category
        settingsSection = null
    }

    fun selectSettingsSection(section: DesktopSettingsSection?) {
        settingsSection = section
    }

    fun open(destination: DesktopDialogWindowDestination) {
        openedWindows[destination] = true
    }

    fun close(destination: DesktopDialogWindowDestination) {
        openedWindows[destination] = false
        if (destination == DesktopDialogWindowDestination.AddFeed) addFeedInitialUrl = null
    }

    fun isOpen(destination: DesktopDialogWindowDestination): Boolean =
        openedWindows[destination] == true
}

@Composable
internal fun rememberDesktopDialogWindowNavigator(): DesktopDialogWindowNavigator = remember {
    DesktopDialogWindowNavigator()
}

// Secondary windows share the main-window navigator.
@Suppress("CompositionLocalAllowlist")
internal val LocalDesktopDialogWindowNavigator = staticCompositionLocalOf<DesktopDialogWindowNavigator> {
    error("Desktop dialog navigator is not provided")
}
