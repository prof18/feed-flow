@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package com.prof18.feedflow.desktop.testing

import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.NativeClipboard
import androidx.compose.ui.platform.asAwtTransferable
import java.awt.datatransfer.DataFlavor

internal class TestClipboard : Clipboard {
    private var entry: ClipEntry? = null

    @Volatile
    var text: String? = null
        private set

    override suspend fun getClipEntry(): ClipEntry? = entry

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        entry = clipEntry
        text = clipEntry?.asAwtTransferable?.getTransferData(DataFlavor.stringFlavor) as? String
    }

    override val nativeClipboard: NativeClipboard = java.awt.datatransfer.Clipboard("test")
}
