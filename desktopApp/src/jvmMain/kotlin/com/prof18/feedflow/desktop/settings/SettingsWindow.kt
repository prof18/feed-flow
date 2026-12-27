package com.prof18.feedflow.desktop.settings

import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowScope
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.desktop.DesktopConfig
import com.prof18.feedflow.desktop.accounts.AccountDrafts
import com.prof18.feedflow.desktop.accounts.desktopTitle
import com.prof18.feedflow.desktop.accounts.rememberAccountDrafts
import com.prof18.feedflow.desktop.di.DI
import com.prof18.feedflow.desktop.importexport.ImportExportFileAction
import com.prof18.feedflow.desktop.importexport.ImportExportFilePickers
import com.prof18.feedflow.desktop.importexport.ImportExportScreen
import com.prof18.feedflow.desktop.importexport.rememberImportExportFilePickerState
import com.prof18.feedflow.desktop.main.DesktopDialogWindowNavigator
import com.prof18.feedflow.desktop.settings.blocked.BlockedWordDraft
import com.prof18.feedflow.desktop.settings.blocked.BlockedWordsScreen
import com.prof18.feedflow.desktop.settings.blocked.rememberBlockedWordDraft
import com.prof18.feedflow.desktop.settings.search.isSettingsSearchShortcut
import com.prof18.feedflow.desktop.settings.search.settingsSearchIndex
import com.prof18.feedflow.desktop.tips.SupportPane
import com.prof18.feedflow.desktop.tips.TipsViewModel
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.DesktopDialogWindow
import com.prof18.feedflow.shared.data.DesktopHomeSettingsRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.model.SyncPeriod
import com.prof18.feedflow.shared.presentation.AccountsViewModel
import com.prof18.feedflow.shared.presentation.FeedListSettingsViewModel
import com.prof18.feedflow.shared.presentation.ImportExportViewModel
import com.prof18.feedflow.shared.presentation.MenuBarViewModel
import org.koin.compose.viewmodel.koinViewModel

private val SETTINGS_WINDOW_SIZE = DpSize(width = 960.dp, height = 720.dp)
private val SETTINGS_WINDOW_MINIMUM_SIZE = DpSize(width = 680.dp, height = 520.dp)

@Composable
internal fun DesktopSettingsDialog(
    onCloseRequest: () -> Unit,
    activationRequest: Int = 0,
    onPreviewKeyEvent: (KeyEvent) -> Boolean = { false },
    onKeyEvent: (KeyEvent) -> Boolean = { false },
    content: @Composable DialogWindowScope.(Modifier) -> Unit,
) {
    DesktopDialogWindow(
        title = LocalFeedFlowStrings.current.settingsTitle,
        size = SETTINGS_WINDOW_SIZE,
        minimumSize = SETTINGS_WINDOW_MINIMUM_SIZE,
        onCloseRequest = onCloseRequest,
        resizable = true,
        extendBehindTitleBar = true,
        activationRequest = activationRequest,
        modalityType = java.awt.Dialog.ModalityType.MODELESS,
        onPreviewKeyEvent = onPreviewKeyEvent,
        onKeyEvent = onKeyEvent,
    ) { modifier -> content(modifier) }
}

