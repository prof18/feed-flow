package com.prof18.feedflow.android.ui.accounts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.android.ui.accounts.icons.Bazqux
import com.prof18.feedflow.android.ui.accounts.icons.Cloud
import com.prof18.feedflow.android.ui.accounts.icons.Dropbox
import com.prof18.feedflow.android.ui.accounts.icons.Feedbin
import com.prof18.feedflow.android.ui.accounts.icons.FreshRSS
import com.prof18.feedflow.android.ui.accounts.icons.GoogleDriveLogo
import com.prof18.feedflow.android.ui.accounts.icons.Miniflux
import com.prof18.feedflow.android.ui.style.Spacing
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.isBackupProvider
import kotlinx.collections.immutable.ImmutableList

@Composable
fun AccountsContent(
    syncAccount: SyncAccounts,
    accounts: ImmutableList<SyncAccounts>,
    onDropboxCLick: () -> Unit,
    onGoogleDriveClick: () -> Unit,
    onICloudClick: () -> Unit,
    onFreshRssClick: () -> Unit,
    onMinifluxClick: () -> Unit,
    onBazquxClick: () -> Unit,
    onFeedbinClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    selectedAccount: SyncAccounts? = null,
) {
    val strings = LocalFeedFlowStrings.current
    val (backupAccounts, readerAccounts) = remember(accounts) {
        accounts.filter { it != SyncAccounts.LOCAL }.partition { it.isBackupProvider() }
    }
    val sections = listOf(
        AccountSection(strings.accountsBackupServicesTitle, strings.accountsBackupDescription, backupAccounts),
        AccountSection(strings.accountsReaderServicesTitle, strings.accountsReaderDescription, readerAccounts),
    ).filter { it.accounts.isNotEmpty() }

    LazyColumn(
        modifier = modifier,
        contentPadding = contentPadding,
    ) {
        item {
            AccountsIntro(isAccountConnected = syncAccount != SyncAccounts.LOCAL)
        }

        sections.forEach { section ->
            item(key = section.title) {
                AccountSectionHeader(section)
            }
            items(section.accounts, key = { it.name }) { account ->
                AccountRow(
                    account = account,
                    isConnected = syncAccount == account,
                    isEnabled = syncAccount == SyncAccounts.LOCAL || syncAccount == account,
                    isSelected = account == selectedAccount,
                    onClick = when (account) {
                        SyncAccounts.DROPBOX -> onDropboxCLick
                        SyncAccounts.GOOGLE_DRIVE -> onGoogleDriveClick
                        SyncAccounts.ICLOUD -> onICloudClick
                        SyncAccounts.LOCAL -> ({ })
                        SyncAccounts.FRESH_RSS -> onFreshRssClick
                        SyncAccounts.MINIFLUX -> onMinifluxClick
                        SyncAccounts.BAZQUX -> onBazquxClick
                        SyncAccounts.FEEDBIN -> onFeedbinClick
                    },
                )
            }
        }
    }
}

@Composable
private fun AccountsIntro(isAccountConnected: Boolean) {
    val strings = LocalFeedFlowStrings.current
    Column(
        modifier = Modifier.padding(horizontal = Spacing.regular),
        verticalArrangement = Arrangement.spacedBy(Spacing.small),
    ) {
        Text(
            text = strings.accountsDescription,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (isAccountConnected) {
            Text(
                modifier = Modifier.testTag(AccountE2eIds.SINGLE_PROVIDER_EXPLANATION),
                text = strings.accountsSingleProviderExplanation,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun AccountSectionHeader(section: AccountSection) {
    Column(
        modifier = Modifier
            .padding(horizontal = Spacing.regular)
            .padding(top = Spacing.medium, bottom = Spacing.small),
    ) {
        Text(
            modifier = Modifier.semantics { heading() },
            text = section.title,
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            text = section.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun AccountRow(
    account: SyncAccounts,
    isConnected: Boolean,
    isEnabled: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .testTag(AccountE2eIds.providerRow(account))
            .padding(horizontal = Spacing.regular)
            .clip(RoundedCornerShape(size = 8.dp))
            .background(
                color = if (isSelected) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
            )
            .clickable(enabled = isEnabled, onClick = onClick)
            .alpha(alpha = if (isEnabled) 1f else 0.5f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountsItem(
            modifier = Modifier.weight(1f),
            title = account.getTitle(),
            icon = account.getIcon(),
        )

        if (isConnected) {
            Icon(
                modifier = Modifier.padding(horizontal = Spacing.regular),
                imageVector = Icons.Filled.Check,
                contentDescription = LocalFeedFlowStrings.current.accountsConnectedStatus,
            )
        }
    }
}

private fun SyncAccounts.getTitle() =
    when (this) {
        SyncAccounts.DROPBOX -> "Dropbox"
        SyncAccounts.GOOGLE_DRIVE -> "Google Drive"
        SyncAccounts.LOCAL -> "Local"
        SyncAccounts.ICLOUD -> "iCloud"
        SyncAccounts.FRESH_RSS -> "FreshRSS"
        SyncAccounts.MINIFLUX -> "Miniflux"
        SyncAccounts.BAZQUX -> "BazQux"
        SyncAccounts.FEEDBIN -> "Feedbin"
    }

private fun SyncAccounts.getIcon() =
    when (this) {
        SyncAccounts.DROPBOX -> Dropbox
        SyncAccounts.GOOGLE_DRIVE -> GoogleDriveLogo
        SyncAccounts.ICLOUD -> Cloud
        SyncAccounts.LOCAL -> Dropbox
        SyncAccounts.FRESH_RSS -> FreshRSS
        SyncAccounts.MINIFLUX -> Miniflux
        SyncAccounts.BAZQUX -> Bazqux
        SyncAccounts.FEEDBIN -> Feedbin
    }

@Composable
private fun AccountsItem(
    title: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(
            horizontal = Spacing.small,
            vertical = Spacing.regular,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.regular),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

private data class AccountSection(
    val title: String,
    val description: String,
    val accounts: List<SyncAccounts>,
)
