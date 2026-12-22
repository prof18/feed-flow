package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.DataNotFound
import com.prof18.feedflow.core.model.Failure
import com.prof18.feedflow.core.model.NetworkFailure
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import kotlin.test.Test
import kotlin.test.assertEquals

class ServerAccountErrorMessagesTest {

    @Test
    fun `an unreachable server points at the URL when the service has one`() {
        assertError(
            failure = NetworkFailure.NoConnection,
            account = SyncAccounts.FRESH_RSS,
            field = ServerLoginField.ServerUrl,
            message = "Couldn’t reach the server. Check the URL and your connection.",
        )
        assertError(
            failure = NetworkFailure.NoConnection,
            account = SyncAccounts.FEEDBIN,
            field = null,
            message = "Couldn’t reach the server. Check your connection.",
        )
    }

    @Test
    fun `a sync that cannot reach the server leaves the URL out because the form is gone`() {
        assertEquals(
            "Couldn’t reach the server. Check your connection.",
            EnFeedFlowStrings.serverAccountErrorMessage(
                error = ServerAccountError.Sync(NetworkFailure.NoConnection),
                account = SyncAccounts.FRESH_RSS,
            ),
        )
    }

    @Test
    fun `an untrusted certificate has its own message`() = assertError(
        failure = NetworkFailure.UntrustedCertificate,
        account = SyncAccounts.MINIFLUX,
        field = ServerLoginField.ServerUrl,
        message = "Couldn’t verify the server’s certificate. Self-signed certificates aren’t supported.",
    )

    @Test
    fun `a missing endpoint blames the URL only when the service has one`() {
        assertError(
            failure = DataNotFound,
            account = SyncAccounts.FRESH_RSS,
            field = ServerLoginField.ServerUrl,
            message = "Nothing found at this server URL. Check the URL and try again.",
        )
        assertError(
            failure = DataNotFound,
            account = SyncAccounts.FEEDBIN,
            field = null,
            message = GENERIC_MESSAGE,
        )
    }

    @Test
    fun `a server failure blames no field`() = assertError(
        failure = NetworkFailure.ServerFailure,
        account = SyncAccounts.FRESH_RSS,
        field = null,
        message = GENERIC_MESSAGE,
    )

    private fun assertError(failure: Failure, account: SyncAccounts, field: ServerLoginField?, message: String) {
        val error = ServerAccountError.Login(failure, failure.loginField(account))
        assertEquals(field, error.field)
        assertEquals(message, EnFeedFlowStrings.serverAccountErrorMessage(error, account))
    }

    private companion object {
        const val GENERIC_MESSAGE = "Something went wrong. Try again."
    }
}
