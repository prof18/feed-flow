package com.prof18.feedflow.shared.utils

import com.dropbox.core.BadResponseCodeException
import com.dropbox.core.NetworkIOException
import com.dropbox.core.RetryException
import com.dropbox.core.ServerException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal fun Throwable.isTemporaryNetworkError(): Boolean = when (this) {
    is NetworkIOException -> true
    is SocketException -> true
    is SocketTimeoutException -> true
    is UnknownHostException -> true
    // Dropbox-side outages: 500 and 503/429 have dedicated types, other 5xx arrive as bad response codes.
    is ServerException -> true
    is RetryException -> true
    is BadResponseCodeException -> statusCode in SERVER_ERROR_STATUS_CODES
    else -> cause?.isTemporaryNetworkError() ?: false
}

private val SERVER_ERROR_STATUS_CODES = 500..599
