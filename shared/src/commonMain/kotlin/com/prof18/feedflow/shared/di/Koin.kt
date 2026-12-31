package com.prof18.feedflow.shared.di

import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.Logger
import co.touchlab.kermit.Severity
import co.touchlab.kermit.StaticConfig
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.domain.FeedSourceLogoRetriever
import com.prof18.feedflow.core.domain.HtmlParser
import com.prof18.feedflow.core.utils.AppConfig
import com.prof18.feedflow.core.utils.AppEnvironment
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.core.utils.FEEDFLOW_READER_FALLBACK_USER_AGENT
import com.prof18.feedflow.core.utils.FEEDFLOW_USER_AGENT
import com.prof18.feedflow.core.utils.FeedSyncMessageQueue
import com.prof18.feedflow.core.utils.LiveQueryGate
import com.prof18.feedflow.core.utils.rejectUnsafeHosts
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.database.di.getFeedSyncModule
import com.prof18.feedflow.feedsync.dropbox.di.dropboxModule
import com.prof18.feedflow.feedsync.feedbin.di.getFeedbinModule
import com.prof18.feedflow.feedsync.googledrive.di.googleDriveModule
import com.prof18.feedflow.feedsync.greader.di.getGReaderModule
import com.prof18.feedflow.feedsync.icloud.ICloudSettings
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.data.ReviewRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.DateFormatterImpl
import com.prof18.feedflow.shared.domain.FeedDateFormatter
import com.prof18.feedflow.shared.domain.HtmlRetriever
import com.prof18.feedflow.shared.domain.KsoupHtmlParser
import com.prof18.feedflow.shared.domain.articlereport.ArticleReporter
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchRepository
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchRepositoryImpl
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetcher
import com.prof18.feedflow.shared.domain.feed.ArticleNavigationRepository
import com.prof18.feedflow.shared.domain.feed.AutoDeleteCleaner
import com.prof18.feedflow.shared.domain.feed.FeedActionsRepository
import com.prof18.feedflow.shared.domain.feed.FeedFetcherRepository
import com.prof18.feedflow.shared.domain.feed.FeedFontSizeRepository
import com.prof18.feedflow.shared.domain.feed.FeedImportExportRepository
import com.prof18.feedflow.shared.domain.feed.FeedSourceLogoRetrieverImpl
import com.prof18.feedflow.shared.domain.feed.FeedSourcesRepository
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feed.FeedUrlRetriever
import com.prof18.feedflow.shared.domain.feed.FeedWidgetRepository
import com.prof18.feedflow.shared.domain.feed.PendingReadStatusActionRetrier
import com.prof18.feedflow.shared.domain.feed.ReaderBacklogDownloader
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpCacheStore
import com.prof18.feedflow.shared.domain.feedcategories.FeedCategoryRepository
import com.prof18.feedflow.shared.domain.feeditem.ArticleContentParser
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentCacheMigration
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentFetcher
import com.prof18.feedflow.shared.domain.feedsync.AccountsRepository
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncer
import com.prof18.feedflow.shared.domain.feedsync.PendingCloudChangesManager
import com.prof18.feedflow.shared.domain.mappers.RssChannelMapper
import com.prof18.feedflow.shared.domain.notification.ArticleNotificationRepository
import com.prof18.feedflow.shared.domain.notification.NotificationRefreshEnabler
import com.prof18.feedflow.shared.domain.notification.ReadNotificationResolver
import com.prof18.feedflow.shared.domain.parser.GoogleNewsUrlResolver
import com.prof18.feedflow.shared.domain.parser.KleadArticleContentParser
import com.prof18.feedflow.shared.domain.parser.readerContentFormat
import com.prof18.feedflow.shared.domain.recovery.FeedAttempt
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryService
import com.prof18.feedflow.shared.domain.recovery.WebsiteSessionHttp
import com.prof18.feedflow.shared.domain.tts.ReaderSpeechText
import com.prof18.feedflow.shared.e2e.E2eSeedRunner
import com.prof18.feedflow.shared.e2e.articleReportHttpClient
import com.prof18.feedflow.shared.presentation.AboutAndSupportSettingsViewModel
import com.prof18.feedflow.shared.presentation.AccountsViewModel
import com.prof18.feedflow.shared.presentation.AddFeedViewModel
import com.prof18.feedflow.shared.presentation.BazquxSyncViewModel
import com.prof18.feedflow.shared.presentation.BlockedWordsViewModel
import com.prof18.feedflow.shared.presentation.ChangeFeedCategoryViewModel
import com.prof18.feedflow.shared.presentation.DeeplinkFeedViewModel
import com.prof18.feedflow.shared.presentation.EditFeedViewModel
import com.prof18.feedflow.shared.presentation.ExtrasSettingsViewModel
import com.prof18.feedflow.shared.presentation.FeedListSettingsViewModel
import com.prof18.feedflow.shared.presentation.FeedRefreshVerificationViewModel
import com.prof18.feedflow.shared.presentation.FeedSourceListViewModel
import com.prof18.feedflow.shared.presentation.FeedSuggestionsViewModel
import com.prof18.feedflow.shared.presentation.FeedbinSyncViewModel
import com.prof18.feedflow.shared.presentation.FreshRssSyncViewModel
import com.prof18.feedflow.shared.presentation.GetNextFeedFilterOrNullUseCase
import com.prof18.feedflow.shared.presentation.HomeViewModel
import com.prof18.feedflow.shared.presentation.ImportExportViewModel
import com.prof18.feedflow.shared.presentation.MainSettingsViewModel
import com.prof18.feedflow.shared.presentation.MenuBarViewModel
import com.prof18.feedflow.shared.presentation.MinifluxSyncViewModel
import com.prof18.feedflow.shared.presentation.NotificationsViewModel
import com.prof18.feedflow.shared.presentation.ReaderModeViewModel
import com.prof18.feedflow.shared.presentation.ReadingBehaviorSettingsViewModel
import com.prof18.feedflow.shared.presentation.ReviewViewModel
import com.prof18.feedflow.shared.presentation.SearchViewModel
import com.prof18.feedflow.shared.presentation.SyncAndStorageSettingsViewModel
import com.prof18.feedflow.shared.utils.UserFeedbackReporter
import com.prof18.feedflow.shared.utils.isMainThread
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.koin.core.KoinApplication
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.parameter.parametersOf
import org.koin.core.qualifier.named
import org.koin.core.scope.Scope
import org.koin.dsl.module
import org.koin.dsl.onClose
import kotlin.time.Clock

