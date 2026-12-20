package com.prof18.feedflow.shared.di

import android.content.Context
import app.cash.sqldelight.db.SqlDriver
import co.touchlab.kermit.LogWriter
import co.touchlab.kermit.platformLogWriter
import com.prof18.feedflow.core.model.FeedFetchTier
import com.prof18.feedflow.core.utils.AppEnvironment
import com.prof18.feedflow.core.utils.FEEDFLOW_BROWSER_FALLBACK_HEADERS
import com.prof18.feedflow.core.utils.FEEDFLOW_FALLBACK_USER_AGENT
import com.prof18.feedflow.core.utils.FEEDFLOW_USER_AGENT
import com.prof18.feedflow.database.createDatabaseDriver
import com.prof18.feedflow.shared.data.WidgetSettingsRepository
import com.prof18.feedflow.shared.domain.AppForegroundState
import com.prof18.feedflow.shared.domain.BackgroundSyncScheduler
import com.prof18.feedflow.shared.domain.FeedDownloadWorker
import com.prof18.feedflow.shared.domain.FeedDownloadWorkerEnqueuer
import com.prof18.feedflow.shared.domain.contentprefetch.BackgroundPrefetchScheduler
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchWorker
import com.prof18.feedflow.shared.domain.contentprefetch.WorkManagerBackgroundPrefetchScheduler
import com.prof18.feedflow.shared.domain.feed.RssParserWrapper
import com.prof18.feedflow.shared.domain.feed.RssParserWrapperImpl
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpCacheStore
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feedsync.AndroidSyncDatabaseFileProvider
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncAndroidWorker
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncWorker
import com.prof18.feedflow.shared.domain.feedsync.FeedbinHistorySyncScheduler
import com.prof18.feedflow.shared.domain.feedsync.FeedbinHistorySyncSchedulerAndroid
import com.prof18.feedflow.shared.domain.feedsync.FeedbinHistorySyncWorker
import com.prof18.feedflow.shared.domain.feedsync.PendingCloudChangesManager
import com.prof18.feedflow.shared.domain.feedsync.SyncDatabaseFileProvider
import com.prof18.feedflow.shared.domain.feedsync.SyncWorkManager
import com.prof18.feedflow.shared.domain.model.CurrentOS
import com.prof18.feedflow.shared.domain.network.AndroidNetworkConnectivity
import com.prof18.feedflow.shared.domain.network.NetworkConnectivity
import com.prof18.feedflow.shared.domain.opml.OpmlFeedHandler
import com.prof18.feedflow.shared.domain.opml.OpmlFeedHandlerAndroid
import com.prof18.feedflow.shared.domain.parser.JvmFeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.recovery.CapturedFeedParser
import com.prof18.feedflow.shared.domain.recovery.WebsiteIdentityProvider
import com.prof18.feedflow.shared.domain.recovery.WebsiteSessionHttp
import com.prof18.feedflow.shared.presentation.DropboxSyncViewModel
import com.prof18.feedflow.shared.presentation.GoogleDriveSyncViewModel
import com.prof18.feedflow.shared.presentation.ThemeViewModel
import com.prof18.feedflow.shared.presentation.WidgetRefreshState
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import org.koin.androidx.workmanager.dsl.worker
import org.koin.androidx.workmanager.dsl.workerOf
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.scope.Scope
import org.koin.dsl.bind
import org.koin.dsl.module
import java.io.File

internal actual fun getPlatformModule(appEnvironment: AppEnvironment): Module = module {
    single<NetworkConnectivity> { AndroidNetworkConnectivity(context = get<Context>()) }

    single<SyncDatabaseFileProvider> {
        AndroidSyncDatabaseFileProvider(
            context = get(),
            appEnvironment = appEnvironment,
        )
    }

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

    single<SqlDriver> {
        createDatabaseDriver(
            context = get(),
            appEnvironment = appEnvironment,
        )
    }

    factory<OpmlFeedHandler> {
        OpmlFeedHandlerAndroid(
            dispatcherProvider = get(),
        )
    }

    single<Settings> {
        val sharedPrefs = get<Context>().getSharedPreferences("feedflow.shared.pref", Context.MODE_PRIVATE)
        SharedPreferencesSettings(sharedPrefs)
    }

    single {
        WidgetSettingsRepository(
            settings = get(),
        )
    }

    single<FeedbinHistorySyncScheduler> {
        FeedbinHistorySyncSchedulerAndroid(
            appContext = get(),
        )
    }

    single<FeedItemContentFileHandler> {
        JvmFeedItemContentFileHandler(
            articlesDirectory = File(get<Context>().filesDir, JvmFeedItemContentFileHandler.ARTICLES_DIR),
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

    single {
        FeedSyncAndroidWorker(
            context = get(),
            dropboxDataSource = get(),
            googleDriveDataSource = get(),
            syncDatabaseFileProvider = get(),
            logger = getWith("FeedSyncAndroidWorker"),
            feedSyncer = get(),
            pendingCloudChanges = get<PendingCloudChangesManager>(),
            feedSyncMessageQueue = get(),
            dispatcherProvider = get(),
            dropboxSettings = get(),
            googleDriveSettings = get(),
            settingsRepository = get(),
            accountsRepository = get(),
        )
    } bind FeedSyncWorker::class

    factory<CurrentOS> { CurrentOS.Android }

    workerOf(::SyncWorkManager)
    workerOf(::FeedbinHistorySyncWorker)

    single { WidgetRefreshState() }

    worker {
        FeedDownloadWorker(
            feedFetcherRepository = get(),
            widgetUpdater = get(),
            databaseHelper = get(),
            notifier = get(),
            articleNotifier = get(),
            articleNotificationRepository = get(),
            settingsRepository = get(),
            appForegroundState = get(),
            widgetRefreshState = get(),
            appContext = get(),
            workerParams = get(),
        )
    }

    single {
        AppForegroundState()
    }

    single {
        FeedDownloadWorkerEnqueuer(
            settingsRepository = get(),
            context = get(),
        )
    }

    single<BackgroundSyncScheduler> {
        BackgroundSyncScheduler { syncPeriod ->
            get<FeedDownloadWorkerEnqueuer>().updateWorker(syncPeriod)
        }
    }

    worker {
        ContentPrefetchWorker(
            contentPrefetcher = get(),
            logger = getWith("ContentPrefetchWorker"),
            appContext = get(),
            workerParams = get(),
        )
    }

    single<BackgroundPrefetchScheduler> {
        WorkManagerBackgroundPrefetchScheduler(
            appContext = get(),
            logger = getWith("WorkManagerBackgroundPrefetchScheduler"),
        )
    }

    viewModel {
        ThemeViewModel(
            settingsRepository = get(),
        )
    }
}

internal actual fun platformLogWriters(): List<LogWriter> =
    listOf(platformLogWriter())

/**
 * Website verification recovery, added only by the app together with its [WebsiteIdentityProvider].
 * Tests and other Koin setups without the provider keep recovery off.
 */
fun websiteRecoveryModule(identityProvider: (Scope) -> WebsiteIdentityProvider): Module = module {
    single<WebsiteIdentityProvider> { identityProvider(this) }
    single<WebsiteSessionHttp> { OkHttpWebsiteSessionHttp(identityProvider = get(), cacheStore = get()) }
    single {
        CapturedFeedParser(
            createRssParser(
                headers = mapOf("User-Agent" to FEEDFLOW_USER_AGENT),
                feedHttpCacheStore = get(),
            )::parse,
        )
    }
}
