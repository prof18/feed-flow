package com.prof18.feedflow.feedsync.networkcore

import com.prof18.feedflow.core.model.DataResult
import com.prof18.feedflow.core.model.NetworkFailure
import kotlinx.coroutines.test.runTest
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.Test
import kotlin.test.assertEquals

class NetworkExecutorJvmTest {

    @Test
    fun `executeNetwork maps missing connection errors to NoConnection`() = runTest {
        val result = executeNetwork<String> { throw UnknownHostException("no connection") }

        assertEquals(DataResult.Error(NetworkFailure.NoConnection), result)
    }

    @Test
    fun `executeNetwork maps refused and timed out connections to NoConnection`() = runTest {
        val refused = executeNetwork<String> { throw ConnectException("refused") }
        val timedOut = executeNetwork<String> { throw SocketTimeoutException("timed out") }

        assertEquals(DataResult.Error(NetworkFailure.NoConnection), refused)
        assertEquals(DataResult.Error(NetworkFailure.NoConnection), timedOut)
    }

    @Test
    fun `executeNetwork maps an invalid server certificate to UntrustedCertificate`() = runTest {
        val handshakeFailure = SSLHandshakeException("handshake failed").apply {
            initCause(CertificateException("self-signed"))
        }

        val result = executeNetwork<String> { throw handshakeFailure }

        assertEquals(DataResult.Error(NetworkFailure.UntrustedCertificate), result)
    }
}
