package com.prof18.feedflow.desktop.shortcuts

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.desktop.reaadermode.rememberReaderScrollKeys
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.DesktopDesignTokens
import com.prof18.feedflow.desktop.ui.components.Dialog
import com.prof18.feedflow.desktop.ui.components.FeedFlowVerticalScrollbar
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun KeyboardShortcutsWindow(onCloseRequest: () -> Unit, activationRequest: Int) {
    val strings = LocalFeedFlowStrings.current
    Dialog(
        title = strings.keyboardShortcutsTitle,
        size = DpSize(560.dp, 680.dp),
        onCloseRequest = onCloseRequest,
        activationRequest = activationRequest,
        modalityType = java.awt.Dialog.ModalityType.MODELESS,
    ) {
        val os = remember { getDesktopOS() }
        val sections = remember(strings) { keyboardShortcutSections(os, strings) }
        KeyboardShortcutsContent(sections)
    }
}

@Composable
private fun KeyboardShortcutsContent(sections: List<ShortcutSection>) {
    val scrollState = rememberScrollState()
    // The list holds no focusable element, so the column takes focus to scroll with the keyboard.
    val scrollKeys = rememberReaderScrollKeys(scrollState, enabled = true)
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    Box(Modifier.fillMaxSize().padding(DesktopDesignTokens.spacePanel)) {
        Column(
            modifier = Modifier.fillMaxSize()
                .focusRequester(focusRequester)
                .focusable()
                .onKeyEvent(scrollKeys)
                .verticalScroll(scrollState)
                .padding(end = DesktopDesignTokens.spaceSection),
            verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spacePanel),
        ) {
            sections.forEach { section -> ShortcutSectionBlock(section) }
        }
        FeedFlowVerticalScrollbar(scrollState)
    }
}

@Composable
private fun ShortcutSectionBlock(section: ShortcutSection) {
    Column(verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceMedium)) {
        Text(section.title, style = DesktopDesignTokens.sectionHeading)
        section.rows.forEach { row -> ShortcutRowLine(row) }
    }
}

@Composable
private fun ShortcutRowLine(row: ShortcutRow) {
    val muted = JewelTheme.globalColors.text.info
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceSection),
        verticalAlignment = Alignment.Top,
    ) {
        Text(row.description, modifier = Modifier.weight(1f))
        Text(
            buildAnnotatedString {
                row.keys.forEachIndexed { index, key ->
                    if (index > 0) withStyle(SpanStyle(color = muted)) { append(" / ") }
                    append(key)
                }
            },
        )
    }
}
