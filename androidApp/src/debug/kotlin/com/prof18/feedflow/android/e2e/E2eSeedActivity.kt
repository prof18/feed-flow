@file:Suppress("MagicNumber")

package com.prof18.feedflow.android.e2e

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.util.Base64
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import com.prof18.feedflow.android.MainActivity
import com.prof18.feedflow.android.audio.AndroidAudioPlayer
import com.prof18.feedflow.android.base.BaseThemeActivity
import com.prof18.feedflow.android.widget.FeedFlowWidget
import com.prof18.feedflow.android.widget.WidgetConfigurationActivity
import com.prof18.feedflow.core.model.WidgetContentFilter
import com.prof18.feedflow.core.model.WidgetFeedLayout
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.data.WidgetSettingsRepository
import com.prof18.feedflow.shared.domain.model.WidgetTextColorMode
import com.prof18.feedflow.shared.domain.opml.OpmlFeedHandler
import com.prof18.feedflow.shared.domain.opml.OpmlInput
import com.prof18.feedflow.shared.domain.recovery.FeedChallenge
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.RecoveryUpdate
import com.prof18.feedflow.shared.e2e.E2eSeedProfile
import com.prof18.feedflow.shared.e2e.E2eSeedRunner
import com.prof18.feedflow.shared.presentation.WidgetUpdater
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.ByteArrayInputStream

class E2eSeedActivity : BaseThemeActivity() {

    private val audioPlayer by inject<AndroidAudioPlayer>()
    private val seedRunner by inject<E2eSeedRunner>()
    private val opmlFeedHandler by inject<OpmlFeedHandler>()
    private val widgetSettingsRepository by inject<WidgetSettingsRepository>()
    private val widgetUpdater by inject<WidgetUpdater>()
    private val databaseHelper by inject<DatabaseHelper>()
    private val feedRecoveryRepository by inject<FeedRecoveryRepository>()

    private var uiState by mutableStateOf<E2eSeedUiState>(E2eSeedUiState.Running)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runSeed(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        runSeed(intent)
    }

