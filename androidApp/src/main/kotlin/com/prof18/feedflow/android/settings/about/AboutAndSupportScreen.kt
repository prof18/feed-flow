package com.prof18.feedflow.android.settings.about

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.BrowserManager
import com.prof18.feedflow.android.CrashlyticsHelper
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.utils.AppConfig
import com.prof18.feedflow.core.utils.Websites
import com.prof18.feedflow.shared.presentation.AboutAndSupportSettingsViewModel
import com.prof18.feedflow.shared.utils.UserFeedbackReporter
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AboutAndSupportScreen(
    navigateBack: () -> Unit,
    onAboutClick: () -> Unit,
) {
    val viewModel = koinViewModel<AboutAndSupportSettingsViewModel>()
    val appConfig = koinInject<AppConfig>()
    val userFeedbackReporter = koinInject<UserFeedbackReporter>()
    val browserManager = koinInject<BrowserManager>()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val context = LocalContext.current
    val strings = LocalFeedFlowStrings.current

    AboutAndSupportScreenContent(
        snackbarHostState = snackbarHostState,
        navigateBack = navigateBack,
        onAboutClick = onAboutClick,
        showCrashReporting = appConfig.isLoggingEnabled,
        isCrashReportingEnabled = state.isCrashReportingEnabled,
        onCrashReportingEnabled = { enabled ->
            viewModel.updateCrashReporting(enabled)
            if (appConfig.isLoggingEnabled) {
                CrashlyticsHelper.setCollectionEnabled(enabled)
            }
        },
        onReportIssueClick = {
            val uri = userFeedbackReporter.getEmailUrl(
                subject = strings.issueContentTitle,
                content = strings.issueContentTemplate,
            ).toUri()
            openMailOrCopyAddress(
                startMail = { context.startActivity(Intent(Intent.ACTION_SENDTO, uri)) },
                copyAddress = {
                    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(
                        ClipData.newPlainText(strings.reportIssueButton, userFeedbackReporter.supportEmail),
                    )
                    scope.launch { snackbarHostState.showSnackbar(strings.reportIssueEmailCopied) }
                },
            )
        },
        onFaqClick = {
            browserManager.openWithInAppBrowser(Websites.faqUrl(java.util.Locale.getDefault().language), context)
        },
    )
}
