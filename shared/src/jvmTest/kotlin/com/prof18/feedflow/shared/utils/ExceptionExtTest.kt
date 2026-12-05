package com.prof18.feedflow.shared.utils

import com.dropbox.core.BadResponseCodeException
import com.dropbox.core.NetworkIOException
import com.dropbox.core.RetryException
import com.dropbox.core.ServerException
import com.prof18.feedflow.feedsync.dropbox.DropboxDownloadException
import com.prof18.feedflow.feedsync.dropbox.DropboxUploadException
import java.io.IOException
import java.net.SocketException
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExceptionExtTest {

    @Test
    fun `isTemporaryNetworkError returns true for wrapped Dropbox network failures`() {
        val exception = DropboxDownloadException(
            exceptionCause = NetworkIOException(IOException("timeout")),
        )

        assertTrue(exception.isTemporaryNetworkError())
    }

    @Test
    fun `isTemporaryNetworkError returns true for nested socket timeout failures`() {
        val exception = IllegalStateException(
            "wrapper",
            RuntimeException(SocketTimeoutException("timeout")),
        )

        assertTrue(exception.isTemporaryNetworkError())
    }

    @Test
    fun `isTemporaryNetworkError returns true for socket connection resets`() {
        assertTrue(SocketException("Connection reset").isTemporaryNetworkError())
    }

    @Test
    fun `isTemporaryNetworkError returns true for nested socket failures`() {
        val exception = IllegalStateException(
            "wrapper",
            RuntimeException(SocketException("Connection reset")),
        )

        assertTrue(exception.isTemporaryNetworkError())
    }

    @Test
    fun `isTemporaryNetworkError returns true for wrapped Dropbox server error responses`() {
        val exception = DropboxUploadException(
            exceptionCause = BadResponseCodeException("request-id", "unexpected HTTP status code: 501: null", 501),
        )

        assertTrue(exception.isTemporaryNetworkError())
    }

    @Test
    fun `isTemporaryNetworkError returns true for Dropbox server and retry exceptions`() {
        assertTrue(ServerException("request-id", "500").isTemporaryNetworkError())
        assertTrue(RetryException("request-id", "503").isTemporaryNetworkError())
    }

    @Test
    fun `isTemporaryNetworkError returns false for Dropbox client error responses`() {
        val exception = DropboxUploadException(
            exceptionCause = BadResponseCodeException("request-id", "unexpected HTTP status code: 404", 404),
        )

        assertFalse(exception.isTemporaryNetworkError())
    }

    @Test
    fun `isTemporaryNetworkError returns false for non network failures`() {
        assertFalse(IllegalStateException("boom").isTemporaryNetworkError())
    }
}
