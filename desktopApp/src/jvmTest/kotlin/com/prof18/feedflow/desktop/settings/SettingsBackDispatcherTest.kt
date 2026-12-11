package com.prof18.feedflow.desktop.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.FeedFlowTheme
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SettingsBackDispatcherTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `the deepest back link goes back first`() {
        val dispatcher = SettingsBackDispatcher()
        val showSection = mutableStateOf(true)
        val showDetail = mutableStateOf(true)
        var sectionBacks = 0
        var detailBacks = 0
        rule.setContent {
            CompositionLocalProvider(
                LocalFeedFlowStrings provides EnFeedFlowStrings,
                LocalSettingsBackDispatcher provides dispatcher,
            ) {
                FeedFlowTheme(darkTheme = false, useOledTheme = false) {
                    Column {
                        if (showSection.value) SettingsBackLink(label = "Section", onBack = { sectionBacks++ })
                        if (showDetail.value) {
                            SettingsBackLink(label = "Detail", onBack = { detailBacks++ }, depth = BACK_DEPTH_DETAIL)
                        }
                    }
                }
            }
        }

        rule.runOnIdle {
            assertTrue(dispatcher.canGoBack())
            assertTrue(dispatcher.goBack())
            assertEquals(1, detailBacks)
            assertEquals(0, sectionBacks)
            showDetail.value = false
        }
        rule.runOnIdle {
            assertTrue(dispatcher.goBack())
            assertEquals(1, sectionBacks)
            showSection.value = false
        }
        rule.runOnIdle {
            assertFalse(dispatcher.canGoBack())
            assertFalse(dispatcher.goBack())
        }
    }
}
