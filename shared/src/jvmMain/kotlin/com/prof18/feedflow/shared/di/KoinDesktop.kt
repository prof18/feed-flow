package com.prof18.feedflow.shared.di

import app.cash.sqldelight.db.SqlDriver
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.platformLogWriter
import com.prof18.feedflow.core.model.FeedFetchTier
import com.prof18.feedflow.core.utils.AppConfig
import com.prof18.feedflow.core.utils.AppDataPathBuilder
import com.prof18.feedflow.core.utils.AppEnvironment
import com.prof18.feedflow.core.utils.DesktopE2eProperties
import com.prof18.feedflow.core.utils.DesktopOS
import com.prof18.feedflow.core.utils.FEEDFLOW_BROWSER_FALLBACK_HEADERS
import com.prof18.feedflow.core.utils.FEEDFLOW_FALLBACK_USER_AGENT
import com.prof18.feedflow.core.utils.FEEDFLOW_USER_AGENT
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.database.createDatabaseDriver
import com.prof18.feedflow.shared.data.DesktopHomeSettingsRepository
import com.prof18.feedflow.shared.data.DesktopWindowSettingsRepository
import com.prof18.feedflow.shared.domain.BackgroundSyncScheduler
import com.prof18.feedflow.shared.domain.DatabaseCloser
import com.prof18.feedflow.shared.domain.DesktopAutoRefreshScheduler
import com.prof18.feedflow.shared.domain.contentprefetch.BackgroundPrefetchScheduler
import com.prof18.feedflow.shared.domain.contentprefetch.CoroutineBackgroundPrefetchScheduler
import com.prof18.feedflow.shared.domain.feed.RssParserWrapper
import com.prof18.feedflow.shared.domain.feed.RssParserWrapperImpl
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpCacheStore
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncJvmWorker
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncWorker
import com.prof18.feedflow.shared.domain.feedsync.FeedbinHistorySyncScheduler
import com.prof18.feedflow.shared.domain.feedsync.FeedbinHistorySyncSchedulerIosDesktop
import com.prof18.feedflow.shared.domain.feedsync.PendingCloudChangesManager
import com.prof18.feedflow.shared.domain.model.CurrentOS
import com.prof18.feedflow.shared.domain.network.DesktopNetworkConnectivity
import com.prof18.feedflow.shared.domain.network.NetworkConnectivity
import com.prof18.feedflow.shared.domain.opml.OpmlFeedHandler
import com.prof18.feedflow.shared.domain.opml.OpmlFeedHandlerJvm
import com.prof18.feedflow.shared.domain.parser.JvmFeedItemContentFileHandler
import com.prof18.feedflow.shared.logging.SentryLogWriter
import com.prof18.feedflow.shared.presentation.DropboxSyncViewModel
import com.prof18.feedflow.shared.presentation.GoogleDriveSyncViewModel
import com.prof18.feedflow.shared.presentation.ICloudSyncViewModel
import com.russhwolf.settings.PreferencesSettings
import com.russhwolf.settings.Settings
import org.koin.core.KoinApplication
import org.koin.core.module.Module
import org.koin.core.module.dsl.factoryOf
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind
import org.koin.dsl.module
import java.io.File
import java.util.prefs.Preferences

fun initKoinDesktop(
    appEnvironment: AppEnvironment,
    isICloudEnabled: Boolean,
    isDropboxEnabled: Boolean,
    isGoogleDriveEnabled: Boolean = true,
    version: String,
    modules: List<Module>,
): KoinApplication = initKoin(
    appConfig = AppConfig(
        appEnvironment = appEnvironment,
        isLoggingEnabled = true,
        isDropboxSyncEnabled = isDropboxEnabled,
        isGoogleDriveSyncEnabled = isGoogleDriveEnabled,
        isIcloudSyncEnabled = isICloudEnabled,
        appVersion = version,
        platformName = "${System.getProperty("os.name")}",
        platformVersion = "${System.getProperty("os.version")}",
    ),
    crashReportingLogWriter = SentryLogWriter(),
    modules = modules + getDatabaseModule(appEnvironment),
)

private fun getDatabaseModule(appEnvironment: AppEnvironment): Module =
    module {
        single<SqlDriver> {
            createDatabaseDriver(
                appEnvironment = appEnvironment,
                logger = getWith("initDatabase"),
            )
        }
    }

