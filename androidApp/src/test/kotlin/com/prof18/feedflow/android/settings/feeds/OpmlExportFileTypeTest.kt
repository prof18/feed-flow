package com.prof18.feedflow.android.settings.feeds

import android.content.Context
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import com.prof18.feedflow.android.feedverification.InternetGrantedFeedFlowApp
import com.prof18.feedflow.android.ui.importexport.ImportExportE2eIds
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InternetGrantedFeedFlowApp::class)
class OpmlExportFileTypeTest {
    @get:Rule
    val compose = createComposeRule()

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun feedsAreExportedAsXmlBecauseIosDoesNotKnowOpml() {
        val filePicker = RecordingFilePicker()
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides filePicker) {
                FeedFlowTheme {
                    ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                        ImportExportScreen(navigateBack = {}, refreshFeeds = {})
                    }
                }
            }
        }

        compose.onNodeWithTag(ImportExportE2eIds.EXPORT_FEEDS).performClick()
        compose.waitForIdle()

        val request = filePicker.requests.single()
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.action)
        assertEquals("text/xml", request.type)
    }

    private class RecordingFilePicker : ActivityResultRegistryOwner {
        val requests = mutableListOf<Intent>()

        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(
                requestCode: Int,
                contract: ActivityResultContract<I, O>,
                input: I,
                options: ActivityOptionsCompat?,
            ) {
                requests += contract.createIntent(ApplicationProvider.getApplicationContext<Context>(), input)
            }
        }
    }
}
