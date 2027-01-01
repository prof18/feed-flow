package com.prof18.feedflow.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.prof18.feedflow.android.accounts.AccountsScreen
import com.prof18.feedflow.android.accounts.bazqux.BazquxSyncScreen
import com.prof18.feedflow.android.accounts.dropbox.DropboxSyncActivity
import com.prof18.feedflow.android.accounts.feedbin.FeedbinSyncScreen
import com.prof18.feedflow.android.accounts.freshrss.FreshRssSyncScreen
import com.prof18.feedflow.android.accounts.googledrive.GoogleDriveSyncActivity
import com.prof18.feedflow.android.accounts.miniflux.MinifluxSyncScreen
import com.prof18.feedflow.android.addfeed.AddFeedScreen
import com.prof18.feedflow.android.addfeed.openAddFeedLink
import com.prof18.feedflow.android.audio.AndroidAudioPlayer
import com.prof18.feedflow.android.audio.AudioEpisode
import com.prof18.feedflow.android.audio.AudioPlaybackState
import com.prof18.feedflow.android.audio.NowPlayingIndicator
import com.prof18.feedflow.android.base.BaseThemeActivity
import com.prof18.feedflow.android.editfeed.EditScreen
import com.prof18.feedflow.android.editfeed.toEditFeed
import com.prof18.feedflow.android.editfeed.toFeedSource
import com.prof18.feedflow.android.feedsourcelist.FeedSourceListScreen
import com.prof18.feedflow.android.feedsuggestions.FeedSuggestionsScreen
import com.prof18.feedflow.android.feedverification.FeedVerificationScreen
import com.prof18.feedflow.android.home.HomeScreen
import com.prof18.feedflow.android.readermode.ReaderModeScreen
import com.prof18.feedflow.android.search.SearchScreen
import com.prof18.feedflow.android.settings.SettingsScreen
import com.prof18.feedflow.android.settings.SupportPaywallScreen
import com.prof18.feedflow.android.settings.about.AboutAndSupportScreen
import com.prof18.feedflow.android.settings.about.subpages.AboutScreen
import com.prof18.feedflow.android.settings.about.subpages.LicensesScreen
import com.prof18.feedflow.android.settings.appearance.AppearanceScreen
import com.prof18.feedflow.android.settings.feedlist.FeedListSettingsScreen
import com.prof18.feedflow.android.settings.feeds.BlockedWordsScreen
import com.prof18.feedflow.android.settings.feeds.ImportExportScreen
import com.prof18.feedflow.android.settings.notifications.NotificationsSettingsScreen
import com.prof18.feedflow.android.settings.readingbehavior.ReadingBehaviorScreen
import com.prof18.feedflow.android.settings.storage.StorageScreen
import com.prof18.feedflow.android.settings.sync.SyncAndRefreshScreen
import com.prof18.feedflow.android.settings.widget.WidgetInstanceSettingsScreen
import com.prof18.feedflow.android.settings.widget.WidgetSettingsScreen
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.LocalReduceMotion
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedItemUrlInfo
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.SyncResult
import com.prof18.feedflow.core.model.isReaderMode
import com.prof18.feedflow.core.model.resolveArticleOpenMode
import com.prof18.feedflow.core.utils.AddFeedLinkParser
import com.prof18.feedflow.core.utils.FeedSyncMessageQueue
import com.prof18.feedflow.shared.presentation.DeeplinkFeedViewModel
import com.prof18.feedflow.shared.presentation.EditFeedViewModel
import com.prof18.feedflow.shared.presentation.HomeViewModel
import com.prof18.feedflow.shared.presentation.ReaderModeViewModel
import com.prof18.feedflow.shared.presentation.ReviewViewModel
import com.prof18.feedflow.shared.presentation.ThemeViewModel
import com.prof18.feedflow.shared.presentation.model.DeeplinkFeedState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.compose.viewmodel.koinViewModel

class MainActivity : BaseThemeActivity() {

    private val messageQueue by inject<FeedSyncMessageQueue>()
    private val reviewViewModel by viewModel<ReviewViewModel>()
    private val homeViewModel by viewModel<HomeViewModel>()
    private val browserManager by inject<BrowserManager>()
    private val audioPlayer by inject<AndroidAudioPlayer>()

