package com.prof18.feedflow.android.settings.about

import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ReportIssueMailTest {

    @Test
    fun opensMailWithoutCopyingWhenAMailAppExists() {
        var copies = 0

        openMailOrCopyAddress(
            startMail = {},
            copyAddress = { copies++ },
        )

        assertEquals(0, copies)
    }

    @Test
    fun copiesAddressWhenNoMailAppExists() {
        var copies = 0

        openMailOrCopyAddress(
            startMail = { throw ActivityNotFoundException() },
            copyAddress = { copies++ },
        )

        assertEquals(1, copies)
    }
}
