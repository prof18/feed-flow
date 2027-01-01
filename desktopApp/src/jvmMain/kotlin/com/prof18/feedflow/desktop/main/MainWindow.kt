package com.prof18.feedflow.desktop.main

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.SyncResult
import com.prof18.feedflow.core.utils.DesktopDatabaseErrorState
import com.prof18.feedflow.core.utils.FeedSyncMessageQueue
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.desktop.DesktopConfig
import com.prof18.feedflow.desktop.Home
import com.prof18.feedflow.desktop.ReaderMode
import com.prof18.feedflow.desktop.Search
import com.prof18.feedflow.desktop.addfeed.AddFeedScreen
import com.prof18.feedflow.desktop.di.DI
import com.prof18.feedflow.desktop.editfeed.EditFeedScreen
import com.prof18.feedflow.desktop.feedsuggestions.FeedSuggestionsScreen
import com.prof18.feedflow.desktop.home.DesktopHomeListStateStore
import com.prof18.feedflow.desktop.home.DesktopWorkspaceCommand
import com.prof18.feedflow.desktop.home.HomeScreen
import com.prof18.feedflow.desktop.home.desktopWorkspaceAction
import com.prof18.feedflow.desktop.home.desktopWorkspaceCommandAvailability
import com.prof18.feedflow.desktop.home.menubar.FeedFlowMenuBar
import com.prof18.feedflow.desktop.home.menubar.MenuBarActions
import com.prof18.feedflow.desktop.home.menubar.MenuBarState
import com.prof18.feedflow.desktop.home.rememberDesktopHomeListStateStore
import com.prof18.feedflow.desktop.purchases.PurchaseStore
import com.prof18.feedflow.desktop.reaadermode.ReaderModeScreen
import com.prof18.feedflow.desktop.requestMainWindowActivation
import com.prof18.feedflow.desktop.settings.DesktopSettingsCategory
import com.prof18.feedflow.desktop.settings.DesktopSettingsSection
import com.prof18.feedflow.desktop.settings.SettingsWindow
import com.prof18.feedflow.desktop.shortcuts.KeyboardShortcutsWindow
import com.prof18.feedflow.desktop.startup.addFeedLinkInbox
import com.prof18.feedflow.desktop.testing.MainWindowE2eIds
import com.prof18.feedflow.desktop.tips.TipsViewModel
import com.prof18.feedflow.desktop.toReaderMode
import com.prof18.feedflow.desktop.ui.DesktopFeedbackDuration
import com.prof18.feedflow.desktop.ui.DesktopFeedbackResult
import com.prof18.feedflow.desktop.ui.DesktopFeedbackState
import com.prof18.feedflow.desktop.ui.DesktopFeedbackTone
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.LocalReduceMotion
import com.prof18.feedflow.desktop.ui.components.DesktopDesignTokens
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.desktop.ui.components.MarkAllReadDialog
import com.prof18.feedflow.desktop.ui.components.SnackbarHost
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import com.prof18.feedflow.shared.presentation.HomeViewModel
import com.prof18.feedflow.shared.presentation.ReaderModeViewModel
import com.prof18.feedflow.shared.presentation.model.ArticleListSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.CircularProgressIndicator
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text
import org.koin.compose.viewmodel.koinViewModel
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import kotlin.time.Duration.Companion.seconds

@Suppress("ViewModelForwarding")
@Composable
internal fun FrameWindowScope.MainWindow(
    isDarkTheme: Boolean,
    useOledTheme: Boolean,
    appConfig: DesktopConfig,
    showBackupLoader: Boolean,
    onQuitNow: () -> Unit,
    isMainWindowShowing: Boolean,
) {
    val snackbarHostState = remember { DesktopFeedbackState() }
    val dialogWindowNavigator = rememberDesktopDialogWindowNavigator()

    MainWindowEffects(
        composeWindow = window,
        snackbarHostState = snackbarHostState,
        onOpenAccount = dialogWindowNavigator::openAccount,
    )

    if (showBackupLoader) {
        BackupInProgressScreen(
            isDarkTheme = isDarkTheme,
            useOledTheme = useOledTheme,
            onQuitNow = onQuitNow,
        )
    } else {
        MainWindowContent(
            snackbarHostState = snackbarHostState,
            dialogWindowNavigator = dialogWindowNavigator,
            appConfig = appConfig,
            isMainWindowShowing = isMainWindowShowing,
        )
    }
}

