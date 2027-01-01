package com.prof18.feedflow.shared.di

import app.cash.sqldelight.db.SqlDriver
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.NSLogWriter
import co.touchlab.kermit.crashlytics.CrashlyticsLogWriter
import com.prof18.feedflow.core.model.FeedFetchTier
import com.prof18.feedflow.core.utils.AppConfig
import com.prof18.feedflow.core.utils.AppEnvironment
import com.prof18.feedflow.core.utils.FEEDFLOW_BROWSER_FALLBACK_HEADERS
import com.prof18.feedflow.core.utils.FEEDFLOW_FALLBACK_USER_AGENT
import com.prof18.feedflow.core.utils.FEEDFLOW_USER_AGENT
import com.prof18.feedflow.core.utils.FeedSyncMessageQueue
import com.prof18.feedflow.core.utils.LiveQueryGate
import com.prof18.feedflow.database.createDatabaseDriver
import com.prof18.feedflow.feedsync.dropbox.DropboxDataSource
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveDataSourceIos
import com.prof18.feedflow.feedsync.googledrive.GoogleDrivePlatformClientIos
import com.prof18.feedflow.feedsync.icloud.ICloudDataSource
import com.prof18.feedflow.feedsync.icloud.ICloudDataSourceImpl
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.i18n.FeedFlowStrings
import com.prof18.feedflow.i18n.feedFlowStrings
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.data.KeychainSettingsWrapper
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.data.saveWidgetDateSettings
import com.prof18.feedflow.shared.domain.BackgroundSyncScheduler
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import com.prof18.feedflow.shared.domain.contentprefetch.BackgroundPrefetchScheduler
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchRepository
import com.prof18.feedflow.shared.domain.contentprefetch.CoroutineBackgroundPrefetchScheduler
import com.prof18.feedflow.shared.domain.feed.RssParserWrapper
import com.prof18.feedflow.shared.domain.feed.RssParserWrapperImpl
import com.prof18.feedflow.shared.domain.feed.SerialFeedFetcherRepository
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpCacheStore
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncIosWorker
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncWorker
import com.prof18.feedflow.shared.domain.feedsync.FeedbinHistorySyncScheduler
import com.prof18.feedflow.shared.domain.feedsync.FeedbinHistorySyncSchedulerIosDesktop
import com.prof18.feedflow.shared.domain.feedsync.PendingCloudChangesManager
import com.prof18.feedflow.shared.domain.model.CurrentOS
import com.prof18.feedflow.shared.domain.network.IosNetworkConnectivity
import com.prof18.feedflow.shared.domain.network.NetworkConnectivity
import com.prof18.feedflow.shared.domain.notification.ArticleNotificationRepository
import com.prof18.feedflow.shared.domain.notification.Notifier
import com.prof18.feedflow.shared.domain.notification.ReadNotificationResolver
import com.prof18.feedflow.shared.domain.opml.OpmlFeedHandler
import com.prof18.feedflow.shared.domain.opml.OpmlFeedHandlerIos
import com.prof18.feedflow.shared.domain.opml.OpmlInput
import com.prof18.feedflow.shared.domain.parser.FeedItemContentFileHandlerIos
import com.prof18.feedflow.shared.domain.recovery.BrowserCapture
import com.prof18.feedflow.shared.domain.recovery.CapturedFeedParser
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.IosWebsiteSessionBridge
import com.prof18.feedflow.shared.domain.recovery.IosWebsiteSessionHttp
import com.prof18.feedflow.shared.domain.recovery.WebsiteProfileCleaner
import com.prof18.feedflow.shared.domain.recovery.WebsiteSessionHttp
import com.prof18.feedflow.shared.domain.recovery.toRecoveryBytes
import com.prof18.feedflow.shared.domain.tts.ReaderSpeechText
import com.prof18.feedflow.shared.domain.widget.WidgetDateSettingsStore
import com.prof18.feedflow.shared.e2e.E2eSeedRunner
import com.prof18.feedflow.shared.logging.GatedLogWriter
import com.prof18.feedflow.shared.presentation.AboutAndSupportSettingsViewModel
import com.prof18.feedflow.shared.presentation.AccountsViewModel
import com.prof18.feedflow.shared.presentation.AddFeedViewModel
import com.prof18.feedflow.shared.presentation.BazquxSyncViewModel
import com.prof18.feedflow.shared.presentation.BlockedWordsViewModel
import com.prof18.feedflow.shared.presentation.ChangeFeedCategoryViewModel
import com.prof18.feedflow.shared.presentation.DeeplinkFeedViewModel
import com.prof18.feedflow.shared.presentation.DropboxSyncViewModel
import com.prof18.feedflow.shared.presentation.EditFeedViewModel
import com.prof18.feedflow.shared.presentation.FeedListSettingsViewModel
import com.prof18.feedflow.shared.presentation.FeedRefreshVerificationViewModel
import com.prof18.feedflow.shared.presentation.FeedSourceListViewModel
import com.prof18.feedflow.shared.presentation.FeedSuggestionsViewModel
import com.prof18.feedflow.shared.presentation.FeedbinSyncViewModel
import com.prof18.feedflow.shared.presentation.FreshRssSyncViewModel
import com.prof18.feedflow.shared.presentation.GoogleDriveSyncViewModel
import com.prof18.feedflow.shared.presentation.HomeViewModel
import com.prof18.feedflow.shared.presentation.ICloudSyncViewModel
import com.prof18.feedflow.shared.presentation.ImportExportViewModel
import com.prof18.feedflow.shared.presentation.MainSettingsViewModel
import com.prof18.feedflow.shared.presentation.MinifluxSyncViewModel
import com.prof18.feedflow.shared.presentation.NotificationsViewModel
import com.prof18.feedflow.shared.presentation.ReaderModeViewModel
import com.prof18.feedflow.shared.presentation.ReadingBehaviorSettingsViewModel
import com.prof18.feedflow.shared.presentation.ReviewViewModel
import com.prof18.feedflow.shared.presentation.SearchViewModel
import com.prof18.feedflow.shared.presentation.SyncAndStorageSettingsViewModel
import com.prof18.feedflow.shared.utils.Telemetry
import com.prof18.feedflow.shared.utils.UserFeedbackReporter
import com.prof18.rssparser.RssParserBuilder
import com.russhwolf.settings.Settings
import org.koin.core.KoinApplication
import org.koin.core.component.KoinComponent
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.parameter.parametersOf
import org.koin.dsl.bind
import org.koin.dsl.module
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSURLSession
import platform.Foundation.NSURLSessionConfiguration
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.UIKit.UIDevice

