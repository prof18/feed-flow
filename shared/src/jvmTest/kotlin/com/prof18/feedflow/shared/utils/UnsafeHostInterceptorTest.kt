package com.prof18.feedflow.shared.utils

import co.touchlab.kermit.Logger
import com.prof18.feedflow.shared.di.createFeedHttpClient
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedHttpCacheStore
import okhttp3.Request
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertFailsWith

class UnsafeHostInterceptorTest {

    private val client = createFeedHttpClient(
        headers = emptyMap(),
        feedHttpCacheStore = FeedHttpCacheStore(
            currentTimeMillis = { 0L },
            logger = Logger.withTag("UnsafeHostInterceptorTest"),
        ),
    )

    @Test
    fun `a host OkHttp refuses fails the call with an IOException`() {
        val request = Request.Builder().url("https://l'humanité.fr/feed").build()

        assertFailsWith<IOException> { client.newCall(request).execute() }
    }
}
