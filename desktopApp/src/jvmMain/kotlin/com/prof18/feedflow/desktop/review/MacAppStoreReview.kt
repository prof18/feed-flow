package com.prof18.feedflow.desktop.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.prof18.feedflow.core.utils.getDesktopOS
import com.prof18.feedflow.core.utils.isMacOs
import com.prof18.feedflow.shared.presentation.ReviewViewModel
import com.sun.jna.NativeLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.koin.compose.viewmodel.koinViewModel
import java.util.prefs.Preferences

@Composable
internal fun MacAppStoreReviewEffect(isWindowVisible: Boolean) {
    if (!isWindowVisible || !isMacAppStoreBuild()) return
    val reviewViewModel = koinViewModel<ReviewViewModel>()
    LaunchedEffect(reviewViewModel) {
        requestReviewWhenDue(
            isReviewDue = reviewViewModel.canShowReviewDialog,
            onReviewShown = {
                reviewViewModel.onReviewShown()
                // Java can take a minute to write preferences, too late if StoreKit crashes.
                withContext(Dispatchers.IO) { runCatching { Preferences.userRoot().flush() } }
            },
            requestReview = ::requestMacAppStoreReview,
        )
    }
}

private fun isMacAppStoreBuild(): Boolean =
    getDesktopOS().isMacOs() && System.getenv("APP_SANDBOX_CONTAINER_ID") != null

internal suspend fun requestReviewWhenDue(
    isReviewDue: Flow<Boolean>,
    onReviewShown: suspend () -> Unit,
    requestReview: () -> Unit,
) {
    isReviewDue.collect { isDue ->
        if (isDue) {
            // Saved first: a native crash can't be caught, and must not repeat at every launch.
            onReviewShown()
            requestReview()
        }
    }
}

private fun requestMacAppStoreReview() {
    runCatching {
        NativeLibrary.getInstance("StoreKit")
        val objc = NativeLibrary.getInstance("objc")
        val selector = objc.getFunction("sel_registerName")
        val requestReview = selector.invokePointer(arrayOf("requestReview"))
        val controller = objc.getFunction("objc_getClass").invokePointer(arrayOf("SKStoreReviewController"))
        objc.getFunction("class_getClassMethod").invokePointer(arrayOf(controller, requestReview)) ?: return
        // Queued on the AppKit main thread without waiting: this runs on the AWT event thread.
        val onMainThread = selector.invokePointer(arrayOf("performSelectorOnMainThread:withObject:waitUntilDone:"))
        val doNotWait: Byte = 0
        objc.getFunction("objc_msgSend")
            .invokeVoid(arrayOf(controller, onMainThread, requestReview, null, doNotWait))
    }
}