fun initKoin(
    appConfig: AppConfig,
    crashReportingLogWriter: LogWriter,
    modules: List<Module>,
    platformSetup: KoinApplication.() -> Unit = {},
): KoinApplication {
    return startKoin {
        modules(getAllModulesModules(appConfig, crashReportingLogWriter, modules))
        platformSetup()
    }
}

internal fun getAllModulesModules(
    appConfig: AppConfig,
    crashReportingLogWriter: LogWriter,
    extraModules: List<Module> = emptyList(),
): List<Module> {
    return extraModules +
        getCoreModule(appConfig) +
        dropboxModule +
        googleDriveModule(appConfig.appEnvironment) +
        getGReaderModule(appConfig.appEnvironment) +
        getFeedbinModule(appConfig.appEnvironment) +
        getLoggingModule(appConfig, crashReportingLogWriter) +
        getPlatformModule(appConfig.appEnvironment) +
        getFeedSyncModule(appConfig.appEnvironment)
}

private fun getLoggingModule(
    appConfig: AppConfig,
    crashReportingLogWriter: LogWriter,
): Module =
    module {
        val loggers = platformLogWriters().toMutableList()
        if (appConfig.appEnvironment.isRelease() && appConfig.isLoggingEnabled) {
            loggers.add(crashReportingLogWriter)
        }

        val minSeverity = if (appConfig.appEnvironment.isRelease()) {
            Severity.Info
        } else {
            Severity.Verbose
        }

        val baseLogger = Logger(
            config = StaticConfig(
                logWriterList = loggers,
                minSeverity = minSeverity,
            ),
            tag = "FeedFlow",
        )
        factory {
            val tag = it.getOrNull<String>()
            if (tag != null) {
                baseLogger.withTag(tag)
            } else {
                baseLogger
            }
        }
    }

