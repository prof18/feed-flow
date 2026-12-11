package com.prof18.feedflow.desktop.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowScope

@Composable
internal fun Dialog(
    title: String,
    onCloseRequest: () -> Unit,
    size: DpSize = DpSize(400.dp, 300.dp),
    resizable: Boolean = true,
    extendBehindTitleBar: Boolean = false,
    alertStyle: Boolean = false,
    activationRequest: Int = 0,
    modalityType: java.awt.Dialog.ModalityType = java.awt.Dialog.ModalityType.DOCUMENT_MODAL,
    content: @Composable DialogWindowScope.() -> Unit,
) {
    DesktopDialogWindow(
        title = title,
        size = size,
        onCloseRequest = onCloseRequest,
        resizable = resizable,
        extendBehindTitleBar = extendBehindTitleBar,
        alertStyle = alertStyle,
        activationRequest = activationRequest,
        modalityType = modalityType,
    ) { content() }
}
