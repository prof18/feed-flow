package com.prof18.feedflow.feedsync.networkcore

import com.prof18.feedflow.core.model.DataResult
import com.prof18.feedflow.core.model.NetworkFailure
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSError
import platform.Foundation.NSURLErrorCannotConnectToHost
import platform.Foundation.NSURLErrorDomain
import platform.Foundation.NSURLErrorServerCertificateUntrusted
import kotlin.test.Test
import kotlin.test.assertEquals

class NetworkExecutorIosTest {

    @Test
    fun `executeNetwork maps an unreachable host to NoConnection`() = runTest {
        val result = executeNetwork<String> { throw requestException(NSURLErrorCannotConnectToHost) }

        assertEquals(DataResult.Error(NetworkFailure.NoConnection), result)
    }

    @Test
    fun `executeNetwork maps an untrusted server certificate to UntrustedCertificate`() = runTest {
        val result = executeNetwork<String> { throw requestException(NSURLErrorServerCertificateUntrusted) }

        assertEquals(DataResult.Error(NetworkFailure.UntrustedCertificate), result)
    }

    private fun requestException(code: Long) = DarwinHttpRequestException(
        NSError.errorWithDomain(domain = NSURLErrorDomain, code = code, userInfo = null),
    )
}