fun initKoinIos(
    appEnvironment: AppEnvironment,
    languageCode: String?,
    regionCode: String?,
    dropboxDataSource: DropboxDataSource,
    googleDrivePlatformClient: GoogleDrivePlatformClientIos,
    appVersion: String,
    telemetry: Telemetry,
    notifier: Notifier,
    feedUrlProtocolClasses: List<*>,
    isCrashReportingConfigured: () -> Boolean,
    websiteSessionBridge: IosWebsiteSessionBridge? = null,
    websiteProfileCleaner: WebsiteProfileCleaner? = null,
): KoinApplication = initKoin(
    appConfig = AppConfig(
        appEnvironment = appEnvironment,
        isLoggingEnabled = true,
        isDropboxSyncEnabled = true,
        isGoogleDriveSyncEnabled = true,
        isIcloudSyncEnabled = true,
        appVersion = appVersion,
        platformName = UIDevice.currentDevice.systemName(),
        platformVersion = UIDevice.currentDevice.systemVersion,
    ),
    crashReportingLogWriter = GatedLogWriter(
        delegate = CrashlyticsLogWriter(),
        isEnabled = isCrashReportingConfigured,
    ),
    modules = listOf(
        module {
            single { dropboxDataSource }
            single { googleDrivePlatformClient }
            single { telemetry }
            single<Notifier> { notifier }
            single<RssParserWrapper> {
                RssParserWrapperImpl(
                    feedHttpCacheStore = get(),
                    parsers = mapOf(
                        FeedFetchTier.PRIMARY to createRssParser(
                            headers = mapOf("User-Agent" to FEEDFLOW_USER_AGENT),
                            feedUrlProtocolClasses = feedUrlProtocolClasses,
                        )::getRssChannel,
                        FeedFetchTier.LINK_FREE to createRssParser(
                            headers = mapOf("User-Agent" to FEEDFLOW_FALLBACK_USER_AGENT),
                            feedUrlProtocolClasses = feedUrlProtocolClasses,
                        )::getRssChannel,
                        FeedFetchTier.BROWSER to createRssParser(
                            headers = FEEDFLOW_BROWSER_FALLBACK_HEADERS,
                            feedUrlProtocolClasses = feedUrlProtocolClasses,
                        )::getRssChannel,
                    ),
                )
            }
            single<FeedFlowStrings> {
                when {
                    languageCode == null -> EnFeedFlowStrings
                    regionCode == null -> feedFlowStrings[languageCode] ?: EnFeedFlowStrings
                    else -> {
                        val locale = "${languageCode}_$regionCode"
                        feedFlowStrings[locale] ?: feedFlowStrings[languageCode] ?: EnFeedFlowStrings
                    }
                }
            }
        },
    ) + listOfNotNull(
        websiteSessionBridge?.let { recoveryModule(it, feedUrlProtocolClasses) },
        websiteProfileCleaner?.let { cleaner -> module { single<WebsiteProfileCleaner> { cleaner } } },
    ),
).also { koinApplication ->
    // Installs that chose their formats before the widget copy existed
    if (!WidgetDateSettingsStore().hasSavedSettings()) {
        val repository = koinApplication.koin.get<FeedAppearanceSettingsRepository>()
        saveWidgetDateSettings(repository.getDateFormat(), repository.getTimeFormat())
    }
}

