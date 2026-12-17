package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.BazquxLoginFailure
import com.prof18.feedflow.core.model.DataNotFound
import com.prof18.feedflow.core.model.Failure
import com.prof18.feedflow.core.model.NetworkFailure
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.i18n.FeedFlowStrings

sealed class ServerAccountError {
    abstract val failure: Failure

    data class Login(
        override val failure: Failure,
        val field: ServerLoginField?,
    ) : ServerAccountError()

    data class Sync(override val failure: Failure) : ServerAccountError()
}

enum class ServerLoginField { ServerUrl, Credentials }

internal fun Failure.loginField(account: SyncAccounts): ServerLoginField? = when (this) {
    NetworkFailure.Unauthorised -> ServerLoginField.Credentials
    DataNotFound, NetworkFailure.NoConnection, NetworkFailure.UntrustedCertificate ->
        ServerLoginField.ServerUrl.takeIf { account.hasServerUrl() }
    else -> null
}

fun FeedFlowStrings.serverAccountErrorMessage(
    error: ServerAccountError,
    account: SyncAccounts,
): String = when (error.failure) {
    NetworkFailure.Unauthorised -> wrongCredentialsErrorMessage
    NetworkFailure.UntrustedCertificate -> serverCertificateErrorMessage
    NetworkFailure.NoConnection ->
        // After the login there is no URL field left to check
        if (error is ServerAccountError.Login && account.hasServerUrl()) {
            serverUnreachableErrorMessage
        } else {
            serverUnreachableNoUrlErrorMessage
        }
    DataNotFound -> if (account.hasServerUrl()) wrongUrlErrorMessage else genericErrorMessage
    NetworkFailure.BadToken ->
        if (account == SyncAccounts.MINIFLUX) minifluxBadTokenErrorMessage else genericErrorMessage
    BazquxLoginFailure.YearSubscriptionExpired -> bazquxLoginSubscriptionExpired
    BazquxLoginFailure.FreeTrialExpired -> bazquxLoginFreeTrialExpired
    else -> genericErrorMessage
}

private fun SyncAccounts.hasServerUrl(): Boolean =
    this == SyncAccounts.FRESH_RSS || this == SyncAccounts.MINIFLUX
