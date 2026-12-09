package com.prof18.feedflow.android.settings.about

import android.content.ActivityNotFoundException

internal fun openMailOrCopyAddress(
    startMail: () -> Unit,
    copyAddress: () -> Unit,
) {
    try {
        startMail()
    } catch (_: ActivityNotFoundException) {
        copyAddress()
    }
}
