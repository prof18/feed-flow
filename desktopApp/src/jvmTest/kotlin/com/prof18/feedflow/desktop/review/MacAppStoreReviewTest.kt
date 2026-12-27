package com.prof18.feedflow.desktop.review

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MacAppStoreReviewTest {

    private val events = mutableListOf<String>()

    @Test
    fun `a due review is saved before StoreKit is called`() = runTest {
        requestReviewWhenDue(
            isReviewDue = flowOf(false, true),
            onReviewShown = { events += "saved" },
            requestReview = { events += "requested" },
        )

        assertEquals(listOf("saved", "requested"), events)
    }
}