internal actual fun getPlatformModule(appEnvironment: AppEnvironment): Module = module {
    single<NetworkConnectivity> { DesktopNetworkConnectivity() }

    single<RssParserWrapper> {
        val feedHttpCacheStore = get<FeedHttpCacheStore>()
        RssParserWrapperImpl(
            feedHttpCacheStore = feedHttpCacheStore,
            parsers = mapOf(
                FeedFetchTier.PRIMARY to createRssParser(
                    headers = mapOf("User-Agent" to FEEDFLOW_USER_AGENT),
                    feedHttpCacheStore = feedHttpCacheStore,
                )::getRssChannel,
                FeedFetchTier.LINK_FREE to createRssParser(
                    headers = mapOf("User-Agent" to FEEDFLOW_FALLBACK_USER_AGENT),
                    feedHttpCacheStore = feedHttpCacheStore,
                )::getRssChannel,
                FeedFetchTier.BROWSER to createRssParser(
                    headers = FEEDFLOW_BROWSER_FALLBACK_HEADERS,
                    feedHttpCacheStore = feedHttpCacheStore,
                )::getRssChannel,
            ),
        )
    }

    factory<OpmlFeedHandler> {
        OpmlFeedHandlerJvm(
            dispatcherProvider = get(),
        )
    }

    single<FeedbinHistorySyncScheduler> {
        FeedbinHistorySyncSchedulerIosDesktop(
            feedbinRepository = get(),
            dispatcherProvider = get(),
            logger = getWith("FeedbinHistorySyncSchedulerIosDesktop"),
        )
    }

    // One Preferences node backs Settings and lets the window repository flush that same node.
    single { DesktopSettingsBacking(Preferences.userRoot().node(desktopPreferencesNodeName(appEnvironment))) }

    single<Settings> {
        PreferencesSettings(get<DesktopSettingsBacking>().preferences)
    }

    single {
        DesktopWindowSettingsRepository(
            settings = get(),
            flush = get<DesktopSettingsBacking>().preferences::flush,
        )
    }

    single {
        DesktopHomeSettingsRepository(
            settings = get(),
        )
    }

    single<FeedItemContentFileHandler> {
        JvmFeedItemContentFileHandler(
            articlesDirectory = File(
                AppDataPathBuilder.getAppDataPath(appEnvironment),
                JvmFeedItemContentFileHandler.ARTICLES_DIR,
            ),
            dispatcherProvider = get(),
            logger = getWith("FeedItemContentFileHandler"),
        )
    }

    viewModel {
        DropboxSyncViewModel(
            logger = getWith("DropboxSyncViewModel"),
            dropboxSettings = get(),
            dropboxDataSource = get(),
            feedSyncRepository = get(),
            dateFormatter = get(),
            accountsRepository = get(),
            feedFetcherRepository = get(),
        )
    }

    viewModel {
        GoogleDriveSyncViewModel(
            googleDriveSettings = get(),
            googleDriveDataSource = get(),
            feedSyncRepository = get(),
            dateFormatter = get(),
            accountsRepository = get(),
            feedFetcherRepository = get(),
        )
    }

    single<FeedSyncWorker> {
        FeedSyncJvmWorker(
            dropboxDataSource = get(),
            googleDriveDataSource = get(),
            appEnvironment = appEnvironment,
            logger = getWith("FeedSyncJvmWorker"),
            feedSyncer = get(),
            pendingCloudChanges = get<PendingCloudChangesManager>(),
            feedSyncMessageQueue = get(),
            settingsRepository = get(),
            dispatcherProvider = get(),
            dropboxSettings = get(),
            googleDriveSettings = get(),
            accountsRepository = get(),
            iCloudSettings = get(),
        )
    }

    factory<CurrentOS> {
        when (getDesktopOS()) {
            DesktopOS.MAC -> CurrentOS.Desktop.Mac
            DesktopOS.WINDOWS -> CurrentOS.Desktop.Windows
            DesktopOS.LINUX -> CurrentOS.Desktop.Linux
        }
    }

    factoryOf(::DatabaseCloser)

    viewModel {
        ICloudSyncViewModel(
            iCloudSettings = get(),
            dateFormatter = get(),
            accountsRepository = get(),
            feedSyncRepository = get(),
            feedFetcherRepository = get(),
            feedSyncMessageQueue = get(),
        )
    }

    single<BackgroundPrefetchScheduler> {
        CoroutineBackgroundPrefetchScheduler(
            logger = getWith("CoroutineBackgroundPrefetchScheduler"),
            contentPrefetcher = get(),
            dispatcherProvider = get(),
        )
    }

    single {
        DesktopAutoRefreshScheduler(
            feedFetcherRepository = get(),
            feedStateRepository = get(),
            settingsRepository = get(),
            logger = getWith("DesktopAutoRefreshScheduler"),
            dispatcherProvider = get(),
        )
    } bind BackgroundSyncScheduler::class
}

internal actual fun platformLogWriters(): List<LogWriter> =
    listOf(platformLogWriter())

internal fun desktopPreferencesNodeName(
    appEnvironment: AppEnvironment,
    read: (String) -> String? = System::getProperty,
): String = if (appEnvironment.isRelease()) {
    "feedflow"
} else {
    DesktopE2eProperties.debugValue(appEnvironment, DesktopE2eProperties.PREFS_NODE, read) ?: "feedflow-dev"
}

internal class DesktopSettingsBacking(val preferences: Preferences)
