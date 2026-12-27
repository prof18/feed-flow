package com.prof18.feedflow.desktop.tips

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.desktop.purchases.StorePackage
import com.prof18.feedflow.desktop.settings.SettingsBlock
import com.prof18.feedflow.desktop.settings.SettingsPage
import com.prof18.feedflow.desktop.settings.SettingsRow
import com.prof18.feedflow.desktop.settings.SettingsSection
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.ProgressButtonLabel
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.CircularProgressIndicator
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun SupportPane(viewModel: TipsViewModel) {
    val state by viewModel.state.collectAsState()
    DisposableEffect(viewModel) {
        viewModel.load()
        onDispose { viewModel.onPageClosed() }
    }
    SupportPane(state = state, onBuy = viewModel::buy, onRetry = viewModel::load)
}

@Composable
internal fun SupportPane(
    state: TipsState,
    onBuy: (StorePackage) -> Unit,
    onRetry: () -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    SettingsPage(title = strings.supportTheProject) {
        (state as? TipsState.Ready)?.message?.let { TipsMessageText(it) }
        SettingsSection(title = strings.supportPaywallTitle) {
            when (state) {
                TipsState.Loading -> SettingsBlock {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                    }
                }
                TipsState.Unavailable -> SettingsRow(
                    title = strings.supportTipsUnavailableTitle,
                    supportingText = strings.supportTipsUnavailableMessage,
                    trailing = { OutlinedButton(onClick = onRetry) { Text(strings.retryButton) } },
                )
                is TipsState.Ready -> {
                    SettingsBlock { Text(strings.supportPaywallDescription) }
                    state.packages.forEach { tip ->
                        SettingsRow(
                            title = tip.title,
                            trailing = {
                                OutlinedButton(
                                    onClick = { onBuy(tip) },
                                    modifier = Modifier.semantics { contentDescription = "${tip.title}, ${tip.price}" },
                                    enabled = state.buyingId == null,
                                ) {
                                    ProgressButtonLabel(tip.price, busy = state.buyingId == tip.id)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TipsMessageText(message: TipsMessage) {
    val strings = LocalFeedFlowStrings.current
    Column(
        modifier = Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        when (message) {
            TipsMessage.THANK_YOU -> {
                Text(strings.supportPurchaseThankYouTitle, fontWeight = FontWeight.SemiBold)
                Text(strings.supportPurchaseThankYouMessage)
            }
            TipsMessage.PENDING -> Text(strings.supportPurchasePending)
            TipsMessage.FAILED -> Text(strings.supportPurchaseFailed, color = JewelTheme.globalColors.text.error)
        }
    }
}
