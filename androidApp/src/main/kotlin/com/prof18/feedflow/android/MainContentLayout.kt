package com.prof18.feedflow.android

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/** [nowPlaying] sits below [content] and has to pad itself for the navigation bar and the keyboard. */
@Composable
internal fun MainContentLayout(
    snackbarHostState: SnackbarHostState,
    nowPlaying: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier.weight(1f).then(
                if (nowPlaying != null) {
                    Modifier.consumeWindowInsets(WindowInsets.navigationBars.union(WindowInsets.ime))
                } else {
                    Modifier
                },
            ),
        ) {
            content()
            // Inside this box so the insets the Now playing bar covers are already consumed.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
            )
        }
        nowPlaying?.invoke()
    }
}