    @Composable
    override fun Content() {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTagsAsResourceId = true }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (val state = uiState) {
                E2eSeedUiState.Running -> {
                    CircularProgressIndicator(
                        modifier = Modifier.testTag("e2e_seed_running"),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("E2E seed running")
                }

                is E2eSeedUiState.Success -> {
                    Text(
                        text = "E2E seed complete",
                        modifier = Modifier
                            .testTag("e2e_seed_complete")
                            .semantics { contentDescription = "e2e_seed_complete" },
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Profile: ${state.profileName}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        modifier = Modifier
                            .testTag("e2e_open_app")
                            .semantics { contentDescription = "e2e_open_app" },
                        onClick = ::openMainActivity,
                    ) {
                        Text("Open FeedFlow")
                    }
                    if (state.profileName == "android-widget") {
                        Button(
                            modifier = Modifier.testTag("e2e_open_widget_settings"),
                            onClick = {
                                startActivity(
                                    Intent(this@E2eSeedActivity, WidgetConfigurationActivity::class.java)
                                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, E2E_WIDGET_ID),
                                )
                            },
                        ) {
                            Text("Open widget settings")
                        }
                    }
                }

                is E2eSeedUiState.Error -> {
                    Text(
                        text = "E2E seed failed",
                        modifier = Modifier
                            .testTag("e2e_seed_error")
                            .semantics { contentDescription = "e2e_seed_error" },
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(state.message)
                }
            }
        }
    }

    private fun runSeed(intent: Intent?) {
        val uri = intent?.data
        val action = uri?.pathSegments?.firstOrNull()
        val profileName = uri?.getQueryParameter("profile")
        val accountName = uri?.getQueryParameter("account")
        val deepLinkUrl = uri?.getQueryParameter("url")
        val opmlPayload = uri?.getQueryParameter("opml")
        val audioUrl = uri?.getQueryParameter("audioUrl")
        val verificationFixture = uri?.getQueryParameter("verification")

        if (action == null) {
            uiState = E2eSeedUiState.Error("Missing E2E seed action")
            return
        }

        if (action == ACTION_OPEN_DEEP_LINK) {
            openMainActivity(deepLinkUrl)
            return
        }

        val profile = E2eSeedProfile.fromQueryValue(profileName)
            ?: E2eSeedProfile.CONTENT_RICH

        uiState = E2eSeedUiState.Running
        lifecycleScope.launch {
            try {
                audioPlayer.close()
                resetWidgetSettings()
                if (action == ACTION_RESTORE_DEVELOPMENT) {
                    val opmlBytes = Base64.decode(
                        requireNotNull(opmlPayload) { "Missing development OPML payload" },
                        Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP,
                    )
                    val feedSources = opmlFeedHandler.generateFeedSources(
                        OpmlInput { ByteArrayInputStream(opmlBytes) },
                    )
                    seedRunner.resetAndSeedDevelopmentFeeds(feedSources)
                } else {
                    seedRunner.run(
                        action = action,
                        profileName = profileName,
                        accountName = accountName,
                        audioUrl = audioUrl,
                    )
                }
                if (verificationFixture != null) {
                    check(action == E2eSeedRunner.ACTION_RESET_AND_SEED && profile == E2eSeedProfile.CONTENT_RICH) {
                        "Verification fixtures require reset-and-seed with content-rich"
                    }
                    applyFeedVerificationFixture(verificationFixture)
                }
                if (action != E2eSeedRunner.ACTION_RESET && profile == E2eSeedProfile.ANDROID_WIDGET) {
                    applyAndroidWidgetProfile()
                }
                widgetUpdater.update()
                uiState = E2eSeedUiState.Success(profile.queryValue)
            } catch (throwable: Throwable) {
                uiState = E2eSeedUiState.Error(
                    message = throwable.message ?: "Unknown E2E seed failure",
                )
            }
        }
    }

    private suspend fun resetWidgetSettings() {
        E2eWidgetSettingsSeedHelper.resetLegacyFallbacks(
            getSharedPreferences("feedflow.shared.pref", MODE_PRIVATE),
        )
        forEachWidget { appWidgetId ->
            widgetSettingsRepository.setWidgetContentFilter(appWidgetId, WidgetContentFilter.Timeline)
            widgetSettingsRepository.setWidgetFeedLayout(appWidgetId, WidgetFeedLayout.LIST)
            widgetSettingsRepository.setWidgetShowHeader(appWidgetId, true)
            widgetSettingsRepository.setWidgetShowRefreshButton(appWidgetId, false)
            widgetSettingsRepository.setWidgetFontScaleFactor(appWidgetId, 0)
            widgetSettingsRepository.setWidgetBackgroundColor(appWidgetId, null)
            widgetSettingsRepository.setWidgetBackgroundOpacityPercent(appWidgetId, 100)
            widgetSettingsRepository.setWidgetTextColorMode(appWidgetId, WidgetTextColorMode.AUTOMATIC)
            widgetSettingsRepository.setWidgetHideImages(appWidgetId, false)
        }
    }

    private suspend fun applyAndroidWidgetProfile() {
        E2eWidgetSettingsSeedHelper.applyAndroidWidgetLegacyFallbacks(
            getSharedPreferences("feedflow.shared.pref", MODE_PRIVATE),
        )
        forEachWidget { appWidgetId ->
            widgetSettingsRepository.setWidgetFeedLayout(appWidgetId, WidgetFeedLayout.CARD)
            widgetSettingsRepository.setWidgetShowHeader(appWidgetId, true)
            widgetSettingsRepository.setWidgetShowRefreshButton(appWidgetId, false)
            widgetSettingsRepository.setWidgetFontScaleFactor(appWidgetId, 2)
            widgetSettingsRepository.setWidgetBackgroundColor(appWidgetId, 0xFF1E3A5F.toInt())
            widgetSettingsRepository.setWidgetBackgroundOpacityPercent(appWidgetId, 85)
            widgetSettingsRepository.setWidgetTextColorMode(appWidgetId, WidgetTextColorMode.LIGHT)
            widgetSettingsRepository.setWidgetHideImages(appWidgetId, false)
        }
    }

    private suspend fun forEachWidget(block: (Int) -> Unit) {
        val manager = GlanceAppWidgetManager(this)
        manager.getGlanceIds(FeedFlowWidget::class.java)
            .map(manager::getAppWidgetId)
            .plus(E2E_WIDGET_ID)
            .distinct()
            .forEach(block)
    }

    /** Points two seeded feeds at one unreachable HTTPS website and records them as waiting for verification. */
    private suspend fun applyFeedVerificationFixture(fixture: String) {
        check(fixture == "pending") { "Unknown feed verification fixture: $fixture" }
        VERIFICATION_FIXTURE_URLS.forEach { (sourceId, url) ->
            val seededSource = databaseHelper.getFeedSources().first { it.id == sourceId }
            val source = seededSource.copy(url = url, websiteUrl = null)
            databaseHelper.updateFeedSource(source)
            val challenge = FeedChallenge(
                requestedUrl = source.url,
                effectiveUrl = source.url,
                statusCode = 403,
                retryAfter = null,
            )
            feedRecoveryRepository.apply(
                update = RecoveryUpdate.RecordChallenge(source = source, challenge = challenge, previous = null),
                ticket = feedRecoveryRepository.issueTicket(),
            )
        }
    }

    private fun openMainActivity(deepLinkUrl: String? = null) {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(Intent.ACTION_VIEW)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        deepLinkUrl?.let { url ->
            intent.data = android.net.Uri.parse(url)
        }
        startActivity(intent)
        finish()
    }

    private companion object {
        const val ACTION_OPEN_DEEP_LINK = "open-deep-link"
        const val ACTION_RESTORE_DEVELOPMENT = "restore-development"
        const val E2E_WIDGET_ID = 1
        val VERIFICATION_FIXTURE_URLS = mapOf(
            "e2e-feed-android-weekly" to "https://feed-verification.invalid/rss",
            "e2e-feed-swift-weekly" to "https://feed-verification.invalid/second",
        )
    }
}

private sealed interface E2eSeedUiState {
    data object Running : E2eSeedUiState
    data class Success(val profileName: String) : E2eSeedUiState
    data class Error(val message: String) : E2eSeedUiState
}