@Composable
internal fun BackupInProgressScreen(
    isDarkTheme: Boolean,
    useOledTheme: Boolean,
    onQuitNow: () -> Unit,
) {
    var showQuitNow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(QUIT_NOW_DELAY)
        showQuitNow = true
    }
    FeedFlowTheme(
        darkTheme = isDarkTheme,
        useOledTheme = useOledTheme,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().background(JewelTheme.globalColors.panelBackground),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
            Text(
                modifier = Modifier.padding(top = DesktopDesignTokens.spaceSection),
                text = LocalFeedFlowStrings.current.feedSyncInProgress,
            )
            if (showQuitNow) {
                OutlinedButton(
                    onClick = onQuitNow,
                    modifier = Modifier.padding(top = DesktopDesignTokens.spaceSection).testTag(QUIT_NOW_TAG),
                ) {
                    Text(LocalFeedFlowStrings.current.desktopQuitNow)
                }
            }
        }
    }
}

@Composable
private fun MainWindowEffects(
    composeWindow: ComposeWindow,
    snackbarHostState: DesktopFeedbackState,
    onOpenAccount: (SyncAccounts) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val flowStrings = LocalFeedFlowStrings.current
    val feedSyncRepo = DI.koin.get<FeedSyncRepository>()
    val messageQueue = DI.koin.get<FeedSyncMessageQueue>()
    val latestOnOpenAccount by rememberUpdatedState(onOpenAccount)

    val listener = remember(feedSyncRepo) {
        object : WindowFocusListener {
            override fun windowGainedFocus(e: WindowEvent) {
                // Do nothing
            }

            override fun windowLostFocus(e: WindowEvent) {
                try {
                    scope.launch {
                        feedSyncRepo.performBackup()
                    }
                } catch (_: Exception) {
                    // Ignore ForgottenCoroutineScopeException when window is closing
                }
            }
        }
    }

    SideEffect(composeWindow.rootPane) {
        if (getDesktopOS().isMacOs()) {
            with(composeWindow.rootPane) {
                putClientProperty("apple.awt.transparentTitleBar", true)
                putClientProperty("apple.awt.fullWindowContent", true)
                putClientProperty("apple.awt.windowTitleVisible", false)
            }
        }
    }

    DisposableEffect(listener) {
        composeWindow.addWindowFocusListener(listener)
        onDispose {
            composeWindow.removeWindowFocusListener(listener)
        }
    }

    LaunchedEffect(messageQueue) {
        // The queue has no buffer: a message waiting for its button must not hold up the next ones.
        fun showAccountMessage(message: String, account: SyncAccounts) = launch {
            val result = snackbarHostState.showFeedback(
                message = message,
                actionLabel = flowStrings.accountsManageButton,
                duration = DesktopFeedbackDuration.Long,
            )
            if (result == DesktopFeedbackResult.ActionPerformed) latestOnOpenAccount(account)
        }
        messageQueue.userMessages.collect { message ->
            if (message is SyncResult.GoogleDriveNeedReAuth) {
                showAccountMessage(flowStrings.googleDriveAuthRetry, SyncAccounts.GOOGLE_DRIVE)
            } else if (message is SyncResult.DropboxNeedReAuth) {
                showAccountMessage(flowStrings.dropboxAuthRetry, SyncAccounts.DROPBOX)
            } else if (message is SyncResult.BackupDamaged) {
                showAccountMessage(flowStrings.cloudBackupDamaged, message.account)
            } else if (message is SyncResult.Error) {
                snackbarHostState.showFeedback(
                    message = flowStrings.errorAccountSync(message.errorCode.code),
                    tone = DesktopFeedbackTone.Error,
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        DesktopDatabaseErrorState.recoveredFileName.collect { recoveredFileName ->
            if (recoveredFileName != null) {
                DesktopDatabaseErrorState.clear()
                snackbarHostState.showFeedback(
                    message = flowStrings.databaseRecoveredFromCorruption,
                    duration = DesktopFeedbackDuration.Long,
                )
            }
        }
    }
}

/** Secondary windows that need nothing from the main window but the navigator. */
@Composable
private fun StandaloneDialogWindows(navigator: DesktopDialogWindowNavigator) {
    if (navigator.isOpen(DesktopDialogWindowDestination.FeedSuggestions)) {
        FeedSuggestionsScreen(
            activationRequest = navigator.feedSuggestionsActivationRequest,
            onCloseRequest = { navigator.close(DesktopDialogWindowDestination.FeedSuggestions) },
        )
    }

    if (navigator.isOpen(DesktopDialogWindowDestination.KeyboardShortcuts)) {
        KeyboardShortcutsWindow(
            activationRequest = navigator.keyboardShortcutsActivationRequest,
            onCloseRequest = { navigator.close(DesktopDialogWindowDestination.KeyboardShortcuts) },
        )
    }
}

@Composable
private fun FrameWindowScope.MainWindowContent(
    snackbarHostState: DesktopFeedbackState,
    dialogWindowNavigator: DesktopDialogWindowNavigator,
    appConfig: DesktopConfig,
    isMainWindowShowing: Boolean,
) {
    val homeViewModel = koinViewModel<HomeViewModel>()
    // Lives here, not in the Settings window, so closing Settings doesn't drop the result of a running purchase.
    val canSellTips = remember { DI.koin.getOrNull<PurchaseStore>() != null }
    val tipsViewModel = if (canSellTips) koinViewModel<TipsViewModel>() else null
    val homeListStateStore = rememberDesktopHomeListStateStore()

    SideEffect(Unit) {
        homeViewModel.onAppLaunch()
    }

    val menuCommands = remember { DesktopMenuCommands() }
    CompositionLocalProvider(
        LocalDesktopMenuCommands provides menuCommands,
    ) {
        val reduceMotionEnabled = LocalReduceMotion.current

        val currentFeedFilter by homeViewModel.currentFeedFilter.collectAsState()
        var pendingMarkAllReadFilter by remember(currentFeedFilter) { mutableStateOf<FeedFilter?>(null) }

        MarkAllReadDialog(
            feedFilter = pendingMarkAllReadFilter,
            onDismiss = { pendingMarkAllReadFilter = null },
            onConfirm = { filter ->
                desktopWorkspaceAction(
                    DesktopWorkspaceCommand.BulkAction,
                    homeViewModel::desktopWorkspaceCommandAvailability,
                ) { homeViewModel.markAllRead(filter) }()
            },
        )

        val pendingAddFeedUrl by addFeedLinkInbox.links.collectAsState()
        SideEffect(pendingAddFeedUrl) {
            pendingAddFeedUrl?.let { feedUrl ->
                dialogWindowNavigator.openAddFeed(feedUrl)
                addFeedLinkInbox.consume(feedUrl)
            }
        }

        if (isMainWindowShowing && dialogWindowNavigator.isOpen(DesktopDialogWindowDestination.AddFeed)) {
            AddFeedScreen(
                onCloseRequest = { dialogWindowNavigator.close(DesktopDialogWindowDestination.AddFeed) },
                onFeedAdded = { homeViewModel.getNewFeeds() },
                initialUrl = dialogWindowNavigator.addFeedInitialUrl,
                requestRevision = dialogWindowNavigator.addFeedRequestRevision,
            )
        }

        if (isMainWindowShowing) StandaloneDialogWindows(dialogWindowNavigator)

        var feedSourceToEdit: FeedSource? by remember { mutableStateOf(null) }

        if (isMainWindowShowing && dialogWindowNavigator.isOpen(DesktopDialogWindowDestination.EditFeed)) {
            EditFeedScreen(
                feedSource = feedSourceToEdit,
                onCloseRequest = {
                    dialogWindowNavigator.close(DesktopDialogWindowDestination.EditFeed)
                    feedSourceToEdit = null
                },
            )
        }

        val isSyncUploadRequired by homeViewModel.isSyncUploadRequired.collectAsState()
        val loadingState by homeViewModel.loadingState.collectAsState()
        val feedOperation by homeViewModel.feedOperationState.collectAsState()
        val commands = desktopWorkspaceCommandAvailability(loadingState, feedOperation)
        if (isMainWindowShowing && dialogWindowNavigator.isOpen(DesktopDialogWindowDestination.Settings)) {
            SettingsWindow(
                navigator = dialogWindowNavigator,
                onCloseRequest = { dialogWindowNavigator.close(DesktopDialogWindowDestination.Settings) },
                triggerFeedFetch = homeViewModel::getNewFeeds,
                onClearOldArticles = desktopWorkspaceAction(
                    DesktopWorkspaceCommand.BulkAction,
                    homeViewModel::desktopWorkspaceCommandAvailability,
                    homeViewModel::deleteOldFeedItemsFromAllFeeds,
                ),
                canClearOldArticles = commands.bulkActionsEnabled,
                tipsViewModel = tipsViewModel,
            )
        }

        val backStack = remember { mutableStateListOf<NavKey>(Home) }
        var listFocusArticleId by remember { mutableStateOf<String?>(null) }
        val navigateBack: () -> Unit = {
            if (backStack.size > 1) {
                backStack.removeLastOrNull()
            }
        }
        val shouldShowWindowSnackbarHost = backStack.lastOrNull() != Home

        CompositionLocalProvider(
            LocalDesktopDialogWindowNavigator provides dialogWindowNavigator,
        ) {
            val onSearch: (() -> Unit)? = if (backStack.lastOrNull() == Home) {
                { backStack.add(Search) }
            } else {
                null
            }
            MainWindowSurface(
                modifier = Modifier.fillMaxSize().testTag(MainWindowE2eIds.SURFACE),
                onSearch = onSearch,
                requestInitialFocus = listFocusArticleId == null,
            ) {
                Box {
                    NavDisplay(
                        backStack = backStack,
                        onBack = navigateBack,
                        transitionSpec = {
                            if (reduceMotionEnabled) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                fadeIn(animationSpec = tween(durationMillis = 150)) togetherWith
                                    fadeOut(animationSpec = tween(durationMillis = 150))
                            }
                        },
                        popTransitionSpec = {
                            if (reduceMotionEnabled) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else {
                                fadeIn(animationSpec = tween(durationMillis = 150)) togetherWith
                                    fadeOut(animationSpec = tween(durationMillis = 150))
                            }
                        },
                        entryProvider = entryProvider {
                            screens(
                                backStack = backStack,
                                navigateBack = navigateBack,
                                listFocusArticleId = { listFocusArticleId },
                                onListFocusArticleIdChange = { listFocusArticleId = it },
                                homeViewModel = homeViewModel,
                                homeListStateStore = homeListStateStore,
                                snackbarHostState = snackbarHostState,
                                dialogWindowNavigator = dialogWindowNavigator,
                                onAccountsRequested = {
                                    dialogWindowNavigator.openSettings(
                                        DesktopSettingsCategory.SYNC,
                                        DesktopSettingsSection.ACCOUNTS,
                                    )
                                },
                                onEditFeedRequested = { feedSource ->
                                    feedSourceToEdit = feedSource
                                    dialogWindowNavigator.open(DesktopDialogWindowDestination.EditFeed)
                                },
                            )
                        },
                    )

                    if (shouldShowWindowSnackbarHost) {
                        SnackbarHost(
                            state = snackbarHostState,
                            modifier = Modifier.align(Alignment.BottomCenter),
                        )
                    }
                }
            }

            if (getDesktopOS().isMacOs()) {
                DisposableEffect(dialogWindowNavigator) {
                    installMacOsAppMenuHandlers(
                        onSettings = {
                            requestMainWindowActivation()
                            dialogWindowNavigator.openSettings()
                        },
                        onAbout = {
                            requestMainWindowActivation()
                            dialogWindowNavigator.openSettings(DesktopSettingsCategory.ABOUT)
                        },
                    )
                    onDispose { uninstallMacOsAppMenuHandlers() }
                }
            }

            FeedFlowMenuBar(
                state = MenuBarState(
                    showDebugMenu = appConfig.appEnvironment.isDebug(),
                    feedFilter = currentFeedFilter,
                    isSyncUploadRequired = isSyncUploadRequired,
                    commands = commands,
                ),
                actions = MenuBarActions(
                    onRefreshClick = desktopWorkspaceAction(
                        DesktopWorkspaceCommand.Refresh,
                        homeViewModel::desktopWorkspaceCommandAvailability,
                        homeViewModel::refreshFeeds,
                    ),
                    onAddFeedClick = {
                        dialogWindowNavigator.open(DesktopDialogWindowDestination.AddFeed)
                    },
                    onMarkAllReadClick = desktopWorkspaceAction(
                        DesktopWorkspaceCommand.BulkAction,
                        homeViewModel::desktopWorkspaceCommandAvailability,
                    ) {
                        pendingMarkAllReadFilter = currentFeedFilter
                    },
                    onImportExportClick = {
                        dialogWindowNavigator.openSettings(
                            DesktopSettingsCategory.FEEDS,
                            DesktopSettingsSection.IMPORT_EXPORT,
                        )
                    },
                    onSettingsClick = {
                        dialogWindowNavigator.openSettings()
                    },
                    onEditFeedClick = { source ->
                        feedSourceToEdit = source
                        dialogWindowNavigator.open(DesktopDialogWindowDestination.EditFeed)
                    },
                    deleteFeeds = {
                        homeViewModel.deleteAllFeeds()
                    },
                    onBackupClick = {
                        homeViewModel.enqueueBackup()
                    },
                    onExitClick = {
                        window.dispatchEvent(WindowEvent(window, WindowEvent.WINDOW_CLOSING))
                    },
                    onFeedSuggestionsClick = {
                        dialogWindowNavigator.openFeedSuggestions()
                    },
                    onAboutClick = {
                        dialogWindowNavigator.openSettings(DesktopSettingsCategory.ABOUT)
                    },
                    onKeyboardShortcutsClick = {
                        dialogWindowNavigator.openKeyboardShortcuts()
                    },
                ),
            )
        }
    }
}

private fun EntryProviderScope<NavKey>.screens(
    backStack: MutableList<NavKey>,
    navigateBack: () -> Unit,
    listFocusArticleId: () -> String?,
    onListFocusArticleIdChange: (String?) -> Unit,
    homeViewModel: HomeViewModel,
    homeListStateStore: DesktopHomeListStateStore,
    snackbarHostState: DesktopFeedbackState,
    dialogWindowNavigator: DesktopDialogWindowNavigator,
    onAccountsRequested: () -> Unit,
    onEditFeedRequested: (FeedSource) -> Unit,
) {
    entry<Home> {
        HomeScreen(
            homeViewModel = homeViewModel,
            listStateStore = homeListStateStore,
            snackbarHostState = snackbarHostState,
            onImportFeedsClick = dialogWindowNavigator::openFeedImport,
            onSearchClick = { backStack.add(Search) },
            onAccountsClick = onAccountsRequested,
            navigateToReaderMode = { feedItemUrlInfo ->
                backStack.add(feedItemUrlInfo.toReaderMode())
            },
            onAddFeedClick = { dialogWindowNavigator.open(DesktopDialogWindowDestination.AddFeed) },
            onEditFeedClick = onEditFeedRequested,
            onFeedSuggestionsClick = {
                dialogWindowNavigator.openFeedSuggestions()
            },
            listFocusArticleId = listFocusArticleId,
            onListFocusArticleIdChange = onListFocusArticleIdChange,
        )
    }

    entry<Search> {
        val readerModeViewModel = koinViewModel<ReaderModeViewModel>()
        val articleReveal by readerModeViewModel.articleRevealState.collectAsState()
        MacOsTitleBarPadding {
            com.prof18.feedflow.desktop.search.SearchScreen(
                navigateBack = navigateBack,
                navigateToReaderMode = { urlInfo ->
                    backStack.add(urlInfo.toReaderMode())
                },
                navigateToEditFeed = onEditFeedRequested,
                revealArticleId = articleReveal?.takeIf { it.source == ArticleListSource.SEARCH }?.articleId,
                onArticleRevealed = { articleReveal?.let(readerModeViewModel::onArticleRevealed) },
            )
        }
    }

    entry<ReaderMode> { route ->
        MacOsTitleBarPadding {
            val feedItemUrlInfo = FeedItemUrlInfo(
                id = route.id,
                url = route.url,
                title = route.title,
                isBookmarked = route.isBookmarked,
                articleOpenMode = ArticleOpenMode.valueOf(route.articleOpenMode),
                commentsUrl = route.commentsUrl,
                imageUrl = route.imageUrl,
                feedSourceTitle = route.feedSourceTitle,
            )
            ReaderModeScreen(
                feedItemUrlInfo = feedItemUrlInfo,
                navigateBack = navigateBack,
                onEscape = { articleId ->
                    if (backStack.getOrNull(backStack.lastIndex - 1) == Home) onListFocusArticleIdChange(articleId)
                    navigateBack()
                },
            )
        }
    }
}

@Composable
private fun MacOsTitleBarPadding(content: @Composable () -> Unit) {
    val topPadding = if (getDesktopOS().isMacOs()) DesktopDesignTokens.spacePanel else 0.dp
    Box(modifier = Modifier.padding(top = topPadding)) {
        content()
    }
}

private val QUIT_NOW_DELAY = 5.seconds
internal const val QUIT_NOW_TAG = "desktop_quit_now"