// Only the app passes a bridge: tests and extensions never get website recovery
private fun recoveryModule(bridge: IosWebsiteSessionBridge, feedUrlProtocolClasses: List<*>) = module {
    single<WebsiteSessionHttp> { IosWebsiteSessionHttp(bridge, get()) }
    single {
        CapturedFeedParser(
            createRssParser(
                headers = mapOf("User-Agent" to FEEDFLOW_USER_AGENT),
                feedUrlProtocolClasses = feedUrlProtocolClasses,
            )::parse,
        )
    }
}

internal actual fun getPlatformModule(appEnvironment: AppEnvironment): Module = module {
    single<NetworkConnectivity> { IosNetworkConnectivity() }

    single<SqlDriver> {
        createDatabaseDriver(appEnvironment)
    }

    single<FeedbinHistorySyncScheduler> {
        FeedbinHistorySyncSchedulerIosDesktop(
            feedbinRepository = get(),
            dispatcherProvider = get(),
            logger = getWith("FeedbinHistorySyncSchedulerIosDesktop"),
        )
    }

    factory<OpmlFeedHandler> {
        OpmlFeedHandlerIos(
            dispatcherProvider = get(),
        )
    }

    single<Settings> {
        KeychainSettingsWrapper.settings
    }

    single {
        GoogleDriveDataSourceIos(
            platformClient = get(),
            googleDriveSettings = get(),
            logger = getWith("GoogleDriveDataSourceIos"),
            dispatcherProvider = get(),
        )
    }

    single<ICloudDataSource> {
        ICloudDataSourceImpl(
            logger = getWith("ICloudDataSource"),
        )
    }

    factory<FeedSyncWorker> {
        FeedSyncIosWorker(
            dispatcherProvider = get(),
            feedSyncMessageQueue = get(),
            dropboxDataSource = get(),
            googleDriveDataSource = get(),
            iCloudDataSource = get(),
            logger = getWith("FeedSyncIosWorker"),
            feedSyncer = get(),
            pendingCloudChanges = get<PendingCloudChangesManager>(),
            appEnvironment = appEnvironment,
            dropboxSettings = get(),
            googleDriveSettings = get(),
            settingsRepository = get(),
            accountsRepository = get(),
            iCloudSettings = get(),
        )
    }

    viewModel {
        DropboxSyncViewModel(
            logger = getWith("DropboxSyncViewModel"),
            dropboxSettings = get(),
            dropboxDataSource = get(),
            feedSyncRepository = get(),
            dateFormatter = get(),
            feedFetcherRepository = get(),
            feedSyncMessageQueue = get(),
            accountsRepository = get(),
        )
    }

    viewModel {
        GoogleDriveSyncViewModel(
            logger = getWith("GoogleDriveSyncViewModel"),
            googleDriveSettings = get(),
            googleDriveDataSource = get(),
            feedSyncRepository = get(),
            dateFormatter = get(),
            feedFetcherRepository = get(),
            feedSyncMessageQueue = get(),
            accountsRepository = get(),
        )
    }

    factory<CurrentOS> { CurrentOS.Ios }

    single {
        FeedItemContentFileHandlerIos(
            dispatcherProvider = get(),
            logger = getWith("FeedItemContentFileHandlerIos"),
        )
    } bind FeedItemContentFileHandler::class

    factory {
        SerialFeedFetcherRepository(
            dispatcherProvider = get(),
            feedStateRepository = get(),
            gReaderRepository = get(),
            feedbinRepository = get(),
            databaseHelper = get(),
            feedSyncRepository = get(),
            logger = getWith("SerialFeedFetcherRepository"),
            rssChannelMapper = get(),
            dateFormatter = get(),
            feedHttpCacheStore = get(),
            feedAttempt = get(),
            recoveryRepository = get(),
        )
    }

    viewModel {
        ICloudSyncViewModel(
            iCloudSettings = get(),
            dateFormatter = get(),
            accountsRepository = get(),
            feedSyncRepository = get(),
            feedFetcherRepository = get(),
            feedSyncMessageQueue = get(),
            logger = getWith("ICloudSyncViewModel"),
            iCloudDataSource = get(),
        )
    }

    single<BackgroundPrefetchScheduler> {
        CoroutineBackgroundPrefetchScheduler(
            logger = getWith("CoroutineBackgroundPrefetchScheduler"),
            contentPrefetcher = get(),
            dispatcherProvider = get(),
        )
    }

    single<BackgroundSyncScheduler> {
        BackgroundSyncScheduler { }
    }
}