private fun getCoreModule(appConfig: AppConfig) = module {
    single { appConfig }
    single<HttpClient>(named("article-report")) {
        articleReportHttpClient(appConfig.appEnvironment, get())
    } onClose { it?.close() }
    single { ArticleReporter(get(named("article-report")), appConfig, get()) } onClose { it?.close() }

    single<Clock> { Clock.System }

    single<DispatcherProvider> {
        object : DispatcherProvider {
            override val main: CoroutineDispatcher = Dispatchers.Main
            override val default: CoroutineDispatcher = Dispatchers.Default
            override val io: CoroutineDispatcher = Dispatchers.IO
        }
    }

    single { LiveQueryGate() }

    single {
        DatabaseHelper(
            sqlDriver = get(),
            backgroundDispatcher = Dispatchers.IO.limitedParallelism(1),
            logger = getWith("DatabaseHelper"),
            liveQueryGate = get(),
        )
    }

    single { ArticleNotificationRepository(databaseHelper = get()) }

    single { ReadNotificationResolver(databaseHelper = get()) }

    factory {
        UserFeedbackReporter(
            appConfig = appConfig,
            accountsRepository = get(),
        )
    }

    single {
        FeedActionsRepository(
            databaseHelper = get(),
            feedSyncRepository = get(),
            gReaderRepository = get(),
            feedbinRepository = get(),
            accountsRepository = get(),
            feedAppearanceSettingsRepository = get(),
            feedStateRepository = get(),
            readerContentFetcher = get(),
            feedItemContentFileHandler = get(),
        )
    }

    single<ArticleContentParser> {
        KleadArticleContentParser(
            contentFormat = readerContentFormat,
            htmlRetriever = get(),
            googleNewsUrlResolver = GoogleNewsUrlResolver(
                client = createHtmlRetrieverClient(FEEDFLOW_READER_FALLBACK_USER_AGENT),
                logger = getWith("GoogleNewsUrlResolver"),
            ),
            logger = getWith("KleadArticleContentParser"),
        )
    }

    factory<HtmlParser> {
        KsoupHtmlParser(
            logger = getWith("KsoupHtmlParser"),
        )
    }

    factory {
        ReaderContentFetcher(
            articleContentParser = get(),
            feedItemContentFileHandler = get(),
            htmlRetriever = get(),
            recoveryRepository = get(),
            coordinator = get(),
            sessionHttp = getOrNull(),
            dateFormatter = get(),
        )
    }

    factory {
        ReaderContentCacheMigration(
            settingsRepository = get(),
            feedItemContentFileHandler = get(),
            logger = getWith("ReaderContentCacheMigration"),
        )
    }

    single {
        ContentPrefetcher(
            logger = getWith("ContentPrefetcher"),
            databaseHelper = get(),
            readerContentFetcher = get(),
        )
    }

    single<ContentPrefetchRepository> {
        ContentPrefetchRepositoryImpl(
            logger = getWith("ContentPrefetchRepository"),
            settingsRepository = get(),
            databaseHelper = get(),
            contentPrefetcher = get(),
            backgroundPrefetchScheduler = get(),
        )
    }

    single {
        PendingReadStatusActionRetrier(
            feedActionsRepository = get(),
        )
    }

    single<DateFormatter> {
        DateFormatterImpl(
            logger = getWith("DateFormatter"),
            clock = get(),
        )
    }

    single {
        val dateFormatter = get<DateFormatter>()
        FeedHttpCacheStore(
            currentTimeMillis = dateFormatter::currentTimeMillis,
            logger = getWith("FeedHttpCacheStore"),
        )
    }

    viewModel {
        HomeViewModel(
            feedActionsRepository = get(),
            feedSourcesRepository = get(),
            settingsRepository = get(),
            feedAppearanceSettingsRepository = get(),
            feedSyncRepository = get(),
            feedFontSizeRepository = get(),
            feedCategoryRepository = get(),
            feedStateRepository = get(),
            feedFetcherRepository = get(),
            getNextFeedFilterOrNullUseCase = get(),
            readerContentCacheMigration = get(),
        )
    }

    viewModel {
        AddFeedViewModel(
            feedSourcesRepository = get(),
            categoryRepository = get(),
            feedStateRepository = get(),
            recoveryService = get(),
            recoveryRepository = get(),
            coordinator = get(),
            notificationRefreshEnabler = get(),
        )
    }

    // Undo and the closing backup must finish after the screen, and its ViewModel on iOS, goes away.
    single(named(FEED_SUGGESTIONS_SCOPE)) {
        CoroutineScope(SupervisorJob() + get<DispatcherProvider>().main)
    } onClose { it?.cancel() }

    viewModel {
        FeedSuggestionsViewModel(
            feedSourcesRepository = get(),
            feedFetcherRepository = get(),
            backgroundScope = get(named(FEED_SUGGESTIONS_SCOPE)),
        )
    }

    viewModel {
        FeedSourceListViewModel(
            feedSourcesRepository = get(),
            feedCategoryRepository = get(),
            feedStateRepository = get(),
            settingsRepository = get(),
            recoveryRepository = get(),
            recoveryService = get(),
            coordinator = get(),
            profileCleaner = getOrNull(),
        )
    }

    viewModel {
        FeedRefreshVerificationViewModel(
            feedSourcesRepository = get(),
            recoveryRepository = get(),
            coordinator = get(),
            recoveryService = get(),
            databaseHelper = get(),
            dateFormatter = get(),
        )
    }

    single {
        SettingsRepository(
            settings = get(),
            isMainThread = if (appConfig.appEnvironment.isDebug()) ::isMainThread else null,
        )
    }

    single { AudioPlaybackPositionRepository(settings = get()) }

    single {
        FeedAppearanceSettingsRepository(
            settings = get(),
        )
    }

    factory {
        ReviewRepository(
            settings = get(),
            databaseHelper = get(),
            appConfig = appConfig,
        )
    }

    viewModel {
        ImportExportViewModel(
            feedImportExportRepository = get(),
            feedStateRepository = get(),
            logger = getWith("ImportExportViewModel"),
            dateFormatter = get(),
        )
    }

    factory {
        RssChannelMapper(
            dateFormatter = get(),
            htmlParser = get(),
            logger = getWith("RssChannelMapper"),
        )
    }

    factory<FeedSourceLogoRetriever> {
        FeedSourceLogoRetrieverImpl(
            htmlRetriever = get(),
            htmlParser = get(),
        )
    }

    viewModel {
        MainSettingsViewModel(
            settingsRepository = get(),
            feedAppearanceSettingsRepository = get(),
        )
    }

    viewModel {
        ExtrasSettingsViewModel(
            settingsRepository = get(),
        )
    }

    viewModel {
        MenuBarViewModel(
            settingsRepository = get(),
            feedAppearanceSettingsRepository = get(),
            feedStateRepository = get(),
            contentPrefetchRepository = get(),
            feedItemContentFileHandler = get(),
            backgroundSyncScheduler = get(),
        )
    }

    viewModel {
        FeedListSettingsViewModel(
            feedAppearanceSettingsRepository = get(),
            fontSizeRepository = get(),
            feedStateRepository = get(),
        )
    }

    viewModel {
        ReadingBehaviorSettingsViewModel(
            settingsRepository = get(),
            feedStateRepository = get(),
        )
    }

    viewModel {
        SyncAndStorageSettingsViewModel(
            settingsRepository = get(),
            feedItemContentFileHandler = get(),
            backgroundSyncScheduler = get(),
        )
    }

    viewModel {
        AboutAndSupportSettingsViewModel(
            settingsRepository = get(),
        )
    }

    viewModel {
        ReviewViewModel(
            reviewRepository = get(),
        )
    }

    viewModel {
        SearchViewModel(
            feedActionsRepository = get(),
            dateFormatter = get(),
            feedAppearanceSettingsRepository = get(),
            feedFontSizeRepository = get(),
            feedStateRepository = get(),
            articleNavigationRepository = get(),
        )
    }

    viewModel {
        BlockedWordsViewModel(
            databaseHelper = get(),
            feedStateRepository = get(),
        )
    }

    viewModel {
        ReaderModeViewModel(
            settingsRepository = get(),
            feedActionsRepository = get(),
            articleContentParser = get(),
            readerContentFetcher = get(),
            feedItemContentFileHandler = get(),
            articleNavigationRepository = get(),
            databaseHelper = get(),
            articleReporter = get(),
            recoveryRepository = get(),
            coordinator = get(),
        )
    }

    single { ReaderSpeechText(dispatcherProvider = get()) }

    factory {
        FeedUrlRetriever(
            htmlParser = get(),
            htmlRetriever = get(),
        )
    }

    single {
        HtmlRetriever(
            logger = getWith("HtmlRetriever"),
            client = createHtmlRetrieverClient(FEEDFLOW_USER_AGENT),
            forbiddenFallbackClient = createHtmlRetrieverClient(FEEDFLOW_READER_FALLBACK_USER_AGENT),
        )
    }

    single {
        FeedSyncRepository(
            syncedDatabaseHelper = get(),
            feedSyncWorker = get(),
            feedSyncAccountRepository = get(),
            feedSyncMessageQueue = get(),
            dropboxSettings = get(),
            logger = getWith("FeedSyncRepository"),
            pendingCloudChanges = get(),
            settingsRepository = get(),
            dispatcherProvider = get(),
        )
    }

    singleOf(::PendingCloudChangesManager)

    factory {
        FeedSyncer(
            syncedDatabaseHelper = get(),
            appDatabaseHelper = get(),
            logger = getWith("FeedSyncer"),
            pendingCloudChanges = get(),
        )
    }

    viewModel {
        AccountsViewModel(
            accountsRepository = get(),
        )
    }

    singleOf(::FeedSyncMessageQueue)

    single {
        AccountsRepository(
            currentOS = get(),
            dropboxSettings = get(),
            googleDriveSettings = get(),
            icloudSettings = get(),
            appConfig = appConfig,
            gReaderRepository = get(),
            networkSettings = get(),
            feedbinRepository = get(),
            databaseHelper = get(),
            settingsRepository = get(),
            dispatcherProvider = get(),
        )
    }

    factoryOf(::FeedCategoryRepository)

    factory {
        ICloudSettings(
            settings = get(),
        )
    }

    viewModel {
        EditFeedViewModel(
            categoryUseCase = get(),
            feedSourcesRepository = get(),
            accountsRepository = get(),
            databaseHelper = get(),
            feedStateRepository = get(),
            recoveryService = get(),
            recoveryRepository = get(),
            coordinator = get(),
            notificationRefreshEnabler = get(),
            settingsRepository = get(),
        )
    }

    viewModel {
        ChangeFeedCategoryViewModel(
            categoryRepository = get(),
            feedSourcesRepository = get(),
            feedStateRepository = get(),
        )
    }

    singleOf(::FeedFontSizeRepository)

    viewModel {
        FreshRssSyncViewModel(
            gReaderRepository = get(),
            accountsRepository = get(),
            dateFormatter = get(),
            feedStateRepository = get(),
            readerBacklogDownloader = get(),
        )
    }

    viewModel {
        MinifluxSyncViewModel(
            gReaderRepository = get(),
            accountsRepository = get(),
            dateFormatter = get(),
            feedStateRepository = get(),
            readerBacklogDownloader = get(),
        )
    }

    viewModel {
        BazquxSyncViewModel(
            gReaderRepository = get(),
            accountsRepository = get(),
            dateFormatter = get(),
            feedStateRepository = get(),
            readerBacklogDownloader = get(),
        )
    }

    viewModel {
        FeedbinSyncViewModel(
            feedbinRepository = get(),
            accountsRepository = get(),
            dateFormatter = get(),
            feedStateRepository = get(),
            feedbinHistorySyncScheduler = get(),
        )
    }

    factory {
        FeedImportExportRepository(
            dispatcherProvider = get(),
            feedSyncRepository = get(),
            accountsRepository = get(),
            gReaderRepository = get(),
            feedbinRepository = get(),
            databaseHelper = get(),
            opmlFeedHandler = get(),
        )
    }

    factory {
        FeedSourcesRepository(
            databaseHelper = get(),
            accountsRepository = get(),
            feedSyncRepository = get(),
            gReaderRepository = get(),
            feedbinRepository = get(),
            dispatcherProvider = get(),
            logger = getWith("FeedSourcesRepository"),
            feedStateRepository = get(),
            feedUrlRetriever = get(),
            feedSourceLogoRetriever = get(),
            rssParserWrapper = get(),
            dateFormatter = get(),
            rssChannelMapper = get(),
            settingsRepository = get(),
            recoveryRepository = get(),
        )
    }

    single {
        ArticleNavigationRepository(feedStateRepository = get())
    }

    single {
        FeedRecoveryRepository(
            databaseHelper = get(),
            settingsRepository = get(),
            supported = getOrNull<WebsiteSessionHttp>() != null,
        )
    }

    single { FeedRecoveryCoordinator(available = getOrNull<WebsiteSessionHttp>() != null) }

    single {
        FeedRecoveryService(
            coordinator = get(),
            recoveryRepository = get(),
            capturedFeedParser = getOrNull(),
            rssChannelMapper = get(),
            feedSourceLogoRetriever = get(),
            databaseHelper = get(),
            feedSyncRepository = get(),
            feedStateRepository = get(),
            accountsRepository = get(),
            dateFormatter = get(),
            logger = getWith("FeedRecoveryService"),
        )
    }

    single {
        FeedAttempt(
            rssParserWrapper = get(),
            recoveryRepository = get(),
            sessionHttp = getOrNull(),
            capturedFeedParser = getOrNull(),
        )
    }

    single {
        FeedStateRepository(
            databaseHelper = get(),
            settingsRepository = get(),
            feedAppearanceSettingsRepository = get(),
            dateFormatter = FeedDateFormatter(get()),
            logger = getWith("FeedStateRepository"),
        )
    }

    single {
        E2eSeedRunner(
            databaseHelper = get(),
            settingsRepository = get(),
            feedAppearanceSettingsRepository = get(),
            feedItemContentFileHandler = get(),
            accountsRepository = get(),
            feedSyncRepository = get(),
            feedStateRepository = get(),
            dropboxSettings = get(),
            googleDriveSettings = get(),
            icloudSettings = get(),
            networkSettings = get(),
            audioPositions = get(),
            appEnvironment = appConfig.appEnvironment,
            settings = get(),
            readerContentFormat = readerContentFormat,
            dispatcherProvider = get(),
        )
    }

    factory {
        AutoDeleteCleaner(
            databaseHelper = get(),
            feedStateRepository = get(),
            feedSyncRepository = get(),
            settingsRepository = get(),
        )
    }

    single(named(READER_BACKLOG_SCOPE)) {
        CoroutineScope(SupervisorJob() + get<DispatcherProvider>().io)
    } onClose { it?.cancel() }

    // One for the whole app: every FeedFetcherRepository and sign-in screen shares the running download.
    single {
        ReaderBacklogDownloader(
            gReaderRepository = get(),
            feedStateRepository = get(),
            autoDeleteCleaner = get(),
            liveQueryGate = get(),
            scope = get(named(READER_BACKLOG_SCOPE)),
            logger = getWith("ReaderBacklogDownloader"),
        )
    }

    factory {
        FeedFetcherRepository(
            dispatcherProvider = get(),
            feedStateRepository = get(),
            gReaderRepository = get(),
            feedbinRepository = get(),
            databaseHelper = get(),
            feedSyncRepository = get(),
            autoDeleteCleaner = get(),
            readerBacklogDownloader = get(),
            logger = getWith("FeedFetcherRepository"),
            rssChannelMapper = get(),
            dateFormatter = get(),
            feedSourceLogoRetriever = get(),
            contentPrefetchRepository = get(),
            feedHttpCacheStore = get(),
            feedAttempt = get(),
            recoveryRepository = get(),
            networkConnectivity = get(),
        )
    }

    factory {
        FeedWidgetRepository(
            databaseHelper = get(),
            dateFormatter = get(),
            feedAppearanceSettingsRepository = get(),
        )
    }

    viewModel {
        DeeplinkFeedViewModel(
            widgetRepository = get(),
            feedActionsRepository = get(),
        )
    }

    factory {
        NotificationRefreshEnabler(
            settingsRepository = get(),
            backgroundSyncScheduler = get(),
        )
    }

    viewModel {
        NotificationsViewModel(
            databaseHelper = get(),
            settingsRepository = get(),
            notificationRefreshEnabler = get(),
            backgroundSyncScheduler = get(),
        )
    }

    single {
        GetNextFeedFilterOrNullUseCase(
            feedSourcesRepository = get(),
            feedCategoryRepository = get(),
            settingsRepository = get(),
        )
    }
}

