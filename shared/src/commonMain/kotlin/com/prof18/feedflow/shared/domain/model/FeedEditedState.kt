package com.prof18.feedflow.shared.domain.model

import com.prof18.feedflow.shared.domain.recovery.VerificationFailure

sealed class FeedEditedState {
    data object Idle : FeedEditedState()
    data object Loading : FeedEditedState()
    data class FeedEdited(
        val feedName: String,
        val shortsFilterFallback: Boolean = false,
    ) : FeedEditedState()

    sealed class Error : FeedEditedState() {
        data class FetchFailed(
            val statusCode: Int,
            val verificationUrl: String? = null,
            val blockedUntil: Long? = null,
            val challengedUrl: String? = null,
            val verificationTooEarly: Boolean = false,
        ) : Error()

        data class FeedAlreadyExists(val feedName: String) : Error()
        data object InvalidUrl : Error()
        data object InvalidTitleLink : Error()
        data object GenericError : Error()
        data class VerificationFailed(val reason: VerificationFailure) : Error()
    }
}
