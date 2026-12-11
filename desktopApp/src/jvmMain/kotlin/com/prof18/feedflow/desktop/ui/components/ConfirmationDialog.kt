package com.prof18.feedflow.desktop.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun ConfirmationDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String,
    destructive: Boolean = false,
) {
    var settled by remember { mutableStateOf(false) }
    val latestDismiss by rememberUpdatedState(onDismiss)
    val latestConfirm by rememberUpdatedState(onConfirm)
    val dismiss = {
        if (!settled) {
            settled = true
            latestDismiss()
        }
    }
    Dialog(title = title, onCloseRequest = dismiss, size = CONFIRMATION_DIALOG_SIZE, alertStyle = true) {
        ConfirmationContent(
            title = title,
            message = message,
            onConfirm = {
                if (!settled) {
                    settled = true
                    latestConfirm()
                    latestDismiss()
                }
            },
            onDismiss = dismiss,
            confirmLabel = confirmLabel,
            modifier = Modifier.fillMaxSize(),
            enabled = !settled,
            destructive = destructive,
        )
    }
}

@Composable
internal fun ConfirmationContent(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    confirmBusy: Boolean = false,
) {
    val strings = LocalFeedFlowStrings.current
    val initialFocus = remember { FocusRequester() }
    val actionHeight = with(LocalDensity.current) { JewelTheme.defaultTextStyle.lineHeight.toDp() } + 16.dp
    val buttonModifier = Modifier.heightIn(min = actionHeight)
    LaunchedEffect(Unit) { initialFocus.requestFocus() }
    Column(
        modifier = modifier.padding(DesktopDesignTokens.spacePanel),
        verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceSection),
    ) {
        Column(
            modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceLarge),
        ) {
            Text(
                title,
                style = DesktopDesignTokens.sectionHeading,
                modifier = Modifier.testTag("confirmation-title"),
            )
            Text(message)
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceMedium, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceMedium),
        ) {
            // Return activates the focused button, so the filled button is always the focused one:
            // Cancel for destructive actions, the action itself otherwise.
            DialogActionButtons(
                cancel = {
                    if (destructive) {
                        DefaultButton(
                            onClick = onDismiss,
                            enabled = enabled,
                            modifier = buttonModifier.focusRequester(initialFocus),
                        ) {
                            Text(strings.cancelButton)
                        }
                    } else {
                        OutlinedButton(onClick = onDismiss, enabled = enabled, modifier = buttonModifier) {
                            Text(strings.cancelButton)
                        }
                    }
                },
                primary = {
                    if (destructive) {
                        OutlinedButton(onClick = onConfirm, enabled = enabled, modifier = buttonModifier) {
                            ConfirmLabel(confirmLabel, confirmBusy, color = JewelTheme.globalColors.text.error)
                        }
                    } else {
                        DefaultButton(
                            onClick = onConfirm,
                            enabled = enabled,
                            modifier = buttonModifier.focusRequester(initialFocus),
                        ) {
                            ConfirmLabel(confirmLabel, confirmBusy)
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun ConfirmLabel(label: String, busy: Boolean, color: Color = Color.Unspecified) {
    if (busy) {
        ProgressButtonLabel(label, busy = true)
    } else {
        Text(label, color = color)
    }
}

private val CONFIRMATION_DIALOG_SIZE = DpSize(width = 400.dp, height = 250.dp)