    private var currentIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val isRestoringBackStackLink = savedInstanceState != null && isBackStackLink(intent.dataString)
        currentIntent = if (isRestoringBackStackLink) null else intent
        homeViewModel.onAppLaunch()

        if (BuildConfig.FLAVOR == "googlePlay") {
            lifecycleScope.launch {
                lifecycle.repeatOnLifecycle(Lifecycle.State.CREATED) {
                    reviewViewModel.canShowReviewDialog.collect { showReview ->
                        if (showReview) {
                            PlayReviewManager.triggerReviewFlow(
                                this@MainActivity,
                                onReviewDone = {
                                    reviewViewModel.onReviewShown()
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        currentIntent = intent
    }

    @Composable
    override fun Content() {
        val readerModeViewModel: ReaderModeViewModel = koinViewModel()
        val deeplinkViewModel: DeeplinkFeedViewModel = koinViewModel()
        val snackbarHostState = remember { SnackbarHostState() }

        val backStack = rememberNavBackStack(Home())
        val flowStrings = LocalFeedFlowStrings.current
        val indicatorState = remember {
            audioPlayer.state.map {
                AudioPlaybackState(
                    episode = it.episode,
                    isPlaying = it.isPlaying,
                    isPreparingSpeech = it.isPreparingSpeech,
                )
            }
                .distinctUntilChanged()
        }
        val audioState by indicatorState.collectAsStateWithLifecycle(initialValue = AudioPlaybackState())
        val scope = rememberCoroutineScope()
        var openingAudioEpisode by remember { mutableStateOf(false) }
        val showNowPlaying = shouldShowNowPlaying(audioState, backStack)
        val onOpenAudioEpisode: (AudioEpisode) -> Unit = { episode ->
            if (!openingAudioEpisode) {
                openingAudioEpisode = true
                scope.launch {
                    try {
                        openAudioEpisode(
                            episode = episode,
                            readerModeViewModel = readerModeViewModel,
                            backStack = backStack,
                            snackbarHostState = snackbarHostState,
                            errorMessage = flowStrings.genericErrorMessage,
                        )
                    } finally {
                        openingAudioEpisode = false
                    }
                }
            }
        }

        val deeplinkState by deeplinkViewModel.deeplinkFeedState.collectAsStateWithLifecycle()

        SideEffect(currentIntent) {
            currentIntent?.let { intent ->
                handleIncomingIntent(intent, backStack, readerModeViewModel, deeplinkViewModel)
            }
        }

        SideEffect(deeplinkState) {
            handleDeepLinkState(
                state = deeplinkState,
                deeplinkViewModel = deeplinkViewModel,
                readerModeViewModel = readerModeViewModel,
                backStack = backStack,
            )
        }

        LaunchedEffect(Unit) {
            // The queue has no buffer: a message waiting for its button must not hold up the next ones.
            fun showAccountMessage(message: String, accountActivity: Class<out Activity>) = launch {
                val result = snackbarHostState.showSnackbar(
                    message = message,
                    actionLabel = flowStrings.accountsManageButton,
                    duration = SnackbarDuration.Long,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    startActivity(Intent(this@MainActivity, accountActivity))
                }
            }
            messageQueue.userMessages.collect { message ->
                if (message is SyncResult.GoogleDriveNeedReAuth) {
                    showAccountMessage(flowStrings.googleDriveAuthRetry, GoogleDriveSyncActivity::class.java)
                } else if (message is SyncResult.DropboxNeedReAuth) {
                    showAccountMessage(flowStrings.dropboxAuthRetry, DropboxSyncActivity::class.java)
                } else if (message is SyncResult.BackupDamaged) {
                    val accountActivity = if (message.account == SyncAccounts.GOOGLE_DRIVE) {
                        GoogleDriveSyncActivity::class.java
                    } else {
                        DropboxSyncActivity::class.java
                    }
                    showAccountMessage(flowStrings.cloudBackupDamaged, accountActivity)
                } else if (message is SyncResult.Error) {
                    snackbarHostState.showSnackbar(
                        message = flowStrings.errorAccountSync(message.errorCode.code),
                    )
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            MainContentLayout(
                snackbarHostState = snackbarHostState,
                nowPlaying = if (showNowPlaying) {
                    {
                        NowPlayingIndicator(
                            state = audioState,
                            onOpenEpisode = onOpenAudioEpisode,
                            onToggle = audioPlayer::togglePlayback,
                            onClose = audioPlayer::close,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .navigationBarsPadding()
                                .imePadding(),
                        )
                    }
                } else {
                    null
                },
            ) {
                FeedFlowNavigation(backStack, readerModeViewModel, onOpenAudioEpisode)
            }
        }
        FeedVerificationScreen()
    }

    private fun handleIncomingIntent(
        intent: Intent,
        backStack: NavBackStack<NavKey>,
        readerModeViewModel: ReaderModeViewModel,
        deeplinkViewModel: DeeplinkFeedViewModel,
    ) {
        if (openAddFeedLink(intent, backStack)) return
        if (intent.action != Intent.ACTION_VIEW) return
        val uri = intent.data
        if (uri?.scheme != "feedflow") return
        when (uri.host) {
            "feed" -> {
                val feedId = uri.pathSegments.firstOrNull()
                if (feedId != null) {
                    readerModeViewModel.setLoading()
                    deeplinkViewModel.getReaderModeUrl(FeedItemId(feedId))
                }
            }
            "feedsourcefilter" -> {
                val feedSourceId = uri.pathSegments.firstOrNull()
                if (feedSourceId != null) {
                    homeViewModel.updateFeedSourceFilter(feedSourceId)
                    backStack.popToRoot()
                }
            }
            "category" -> {
                val categoryId = uri.pathSegments.firstOrNull()
                if (categoryId != null) {
                    homeViewModel.updateCategoryFilter(categoryId)
                    backStack.popToRoot()
                }
            }
        }
    }

    private fun shouldShowNowPlaying(state: AudioPlaybackState, backStack: NavBackStack<NavKey>): Boolean =
        state.episode != null && backStack.lastOrNull() != ReaderMode

    private suspend fun openAudioEpisode(
        episode: AudioEpisode,
        readerModeViewModel: ReaderModeViewModel,
        backStack: NavBackStack<NavKey>,
        snackbarHostState: SnackbarHostState,
        errorMessage: String,
    ) {
        try {
            val info = readerModeViewModel.getAudioEpisodeReaderInfo(FeedItemId(episode.itemId))
            if (audioPlayer.state.value.episode?.itemId != episode.itemId) return
            if (info == null) {
                snackbarHostState.showSnackbar(errorMessage)
                return
            }
            handleArticleOpenMode(info, readerModeViewModel, backStack)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            snackbarHostState.showSnackbar(errorMessage)
        }
    }

    @Suppress("ViewModelForwarding")
    @OptIn(ExperimentalAnimationApi::class)
    @Composable
    private fun FeedFlowNavigation(
        backStack: NavBackStack<NavKey>,
        readerModeViewModel: ReaderModeViewModel,
        onOpenAudioEpisode: (AudioEpisode) -> Unit,
    ) {
        val reduceMotionEnabled = LocalReduceMotion.current
        val navigateBack: () -> Unit = { popBackStackOrFinish(backStack) }
        NavDisplay(
            backStack = backStack,
            onBack = navigateBack,
            transitionSpec = {
                if (reduceMotionEnabled) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    (fadeIn() + slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start)) togetherWith
                        (fadeOut() + slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start))
                }
            },
            popTransitionSpec = {
                if (reduceMotionEnabled) {
                    EnterTransition.None togetherWith ExitTransition.None
                } else {
                    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End) togetherWith
                        slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End)
                }
            },
            predictivePopTransitionSpec = {
                EnterTransition.None togetherWith ExitTransition.None
            },
            entryProvider = entryProvider {
                entry<FeedSuggestions> {
                    FeedSuggestionsScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<Home> { route ->
                    SideEffect(Unit) {
                        val feedId: String? = route.feedSourceId
                        if (!feedId.isNullOrEmpty()) {
                            homeViewModel.updateFeedSourceFilter(feedId)
                        }

                        val categoryId: String? = route.categoryId
                        if (!categoryId.isNullOrEmpty()) {
                            homeViewModel.updateCategoryFilter(categoryId)
                        }
                    }

                    val articleReveal by readerModeViewModel.articleRevealState.collectAsStateWithLifecycle()
                    HomeScreen(
                        homeViewModel = homeViewModel,
                        articleReveal = articleReveal,
                        onArticleRevealed = readerModeViewModel::onArticleRevealed,
                        onSettingsButtonClicked = { backStack.add(Settings) },
                        onAddFeedClick = { backStack.add(AddFeed()) },
                        onImportExportClick = { backStack.add(ImportExport) },
                        navigateToReaderMode = { url ->
                            readerModeViewModel.loadReaderContent(url)
                            backStack.add(ReaderMode)
                        },
                        onSearchClick = { backStack.add(Search) },
                        onAccountsClick = { backStack.add(Accounts) },
                        onEditFeedClick = { feedSource ->
                            backStack.add(feedSource.toEditFeed())
                        },
                        onFeedSuggestionsClick = { backStack.add(FeedSuggestions) },
                        onNavigateToNextFeed = { homeViewModel.onNavigateToNextFeed() },
                    )
                }

                entry<Settings> {
                    SettingsScreen(
                        navigateBack = navigateBack,
                        navigateToFeeds = { backStack.add(FeedList) },
                        navigateToAddFeed = { backStack.add(AddFeed()) },
                        navigateToImportExport = { backStack.add(ImportExport) },
                        navigateToBlockedWords = { backStack.add(BlockedWords) },
                        navigateToSyncAndRefresh = { backStack.add(SyncAndRefresh) },
                        navigateToNotifications = { backStack.add(Notifications) },
                        navigateToStorage = { backStack.add(Storage) },
                        navigateToFeedListSettings = { backStack.add(FeedListSettings) },
                        navigateToReadingBehavior = { backStack.add(ReadingBehavior) },
                        navigateToWidgetSettings = { backStack.add(WidgetSettings) },
                        navigateToAppearance = { backStack.add(Appearance) },
                        navigateToAboutAndSupport = { backStack.add(AboutAndSupport) },
                        navigateToSupportPaywall = { backStack.add(SupportPaywall) },
                    )
                }

                entry<SupportPaywall> {
                    SupportPaywallScreen(
                        onNavigateBack = navigateBack,
                    )
                }

                entry<FeedsAndAccounts> {
                    SideEffect(Unit) { backStack.removeAll { it == FeedsAndAccounts } }
                }

                entry<FeedListSettings> {
                    FeedListSettingsScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<ReadingBehavior> {
                    ReadingBehaviorScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<SyncAndStorage> {
                    SyncAndRefreshScreen(
                        navigateBack = navigateBack,
                        navigateToAccounts = { backStack.add(Accounts) },
                    )
                }

                entry<SyncAndRefresh> {
                    SyncAndRefreshScreen(
                        navigateBack = navigateBack,
                        navigateToAccounts = { backStack.add(Accounts) },
                    )
                }

                entry<Storage> {
                    StorageScreen(navigateBack = navigateBack)
                }

                entry<Appearance> {
                    AppearanceScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<WidgetSettings> {
                    WidgetSettingsScreen(
                        navigateBack = navigateBack,
                        navigateToWidgetInstanceSettings = { appWidgetId ->
                            backStack.add(WidgetInstanceSettings(appWidgetId))
                        },
                    )
                }

                entry<WidgetInstanceSettings> { key ->
                    WidgetInstanceSettingsScreen(
                        appWidgetId = key.appWidgetId,
                        navigateBack = navigateBack,
                        navigateToSyncSettings = { backStack.add(SyncAndRefresh) },
                    )
                }

                entry<AboutAndSupport> {
                    AboutAndSupportScreen(
                        navigateBack = navigateBack,
                        onAboutClick = { backStack.add(About) },
                    )
                }

                entry<AddFeed> { route ->
                    AddFeedScreen(
                        navigateBack = navigateBack,
                        initialUrl = route.initialUrl,
                    )
                }

                entry<FeedList> {
                    FeedSourceListScreen(
                        onAddFeedClick = { backStack.add(AddFeed()) },
                        navigateBack = navigateBack,
                        onEditFeedClick = { feedSource ->
                            backStack.add(feedSource.toEditFeed())
                        },
                    )
                }

                entry<About> {
                    AboutScreen(
                        onBackClick = navigateBack,
                        navigateToLibrariesScreen = { backStack.add(Licenses) },
                    )
                }

                entry<Licenses> {
                    LicensesScreen(
                        onBackClick = navigateBack,
                    )
                }

                entry<ImportExport> {
                    ImportExportScreen(
                        navigateBack = navigateBack,
                        refreshFeeds = {
                            homeViewModel.getNewFeeds()
                        },
                    )
                }

                entry<ReaderMode> {
                    val verificationState by readerModeViewModel.verificationState.collectAsStateWithLifecycle()
                    DisposableEffect(Unit) { onDispose { readerModeViewModel.cancelVerification() } }
                    val readerModeState by readerModeViewModel.readerModeState.collectAsStateWithLifecycle()
                    val fontSettingsState by readerModeViewModel.readerFontSettingsState
                        .collectAsStateWithLifecycle()
                    val canNavigatePrevious by readerModeViewModel.canNavigateToPreviousState
                        .collectAsStateWithLifecycle()
                    val canNavigateNext by readerModeViewModel.canNavigateToNextState
                        .collectAsStateWithLifecycle()

                    val themeViewModel = koinViewModel<ThemeViewModel>()
                    val themeState by themeViewModel.themeState.collectAsStateWithLifecycle()

                    ReaderModeScreen(
                        onOpenAudioEpisode = onOpenAudioEpisode,
                        verificationState = verificationState,
                        verificationAvailable = readerModeViewModel.verificationAvailable,
                        onVerifyWebsite = readerModeViewModel::verifyWebsite,
                        readerModeState = readerModeState,
                        fontSize = fontSettingsState.fontSize,
                        themeMode = themeState,
                        navigateBack = navigateBack,
                        onUpdateFontSize = { newFontSize ->
                            readerModeViewModel.updateFontSize(newFontSize)
                        },
                        lineHeight = fontSettingsState.lineHeight,
                        onUpdateLineHeight = { newLineHeight ->
                            readerModeViewModel.updateLineHeight(newLineHeight)
                        },
                        titleFontSize = fontSettingsState.titleFontSize,
                        onUpdateTitleFontSize = readerModeViewModel::updateTitleFontSize,
                        headlineFont = fontSettingsState.headlineFont,
                        bodyFont = fontSettingsState.bodyFont,
                        onUpdateHeadlineFont = readerModeViewModel::updateHeadlineFont,
                        onUpdateBodyFont = readerModeViewModel::updateBodyFont,
                        onBookmarkClick = { feedItemId: FeedItemId, isBookmarked: Boolean ->
                            readerModeViewModel.updateBookmarkStatus(feedItemId, isBookmarked)
                        },
                        canNavigatePrevious = canNavigatePrevious,
                        canNavigateNext = canNavigateNext,
                        onNavigateToPrevious = {
                            readerModeViewModel.navigateToPreviousArticle()
                        },
                        onNavigateToNext = {
                            readerModeViewModel.navigateToNextArticle()
                        },
                        onToggleContentSource = {
                            readerModeViewModel.toggleContentSource()
                        },
                    )
                }

                entry<Search> {
                    val articleReveal by readerModeViewModel.articleRevealState.collectAsStateWithLifecycle()
                    SearchScreen(
                        navigateBack = navigateBack,
                        articleReveal = articleReveal,
                        onArticleRevealed = readerModeViewModel::onArticleRevealed,
                        navigateToReaderMode = { urlInfo ->
                            readerModeViewModel.loadReaderContent(urlInfo)
                            backStack.add(ReaderMode)
                        },
                        navigateToEditFeed = { feedSource ->
                            backStack.add(feedSource.toEditFeed())
                        },
                    )
                }

                entry<Accounts> {
                    AccountsScreen(
                        navigateBack = navigateBack,
                        navigateToFreshRssSync = { backStack.add(FreshRssSync) },
                        navigateToMinifluxSync = { backStack.add(MinifluxSync) },
                        navigateToBazquxSync = { backStack.add(BazquxSync) },
                        navigateToFeedbinSync = { backStack.add(FeedbinSync) },
                    )
                }

                entry<EditFeed> { route ->
                    val feedSource: FeedSource = route.toFeedSource()
                    val viewModel = koinViewModel<EditFeedViewModel>()

                    SideEffect(feedSource) {
                        viewModel.loadFeedToEdit(feedSource)
                    }

                    EditScreen(
                        viewModel = viewModel,
                        navigateBack = navigateBack,
                    )
                }

                entry<FreshRssSync> {
                    FreshRssSyncScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<MinifluxSync> {
                    MinifluxSyncScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<BazquxSync> {
                    BazquxSyncScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<FeedbinSync> {
                    FeedbinSyncScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<Notifications> {
                    NotificationsSettingsScreen(
                        navigateBack = navigateBack,
                    )
                }

                entry<BlockedWords> {
                    BlockedWordsScreen(
                        navigateBack = navigateBack,
                    )
                }
            },
        )
    }

    private fun popBackStackOrFinish(backStack: NavBackStack<NavKey>) {
        if (backStack.size > 1) {
            backStack.removeLastOrNull()
        } else {
            finish()
        }
    }

    private fun handleDeepLinkState(
        state: DeeplinkFeedState,
        deeplinkViewModel: DeeplinkFeedViewModel,
        readerModeViewModel: ReaderModeViewModel,
        backStack: NavBackStack<NavKey>,
    ) {
        if (state is DeeplinkFeedState.Success) {
            val feedUrlInfo = state.data
            deeplinkViewModel.markAsRead(FeedItemId(feedUrlInfo.id))
            handleArticleOpenMode(feedUrlInfo, readerModeViewModel, backStack)
        }
    }

    private fun handleArticleOpenMode(
        feedUrlInfo: FeedItemUrlInfo,
        readerModeViewModel: ReaderModeViewModel,
        backStack: NavBackStack<NavKey>,
    ) {
        val openMode = feedUrlInfo.resolveArticleOpenMode(browserManager.getArticleOpenMode())
        when {
            openMode.isReaderMode() -> {
                navigateToReaderModeIfNeeded(readerModeViewModel, feedUrlInfo, backStack)
            }
            openMode == ArticleOpenMode.INTERNAL_BROWSER -> {
                browserManager.openWithInAppBrowser(feedUrlInfo.url, this@MainActivity)
            }
            else -> {
                browserManager.openArticleInBrowser(feedUrlInfo.url, this@MainActivity)
            }
        }
    }

    private fun navigateToReaderModeIfNeeded(
        readerModeViewModel: ReaderModeViewModel,
        feedUrlInfo: FeedItemUrlInfo,
        backStack: NavBackStack<NavKey>,
    ) {
        readerModeViewModel.loadReaderContent(feedUrlInfo)
        if (backStack.lastOrNull() != ReaderMode) backStack.add(ReaderMode)
    }
}

/** Returns to Home, the first entry, so a filter picked from a notification is on screen. */
private fun NavBackStack<NavKey>.popToRoot() {
    while (size > 1) removeLastOrNull()
}

/** Opens Add feed pre-filled when [intent] carries an add-feed link. Returns true when it did. */
private fun openAddFeedLink(intent: Intent, backStack: NavBackStack<NavKey>): Boolean {
    val addFeedUrl = intent.takeIf { it.action == Intent.ACTION_VIEW }
        ?.dataString
        ?.let(AddFeedLinkParser::parse)
        ?: return false
    backStack.openAddFeedLink(addFeedUrl, requestId = SystemClock.uptimeMillis())
    return true
}