private fun createHtmlRetrieverClient(userAgent: String): HttpClient =
    HttpClient {
        @Suppress("MagicNumber")
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 10_000
        }
        defaultRequest {
            with(headers) {
                val acceptHeader =
                    "text/html,application/xhtml+xml,application/xml;q=0.9," +
                        "image/avif,image/webp,image/apng,*/*;q=0.8," +
                        "application/signed-exchange;v=b3;q=0.7"
                append(HttpHeaders.UserAgent, userAgent)
                append(HttpHeaders.Accept, acceptHeader)
                append(HttpHeaders.AcceptLanguage, "en-US,en;q=0.9")
                append(HttpHeaders.Connection, "keep-alive")
                val requestUrl = url.buildString()
                if (requestUrl.isNotBlank()) {
                    append("Referer", requestUrl)
                }
                append("Upgrade-Insecure-Requests", "1")
                append(
                    "sec-ch-ua",
                    "\"Not_A Brand\";v=\"8\", \"Chromium\";v=\"120\", \"Google Chrome\";v=\"120\"",
                )
                append("sec-ch-ua-mobile", "?0")
                append("sec-ch-ua-platform", "\"Windows\"")
                append("Sec-Fetch-Dest", "document")
                append("Sec-Fetch-Mode", "navigate")
                append("Sec-Fetch-Site", "none")
                append("Sec-Fetch-User", "?1")
            }
        }
    }.rejectUnsafeHosts()

internal expect fun platformLogWriters(): List<LogWriter>

internal expect fun getPlatformModule(appEnvironment: AppEnvironment): Module

inline fun <reified T> Scope.getWith(vararg params: Any?): T {
    return get(parameters = { parametersOf(*params) })
}

private const val FEED_SUGGESTIONS_SCOPE = "feedSuggestionsScope"
private const val READER_BACKLOG_SCOPE = "readerBacklogScope"