@Composable
internal fun SettingsWindow(
    navigator: DesktopDialogWindowNavigator,
    onCloseRequest: () -> Unit,
    triggerFeedFetch: () -> Unit,
    onClearOldArticles: () -> Unit,
    canClearOldArticles: Boolean,
    tipsViewModel: TipsViewModel?,
) {
    val searchFocusRequester = remember { FocusRequester() }
    val searchState = rememberTextFieldState()
    val isMacOs = remember { getDesktopOS().isMacOs() }
    val accountDrafts = rememberAccountDrafts()
    val blockedWordDraft = rememberBlockedWordDraft()
    val backDispatcher = remember { SettingsBackDispatcher() }
    DesktopSettingsDialog(
        onCloseRequest = onCloseRequest,
        activationRequest = navigator.settingsActivationRequest,
        onPreviewKeyEvent = { event ->
            isSettingsSearchShortcut(event.key, event.type, event.isMetaPressed, event.isCtrlPressed, isMacOs)
                .also { if (it) searchFocusRequester.requestFocus() }
        },
        // Runs after focused controls (an open dropdown, the search field) had their chance.
        onKeyEvent = settingsEscapeKeyHandler(
            searchState = searchState,
            backDispatcher = backDispatcher,
            isMacOs = isMacOs,
            hasUnsavedInput = { accountDrafts.hasUnsavedInput() || blockedWordDraft.field.text.isNotEmpty() },
            onClose = onCloseRequest,
        ),
    ) { modifier ->
        val menuBarViewModel = koinViewModel<MenuBarViewModel>()
        val feedListSettingsViewModel = koinViewModel<FeedListSettingsViewModel>()
        val desktopHomeSettingsRepository = remember { DI.koin.get<DesktopHomeSettingsRepository>() }
        val settingsRepository = remember { DI.koin.get<SettingsRepository>() }
        val readerFonts by settingsRepository.readerFontSettingsState.collectAsState()
        val pickerState = rememberImportExportFilePickerState()
        val importExportViewModel = koinViewModel<ImportExportViewModel>()
        ImportExportFilePickers(window, pickerState, importExportViewModel)
        SideEffect(navigator.isFeedImportRequested) {
            if (navigator.isFeedImportRequested) {
                navigator.consumeFeedImportRequest()
                pickerState.open(ImportExportFileAction.ImportFeeds)
            }
        }
        val settingsState by menuBarViewModel.state.collectAsState()
        val isForceEnglishEnabled by settingsRepository.forceEnglishEnabledFlow.collectAsState()
        val isMultiPaneEnabled by desktopHomeSettingsRepository.isMultiPaneLayoutEnabledFlow.collectAsState()
        val fontSizesState by feedListSettingsViewModel.feedFontSizeState.collectAsState()
        val feedListSettingsState by feedListSettingsViewModel.state.collectAsState()
        val accountsViewModel = koinViewModel<AccountsViewModel>()
        val strings = LocalFeedFlowStrings.current
        val appConfig = remember { DI.koin.get<DesktopConfig>() }
        val supportedAccounts = remember(accountsViewModel) { accountsViewModel.getSupportedAccounts() }
        val currentAccount by accountsViewModel.accountsState.collectAsState()
        // Same rule as FeedListPane's grid switch, which is only shown for these layouts.
        val isGridToggleVisible = feedListSettingsState.feedLayout == FeedLayout.CARD ||
            feedListSettingsState.feedLayout == FeedLayout.BIG_IMAGE
        val searchEntries = remember(strings, supportedAccounts, isGridToggleVisible) {
            settingsSearchIndex(
                strings = strings,
                supportedAccounts = supportedAccounts,
                isCrashReportingAvailable = appConfig.appEnvironment.isRelease(),
                isGridToggleVisible = isGridToggleVisible,
                isSupportVisible = tipsViewModel != null,
            )
        }
        CompositionLocalProvider(LocalSettingsBackDispatcher provides backDispatcher) {
            SettingsContent(
                initialCategory = navigator.settingsCategory,
                sectionKey = navigator.settingsSection?.name,
                onCategorySelected = navigator::selectSettingsCategory,
                onSectionSelected = navigator::selectSettingsSection,
                modifier = modifier,
                searchEntries = searchEntries,
                searchState = searchState,
                searchFocusRequester = searchFocusRequester,
                isSupportVisible = tipsViewModel != null,
            ) { category ->
                when (category) {
                    DesktopSettingsCategory.GENERAL -> GeneralPane(
                        themeMode = settingsState.themeMode,
                        onThemeModeSelected = menuBarViewModel::updateThemeMode,
                        isMultiPaneEnabled = isMultiPaneEnabled,
                        onMultiPaneToggled = desktopHomeSettingsRepository::setMultiPaneLayoutEnabled,
                        isReduceMotionEnabled = settingsState.isReduceMotionEnabled,
                        onReduceMotionToggled = menuBarViewModel::updateReduceMotionEnabled,
                        isForceEnglishEnabled = isForceEnglishEnabled,
                        onForceEnglishToggled = settingsRepository::setForceEnglishEnabled,
                        isHideUnreadCountEnabled = settingsState.isHideUnreadCountEnabled,
                        onHideUnreadCountToggled = menuBarViewModel::updateHideUnreadCount,
                    )
                    DesktopSettingsCategory.SYNC -> SyncCategory(
                        section = navigator.settingsSection,
                        onSectionSelected = navigator::selectSettingsSection,
                        accountDrafts = accountDrafts,
                        requestedAccount = navigator.requestedAccount,
                        onRequestedAccountOpened = navigator::consumeRequestedAccount,
                        currentAccountTitle = currentAccount.desktopTitle(strings),
                        isRefreshFeedsOnLaunchEnabled = settingsState.isRefreshFeedsOnLaunchEnabled,
                        syncPeriod = settingsState.syncPeriod,
                        onRefreshFeedsOnLaunchToggled = menuBarViewModel::updateRefreshFeedsOnLaunch,
                        onSyncPeriodSelected = menuBarViewModel::updateSyncPeriod,
                    )
                    DesktopSettingsCategory.FEED_LIST -> FeedListPane(
                        fontSizesState = fontSizesState,
                        settingsState = feedListSettingsState,
                        feedOrder = settingsState.feedOrder,
                        onFontScaleUpdate = feedListSettingsViewModel::updateFontScale,
                        onFeedLayoutUpdate = feedListSettingsViewModel::updateFeedLayout,
                        onGridLayoutEnabledUpdate = feedListSettingsViewModel::updateGridLayoutEnabled,
                        onHideDescriptionUpdate = feedListSettingsViewModel::updateHideDescription,
                        onHideImagesUpdate = feedListSettingsViewModel::updateHideImages,
                        onHideDateUpdate = feedListSettingsViewModel::updateHideDate,
                        onRemoveTitleFromDescUpdate = feedListSettingsViewModel::updateRemoveTitleFromDescription,
                        onDateFormatUpdate = feedListSettingsViewModel::updateDateFormat,
                        onTimeFormatUpdate = feedListSettingsViewModel::updateTimeFormat,
                        onSwipeActionUpdate = feedListSettingsViewModel::updateSwipeAction,
                        onFeedOrderSelected = menuBarViewModel::updateFeedOrder,
                        onHideUnreadDotUpdate = feedListSettingsViewModel::updateHideUnreadDot,
                        onHideFeedSourceUpdate = feedListSettingsViewModel::updateHideFeedSource,
                        onDescriptionLineLimitUpdate = feedListSettingsViewModel::updateDescriptionLineLimit,
                    )
                    DesktopSettingsCategory.READING -> ReadingPane(
                        articleOpenMode = settingsState.articleOpenMode,
                        isSaveReaderModeContentEnabled = settingsState.isSaveReaderModeContentEnabled,
                        isPrefetchArticleContentEnabled = settingsState.isPrefetchArticleContentEnabled,
                        isMarkReadWhenScrollingEnabled = settingsState.isMarkReadWhenScrollingEnabled,
                        onArticleOpenModeSelected = menuBarViewModel::updateArticleOpenMode,
                        onSaveReaderModeContentToggled = menuBarViewModel::updateSaveReaderModeContent,
                        onPrefetchToggled = menuBarViewModel::updatePrefetchArticleContent,
                        onMarkReadWhenScrollingToggled = menuBarViewModel::updateMarkReadWhenScrolling,
                        readArticlesVisibility = settingsState.readArticlesVisibility,
                        onReadArticlesVisibilitySelected = menuBarViewModel::updateReadArticlesVisibility,
                        readerFontSize = readerFonts.fontSize,
                        readerLineHeight = readerFonts.lineHeight,
                        onReaderFontSizeChanged = settingsRepository::setReaderModeFontSize,
                        onReaderLineHeightChanged = settingsRepository::setReaderModeLineHeight,
                        readerHeadlineFont = readerFonts.headlineFont,
                        readerBodyFont = readerFonts.bodyFont,
                        onReaderHeadlineFontChanged = settingsRepository::setReaderModeHeadlineFont,
                        onReaderBodyFontChanged = settingsRepository::setReaderModeBodyFont,
                        readerTitleFontSize = readerFonts.titleFontSize,
                        onReaderTitleFontSizeChanged = settingsRepository::setReaderModeTitleFontSize,
                    )
                    DesktopSettingsCategory.FEEDS -> FeedsCategory(
                        section = navigator.settingsSection,
                        onSectionSelected = navigator::selectSettingsSection,
                        blockedWordDraft = blockedWordDraft,
                        importExport = {
                            ImportExportScreen(
                                triggerFeedFetch = triggerFeedFetch,
                                pickerState = pickerState,
                                viewModel = importExportViewModel,
                            )
                        },
                    )
                    DesktopSettingsCategory.STORAGE -> StoragePane(
                        autoDeletePeriod = settingsState.autoDeletePeriod,
                        onAutoDeletePeriodSelected = menuBarViewModel::updateAutoDeletePeriod,
                        onClearDownloadedArticles = menuBarViewModel::clearDownloadedArticleContent,
                        downloadedArticlesCleared = menuBarViewModel.downloadedArticlesCleared,
                        onClearOldArticles = onClearOldArticles,
                        canClearOldArticles = canClearOldArticles,
                    )
                    DesktopSettingsCategory.SUPPORT -> tipsViewModel?.let { SupportPane(it) }
                    DesktopSettingsCategory.ABOUT -> AboutPane(
                        isCrashReportingEnabled = settingsState.isCrashReportingEnabled,
                        onCrashReportingToggled = { enabled ->
                            menuBarViewModel.updateCrashReporting(enabled)
                            updateDesktopCrashReporting(enabled)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedsCategory(
    section: DesktopSettingsSection?,
    onSectionSelected: (DesktopSettingsSection?) -> Unit,
    blockedWordDraft: BlockedWordDraft,
    importExport: @Composable () -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    when (section) {
        DesktopSettingsSection.IMPORT_EXPORT -> SettingsSubpage(
            backLabel = strings.feedsTitle,
            onBack = { onSectionSelected(null) },
            content = importExport,
        )
        DesktopSettingsSection.BLOCKED_WORDS -> SettingsSubpage(
            backLabel = strings.feedsTitle,
            onBack = { onSectionSelected(null) },
        ) {
            BlockedWordsScreen(draft = blockedWordDraft)
        }
        else -> FeedsPane(
            onImportExport = { onSectionSelected(DesktopSettingsSection.IMPORT_EXPORT) },
            onBlockedWords = { onSectionSelected(DesktopSettingsSection.BLOCKED_WORDS) },
        )
    }
}

@Composable
private fun SyncCategory(
    section: DesktopSettingsSection?,
    onSectionSelected: (DesktopSettingsSection?) -> Unit,
    accountDrafts: AccountDrafts,
    requestedAccount: SyncAccounts?,
    onRequestedAccountOpened: () -> Unit,
    currentAccountTitle: String,
    isRefreshFeedsOnLaunchEnabled: Boolean,
    syncPeriod: SyncPeriod,
    onRefreshFeedsOnLaunchToggled: (Boolean) -> Unit,
    onSyncPeriodSelected: (SyncPeriod) -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    if (section == DesktopSettingsSection.ACCOUNTS) {
        AccountsPane(
            drafts = accountDrafts,
            onBack = { onSectionSelected(null) },
            backLabel = strings.settingsSyncAndRefresh,
            requestedAccount = requestedAccount,
            onRequestedAccountOpened = onRequestedAccountOpened,
        )
    } else {
        SyncPane(
            currentAccountTitle = currentAccountTitle,
            onAccounts = { onSectionSelected(DesktopSettingsSection.ACCOUNTS) },
            isRefreshFeedsOnLaunchEnabled = isRefreshFeedsOnLaunchEnabled,
            syncPeriod = syncPeriod,
            onRefreshFeedsOnLaunchToggled = onRefreshFeedsOnLaunchToggled,
            onSyncPeriodSelected = onSyncPeriodSelected,
        )
    }
}