private fun createRssParser(
    headers: Map<String, String>,
    feedUrlProtocolClasses: List<*>,
) = RssParserBuilder(
    nsUrlSession = NSURLSession.sessionWithConfiguration(
        NSURLSessionConfiguration.defaultSessionConfiguration().apply {
            HTTPAdditionalHeaders = headers.toMap<Any?, String>()
            protocolClasses = feedUrlProtocolClasses
        },
    ),
).build()

internal actual fun platformLogWriters(): List<LogWriter> {
    return listOf(
        NSLogWriter(),
    )
}

@Suppress("unused") // Called from Swift
object Deps : KoinComponent {
    fun getHomeViewModel() = getKoin().get<HomeViewModel>()
    fun getFeedSourceListViewModel() = getKoin().get<FeedSourceListViewModel>()
    fun getAddFeedViewModel() = getKoin().get<AddFeedViewModel>()
    fun getFeedSyncMessageQueue() = getKoin().get<FeedSyncMessageQueue>()
    fun getFeedRecoveryCoordinator() = getKoin().get<FeedRecoveryCoordinator>()
    fun getFeedRecoveryRepository() = getKoin().get<FeedRecoveryRepository>()
    fun getFeedRefreshVerificationViewModel() = getKoin().get<FeedRefreshVerificationViewModel>()
    fun browserCapture(url: String, status: Int, contentType: String?, data: NSData): BrowserCapture =
        BrowserCapture(url, status, contentType, data.toRecoveryBytes())
    fun getLogger(tag: String? = null) = getKoin().get<Logger> { parametersOf(tag) }
    fun getImportExportViewModel() = getKoin().get<ImportExportViewModel>()
    fun getMainSettingsViewModel() = getKoin().get<MainSettingsViewModel>()
    fun getFeedListSettingsViewModel() = getKoin().get<FeedListSettingsViewModel>()
    fun getReadingBehaviorSettingsViewModel() = getKoin().get<ReadingBehaviorSettingsViewModel>()
    fun getSyncAndStorageSettingsViewModel() = getKoin().get<SyncAndStorageSettingsViewModel>()
    fun getAboutAndSupportSettingsViewModel() = getKoin().get<AboutAndSupportSettingsViewModel>()
    fun getFeedFlowStrings() = getKoin().get<FeedFlowStrings>()
    fun getStrings() = getKoin().get<FeedFlowStrings>()
    fun getSettingsRepository() = getKoin().get<SettingsRepository>()
    fun getArticleNotificationRepository() = getKoin().get<ArticleNotificationRepository>()
    fun getAudioPlaybackPositionRepository() = getKoin().get<AudioPlaybackPositionRepository>()
    fun getSearchViewModel() = getKoin().get<SearchViewModel>()
    fun getAccountsViewModel() = getKoin().get<AccountsViewModel>()
    fun getDropboxDataSource() = getKoin().get<DropboxDataSource>()
    fun getDropboxSyncViewModel() = getKoin().get<DropboxSyncViewModel>()
    fun getGoogleDriveSyncViewModel() = getKoin().get<GoogleDriveSyncViewModel>()
    fun getFeedSyncRepository() = getKoin().get<FeedSyncRepository>()
    fun getICloudSyncViewModel() = getKoin().get<ICloudSyncViewModel>()
    fun getReaderModeViewModel() = getKoin().get<ReaderModeViewModel>()
    fun getReaderSpeechText() = getKoin().get<ReaderSpeechText>()
    fun getEditFeedViewModel() = getKoin().get<EditFeedViewModel>()
    fun getFreshRssSyncViewModel() = getKoin().get<FreshRssSyncViewModel>()
    fun getMinifluxSyncViewModel() = getKoin().get<MinifluxSyncViewModel>()
    fun getBazquxSyncViewModel() = getKoin().get<BazquxSyncViewModel>()
    fun getDeeplinkFeedViewModel() = getKoin().get<DeeplinkFeedViewModel>()
    fun getReviewViewModel() = getKoin().get<ReviewViewModel>()
    fun getSerialFeedFetcherRepository() = getKoin().get<SerialFeedFetcherRepository>()
    fun getFeedHttpCacheStore() = getKoin().get<FeedHttpCacheStore>()
    fun getNotificationsViewModel() = getKoin().get<NotificationsViewModel>()
    fun getNotifier() = getKoin().get<Notifier>()
    fun getReadNotificationResolver() = getKoin().get<ReadNotificationResolver>()
    fun getBlockedWordsViewModel() = getKoin().get<BlockedWordsViewModel>()
    fun getContentPrefetchManager() = getKoin().get<ContentPrefetchRepository>()
    fun getLiveQueryGate() = getKoin().get<LiveQueryGate>()
    fun getUserFeedbackReporter() = getKoin().get<UserFeedbackReporter>()
    fun getChangeFeedCategoryViewModel() = getKoin().get<ChangeFeedCategoryViewModel>()
    fun getFeedSuggestionsViewModel() = getKoin().get<FeedSuggestionsViewModel>()
    fun getFeedbinSyncViewModel() = getKoin().get<FeedbinSyncViewModel>()
    suspend fun runE2eSeed(
        action: String,
        profileName: String?,
        accountName: String?,
        developmentOpml: String?,
        audioUrl: String? = null,
        verificationFixture: String? = null,
    ): String? =
        runCatching {
            if (verificationFixture != null) {
                check(getKoin().get<AppConfig>().appEnvironment.isDebug()) {
                    "Verification fixtures are debug-only"
                }
                check(action == "reset-and-seed" && profileName == "content-rich") {
                    "Verification fixtures require reset-and-seed with content-rich"
                }
            }
            if (action == ACTION_RESTORE_DEVELOPMENT) {
                val opmlData = requireNotNull(developmentOpml) { "Missing development OPML payload" }
                    .let { NSString.create(string = it).dataUsingEncoding(NSUTF8StringEncoding) ?: NSData() }
                val feedSources = getKoin().get<OpmlFeedHandler>().generateFeedSources(OpmlInput(opmlData))
                getKoin().get<E2eSeedRunner>().resetAndSeedDevelopmentFeeds(feedSources)
            } else {
                getKoin().get<E2eSeedRunner>().run(
                    action = action,
                    profileName = profileName,
                    accountName = accountName,
                    audioUrl = audioUrl,
                )
            }
            verificationFixture?.let { fixture ->
                applyIosVerificationFixture(fixture, getKoin().get(), getFeedRecoveryRepository())
            }
        }.exceptionOrNull()?.message
}

private const val ACTION_RESTORE_DEVELOPMENT = "restore-development"
