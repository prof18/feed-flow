package com.prof18.feedflow.android.ui.accounts

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.font.FontWeight
import com.prof18.feedflow.android.ui.accounts.freshrss.FreshRssSyncContent
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.ProvideFeedFlowStrings
import com.prof18.feedflow.android.ui.utils.rememberFeedFlowStrings
import com.prof18.feedflow.core.model.AccountConnectionUiState
import com.prof18.feedflow.core.model.AccountSyncUIState
import com.prof18.feedflow.core.model.SignedInAccount
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "h1200dp")
class AccountsContentTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a connected account is named as connected and explains why the others are blocked`() {
        setAccounts(connected = SyncAccounts.DROPBOX)

        compose.onNodeWithText(EnFeedFlowStrings.accountsSingleProviderExplanation).assertExists()
        compose.onNode(
            hasContentDescription(EnFeedFlowStrings.accountsConnectedStatus) and
                hasAnyAncestor(hasTestTag(AccountE2eIds.providerRow(SyncAccounts.DROPBOX))),
            useUnmergedTree = true,
        ).assertExists()
        compose.onNodeWithTag(AccountE2eIds.providerRow(SyncAccounts.DROPBOX)).assertIsEnabled()
        compose.onNodeWithTag(AccountE2eIds.providerRow(SyncAccounts.FRESH_RSS)).assertIsNotEnabled()
    }

    @Test
    fun `without an account both groups are offered and nothing is blocked`() {
        setAccounts(connected = SyncAccounts.LOCAL)

        compose.onNodeWithText(EnFeedFlowStrings.accountsBackupServicesTitle).assertExists()
        compose.onNodeWithText(EnFeedFlowStrings.accountsReaderServicesTitle).assertExists()
        compose.onNodeWithText(EnFeedFlowStrings.accountsSingleProviderExplanation).assertDoesNotExist()
        compose.onNodeWithTag(AccountE2eIds.providerRow(SyncAccounts.FRESH_RSS)).assertIsEnabled()
    }

    @Test
    fun `a build without backup services shows no empty group`() {
        setAccounts(connected = SyncAccounts.LOCAL, accounts = persistentListOf(SyncAccounts.FRESH_RSS))

        compose.onNodeWithText(EnFeedFlowStrings.accountsReaderServicesTitle).assertExists()
        compose.onNodeWithText(EnFeedFlowStrings.accountsBackupServicesTitle).assertDoesNotExist()
    }

    @Test
    fun `a connected server page shows the user and the server in bold`() {
        setContent {
            FreshRssSyncContent(
                uiState = AccountConnectionUiState.Linked(
                    syncState = AccountSyncUIState.None,
                    signedInAccount = SignedInAccount("in", serverHost = "rss.example.com"),
                ),
                isLoginLoading = false,
                hasLocalSubscriptions = false,
                loginError = null,
                onBackClick = {},
                onDisconnectClick = {},
                onLoginErrorEdited = {},
                onLoginClick = { _, _, _ -> },
            )
        }

        assertEquals(listOf("Signed in as ".length to "in"), boldPartsOf("Signed in as in"))
        assertEquals(listOf("Server: ".length to "rss.example.com"), boldPartsOf("Server: rss.example.com"))
    }

    private fun boldPartsOf(text: String): List<Pair<Int, String>> =
        compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsProperties.Text].single().run {
            spanStyles.filter { it.item.fontWeight == FontWeight.Bold }
                .map { it.start to this.text.substring(it.start, it.end) }
        }

    private fun setAccounts(
        connected: SyncAccounts,
        accounts: ImmutableList<SyncAccounts> = persistentListOf(SyncAccounts.DROPBOX, SyncAccounts.FRESH_RSS),
    ) = setContent {
        AccountsContent(
            syncAccount = connected,
            accounts = accounts,
            onDropboxCLick = {},
            onGoogleDriveClick = {},
            onICloudClick = {},
            onFreshRssClick = {},
            onMinifluxClick = {},
            onBazquxClick = {},
            onFeedbinClick = {},
        )
    }

    private fun setContent(content: @Composable () -> Unit) {
        compose.setContent {
            FeedFlowTheme {
                ProvideFeedFlowStrings(rememberFeedFlowStrings()) {
                    content()
                }
            }
        }
    }
}
