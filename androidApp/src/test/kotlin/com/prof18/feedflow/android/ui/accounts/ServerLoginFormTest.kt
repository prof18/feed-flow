package com.prof18.feedflow.android.ui.accounts

import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import com.prof18.feedflow.shared.presentation.model.ServerLoginField
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServerLoginFormTest {

    @get:Rule
    val compose = createComposeRule()

    private val logins = mutableListOf<List<String>>()
    private var errorEdits = 0

    @Test
    fun `Connect on an empty form explains what is missing without submitting`() {
        setForm()

        compose.onNodeWithTag(AccountE2eIds.CONNECT_BUTTON).performClick()

        compose.onNodeWithText(EnFeedFlowStrings.desktopAccountServerRequired, useUnmergedTree = true).assertExists()
        compose.onNodeWithTag(AccountE2eIds.SERVER_URL_INPUT).assertIsFocused()
        assertEquals(emptyList<List<String>>(), logins)
    }

    @Test
    fun `the keyboard action on the password submits the form`() {
        setForm()
        compose.onNodeWithTag(AccountE2eIds.SERVER_URL_INPUT).performTextInput("https://rss.example")
        compose.onNodeWithTag(AccountE2eIds.USERNAME_INPUT).performTextInput("reader")
        compose.onNodeWithTag(AccountE2eIds.PASSWORD_INPUT).performTextInput("synthetic-password")

        compose.onNodeWithTag(AccountE2eIds.PASSWORD_INPUT).performImeAction()

        assertEquals(listOf(listOf("https://rss.example", "reader", "synthetic-password")), logins)
    }

    @Test
    fun `rejected credentials show under the password until a credential changes`() {
        setForm(
            errorMessage = EnFeedFlowStrings.wrongCredentialsErrorMessage,
            errorField = ServerLoginField.Credentials,
        )

        compose.onNodeWithText(EnFeedFlowStrings.wrongCredentialsErrorMessage, useUnmergedTree = true).assertExists()
        compose.onNodeWithText(PASSWORD_HINT, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(AccountE2eIds.PASSWORD_INPUT)
            .assert(hasSpokenError(EnFeedFlowStrings.wrongCredentialsErrorMessage))

        compose.onNodeWithTag(AccountE2eIds.SERVER_URL_INPUT).performTextInput("https://rss.example")
        assertEquals(0, errorEdits)

        compose.onNodeWithTag(AccountE2eIds.USERNAME_INPUT).performTextInput("reader")
        assertEquals(1, errorEdits)
    }

    @Test
    fun `password managers can recognise the username and the password`() {
        setForm()

        compose.onNodeWithTag(AccountE2eIds.USERNAME_INPUT).assert(hasContentType(ContentType.Username))
        compose.onNodeWithTag(AccountE2eIds.PASSWORD_INPUT).assert(hasContentType(ContentType.Password))
    }

    private fun hasContentType(type: ContentType) =
        SemanticsMatcher.expectValue(SemanticsProperties.ContentType, type)

    private fun hasSpokenError(message: String) =
        SemanticsMatcher.expectValue(SemanticsProperties.Error, message) and
            SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    private fun setForm(errorMessage: String? = null, errorField: ServerLoginField? = null) {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    ServerLoginForm(
                        serverUrlHint = "Server hint",
                        usernameHint = null,
                        isUsernameEmail = false,
                        passwordHint = PASSWORD_HINT,
                        isLoginLoading = false,
                        hasLocalSubscriptions = false,
                        errorMessage = errorMessage,
                        errorField = errorField,
                        onErrorEdited = { errorEdits++ },
                        onLoginClick = { serverUrl, username, password ->
                            logins += listOf(serverUrl, username, password)
                        },
                    )
                }
            }
        }
    }

    private companion object {
        const val PASSWORD_HINT = "Password hint"
    }
}
