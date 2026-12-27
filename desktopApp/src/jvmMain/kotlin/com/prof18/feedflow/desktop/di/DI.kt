package com.prof18.feedflow.desktop.di

import coil3.PlatformContext
import com.prof18.feedflow.desktop.BrowserManager
import com.prof18.feedflow.desktop.DesktopConfig
import com.prof18.feedflow.desktop.purchases.PurchaseStore
import com.prof18.feedflow.desktop.purchases.RevenueCatPurchaseStore
import com.prof18.feedflow.desktop.telemetry.TelemetryDeckClient
import com.prof18.feedflow.desktop.tips.TipsViewModel
import com.prof18.feedflow.desktop.ui.coilImageLoader
import com.prof18.feedflow.desktop.ui.imageCacheDirectory
import com.prof18.feedflow.desktop.utils.isMacAppStoreBuild
import com.prof18.feedflow.shared.di.getWith
import com.prof18.feedflow.shared.di.initKoinDesktop
import com.prof18.feedflow.shared.domain.notification.Notifier
import io.ktor.client.HttpClient
import org.koin.core.Koin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.io.File

object DI {
    lateinit var koin: Koin

    fun initKoin(
        appConfig: DesktopConfig,
    ) {
        koin = initKoinDesktop(
            appEnvironment = appConfig.appEnvironment,
            isICloudEnabled = appConfig.isIcloudEnabled,
            isDropboxEnabled = appConfig.isDropboxEnabled,
            isGoogleDriveEnabled = appConfig.isGoogleDriveEnabled,
            version = appConfig.version.orEmpty(),
            modules = listOf(
                purchasesModule(appConfig.revenueCatKey),
                module {
                    single {
                        appConfig
                    }

                    single {
                        coilImageLoader(
                            context = PlatformContext.INSTANCE,
                            debug = appConfig.appEnvironment.isDebug(),
                            diskCacheDirectory = imageCacheDirectory(appConfig.appEnvironment),
                        )
                    }

                    factory {
                        BrowserManager(
                            settingsRepository = get(),
                        )
                    }

                    single<Notifier> {
                        Notifier { false }
                    }

                    single<TelemetryDeckClient> {
                        TelemetryDeckClient(
                            httpClient = HttpClient(),
                            appEnvironment = appConfig.appEnvironment,
                            logger = getWith("TelemetryDeckClient"),
                        )
                    }
                },
            ),
        ).koin
    }

    /** Empty unless this is a Mac App Store build that has the RevenueCat key and the purchase library. */
    private fun purchasesModule(revenueCatKey: String?) = module {
        val libraryFile = File(
            System.getProperty("compose.application.resources.dir").orEmpty(),
            System.mapLibraryName("feedflowstore"),
        )
        if (revenueCatKey != null && isMacAppStoreBuild() && libraryFile.exists()) {
            single<PurchaseStore> {
                RevenueCatPurchaseStore(
                    libraryFile = libraryFile,
                    apiKey = revenueCatKey,
                    dispatcherProvider = get(),
                )
            }
            viewModel { TipsViewModel(store = get()) }
        }
    }
}
