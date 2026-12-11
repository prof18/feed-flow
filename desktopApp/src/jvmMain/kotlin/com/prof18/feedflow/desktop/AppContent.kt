package com.prof18.feedflow.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.window.FrameWindowScope
import coil3.ImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import com.formdev.flatlaf.FlatDarkLaf
import com.formdev.flatlaf.FlatLaf
import com.formdev.flatlaf.FlatLightLaf
import com.formdev.flatlaf.FlatPropertiesLaf
import com.prof18.feedflow.core.model.ThemeMode
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isNotMacOs
import com.prof18.feedflow.core.utils.isWindows
import com.prof18.feedflow.desktop.di.DI
import com.prof18.feedflow.desktop.home.DesktopFeedTreeState
import com.prof18.feedflow.desktop.home.LocalDesktopFeedTreeState
import com.prof18.feedflow.desktop.main.MainWindow
import com.prof18.feedflow.desktop.ui.DesktopUiEnvironment
import com.prof18.feedflow.desktop.ui.rememberDesktopDarkTheme
import com.prof18.feedflow.desktop.utils.SafeAwtClipboard
import com.prof18.feedflow.shared.data.DesktopHomeSettingsRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.contentprefetch.ContentPrefetchRepository
import javax.swing.SwingUtilities
import javax.swing.UIManager

@Composable
internal fun FrameWindowScope.AppContent(
    showBackupLoader: Boolean,
    onQuitNow: () -> Unit,
    isMainWindowShowing: Boolean,
    appConfig: DesktopConfig,
) {
    val koin = DI.koin
    setSingletonImageLoaderFactory { koin.get<ImageLoader>() }

    SideEffect(Unit) {
        val contentPrefetchRepository: ContentPrefetchRepository = koin.get()
        contentPrefetchRepository.startBackgroundFetching()
    }

    val settingsRepository = DI.koin.get<SettingsRepository>()
    val themeMode by settingsRepository.themeModeFlow.collectAsState()
    val reduceMotionEnabled by settingsRepository.reduceMotionEnabledFlow.collectAsState()
    val forceEnglishEnabled by settingsRepository.forceEnglishEnabledFlow.collectAsState()
    val isDarkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> rememberDesktopDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.OLED -> true
    }
    val useOledTheme = themeMode == ThemeMode.OLED
    val feedTreeState = remember {
        val repository = koin.get<DesktopHomeSettingsRepository>()
        DesktopFeedTreeState(repository.getCollapsedFeedTreeSections(), repository::setCollapsedFeedTreeSections)
    }

    if (getDesktopOS().isNotMacOs()) {
        SideEffect(isDarkTheme, useOledTheme) {
            SwingUtilities.invokeLater {
                setupLookAndFeel(isDarkTheme, useOledTheme)
            }
        }
    }

    DesktopUiEnvironment(
        darkTheme = isDarkTheme,
        useOledTheme = useOledTheme,
        reduceMotionEnabled = reduceMotionEnabled,
        forceEnglishEnabled = forceEnglishEnabled,
    ) {
        WindowsSafeClipboardProvider {
            CompositionLocalProvider(LocalDesktopFeedTreeState provides feedTreeState) {
                MainWindow(
                    showBackupLoader = showBackupLoader,
                    onQuitNow = onQuitNow,
                    isMainWindowShowing = isMainWindowShowing,
                    isDarkTheme = isDarkTheme,
                    useOledTheme = useOledTheme,
                    appConfig = appConfig,
                )
            }
        }
    }
}

@Composable
private fun WindowsSafeClipboardProvider(content: @Composable () -> Unit) {
    if (getDesktopOS().isWindows()) {
        val safeClipboard = remember { SafeAwtClipboard() }
        CompositionLocalProvider(LocalClipboard provides safeClipboard, content = content)
    } else {
        content()
    }
}

@Volatile
private var isUpdatingLookAndFeel = false

private fun setupLookAndFeel(isDarkMode: Boolean, useOledTheme: Boolean) {
    if (isUpdatingLookAndFeel) return

    isUpdatingLookAndFeel = true
    try {
        System.setProperty("flatlaf.useWindowDecorations", "true")
        System.setProperty("flatlaf.menuBarEmbedded", "false")

        loadAndApplyTheme(isDarkMode, useOledTheme)
        FlatLaf.updateUI()
    } catch (_: Exception) {
        applyFallbackTheme(isDarkMode)
    } finally {
        isUpdatingLookAndFeel = false
    }
}

private fun loadAndApplyTheme(isDarkMode: Boolean, useOledTheme: Boolean) {
    val themeFileName = when {
        useOledTheme -> "feedflow-oled.properties"
        isDarkMode -> "feedflow-dark.properties"
        else -> "feedflow-light.properties"
    }

    val themeStream = DI::class.java.classLoader?.getResourceAsStream(themeFileName)
    if (themeStream != null) {
        val customLaf = FlatPropertiesLaf(themeFileName, themeStream)
        UIManager.setLookAndFeel(customLaf)
    } else {
        applyFallbackTheme(isDarkMode)
        UIManager.put("MenuBar.border", null)
    }
}

private fun applyFallbackTheme(isDarkMode: Boolean) {
    val newLaf = if (isDarkMode) {
        FlatDarkLaf()
    } else {
        FlatLightLaf()
    }
    UIManager.setLookAndFeel(newLaf)
}
