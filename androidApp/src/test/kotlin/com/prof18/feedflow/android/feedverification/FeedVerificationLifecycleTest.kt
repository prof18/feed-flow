package com.prof18.feedflow.android.feedverification

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedRecoveryRecord
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.RecoveryMode
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.RecoveryPolicy
import com.prof18.feedflow.shared.domain.recovery.VerificationFailure
import com.prof18.feedflow.shared.domain.recovery.WebsiteProfileCleaner
import com.prof18.feedflow.shared.presentation.FeedRefreshVerificationViewModel
import com.prof18.feedflow.shared.presentation.PendingFeedVerification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.Koin
import org.koin.core.context.GlobalContext
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InternetGrantedFeedFlowApp::class)
class FeedVerificationLifecycleTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var koin: Koin
    private lateinit var coordinator: FeedRecoveryCoordinator

    @Before
    fun setUp() {
        koin = GlobalContext.get()
        koin.loadModules(
            listOf(
                module {
                    single<WebViewProfiles> { SupportedWebViewProfiles() }
                    single<WebsiteProfileCleaner> { SlowProfileCleaner() }
                },
            ),
            allowOverride = true,
        )
        coordinator = koin.get()
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) { FeedVerificationScreen() }
            }
        }
        compose.waitForIdle()
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun leavingTheAppKeepsTheCheckOpen() {
        startCheck()
        val sessionId = checkNotNull(coordinator.visibleState.value).sessionId

        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        idle()

        val visible = coordinator.visibleState.value
        assertNotNull("the check closed when the app left the foreground", visible)
        assertEquals(sessionId, visible?.sessionId)
    }

    @Test
    fun theTimeoutClosesTheCheckWithAMessage() {
        val failures = mutableListOf<VerificationFailure>()
        val collector = CoroutineScope(Dispatchers.Unconfined).launch {
            coordinator.failures.collect { failures += it }
        }
        startCheck()

        compose.mainClock.advanceTimeBy(RecoveryPolicy.VERIFICATION_TIMEOUT_MILLIS)
        idle()
        collector.cancel()

        assertNull("the check stayed open after the timeout", coordinator.visibleState.value)
        assertEquals(listOf(VerificationFailure.Timeout), failures)
    }

    @Test
    fun aCheckThatEndsInTheBackgroundDoesNotTimeOutLater() {
        val failures = mutableListOf<VerificationFailure>()
        val collector = CoroutineScope(Dispatchers.Unconfined).launch {
            coordinator.failures.collect { failures += it }
        }
        startCheck()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        idle()

        // The feed was saved, or the check was closed, while the person was in another app
        runBlocking { coordinator.cancelAll() }
        compose.mainClock.advanceTimeBy(RecoveryPolicy.VERIFICATION_TIMEOUT_MILLIS)
        idle()
        collector.cancel()

        assertEquals(emptyList<VerificationFailure>(), failures)
    }

    private fun startCheck() {
        val repository = koin.get<FeedRecoveryRepository>()
        val record = FeedRecoveryRecord(
            accountEpoch = repository.accountEpochState.value,
            sourceId = "source",
            subscriptionUrl = FEED_URL,
            effectiveUrl = FEED_URL,
            origin = "https://example.com:443",
            mode = RecoveryMode.VerificationRequired,
            profileId = null,
            statusCode = 403,
            retryAfter = null,
        )
        val source = FeedSource(
            id = "source",
            url = FEED_URL,
            title = "Feed",
            category = null,
            lastSyncTimestamp = null,
            logoUrl = null,
            websiteUrl = null,
            fetchFailed = false,
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isHiddenFromTimeline = false,
            isPinned = false,
            isNotificationEnabled = false,
            isHideImagesEnabled = false,
        )
        koin.get<FeedRefreshVerificationViewModel>().verify(PendingFeedVerification(source, record))
        repeat(WAIT_STEPS) {
            if (coordinator.visibleState.value == null) {
                idle()
                Thread.sleep(STEP_MILLIS)
            }
        }
        checkNotNull(coordinator.visibleState.value) { "the check never opened" }
        idle()
    }

    private fun idle() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private class SupportedWebViewProfiles : WebViewProfiles {
        override fun isSupported(): Boolean = true
        override fun names(): Set<String> = emptySet()
        override fun defaultUserAgent(): String = "agent"
        override fun engineVersion(): String = "engine"
        override suspend fun clearAndDelete(profileId: String): Boolean = true
    }

    /** Keeps the check at its first step, before a real WebView would be created. */
    private class SlowProfileCleaner : WebsiteProfileCleaner {
        private var calls = 0

        override suspend fun clean() {
            if (calls++ == 0) awaitCancellation()
        }
    }

    private companion object {
        const val FEED_URL = "https://example.com/feed"
        const val WAIT_STEPS = 50
        const val STEP_MILLIS = 100L
    }
}
