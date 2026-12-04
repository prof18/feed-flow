package com.prof18.feedflow.shared.utils

import okhttp3.Interceptor
import okhttp3.Interceptor.Chain
import okhttp3.Response
import java.io.IOException

/**
 * OkHttp throws IllegalArgumentException for hosts it refuses, also for hosts from a redirect.
 * Outside an IOException it kills the process, so fail the call like any other network error.
 */
internal class UnsafeHostInterceptor : Interceptor {
    override fun intercept(chain: Chain): Response =
        try {
            chain.proceed(chain.request())
        } catch (e: IllegalArgumentException) {
            throw IOException(e.message, e)
        }
}
