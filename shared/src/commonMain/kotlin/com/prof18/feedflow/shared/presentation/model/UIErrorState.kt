package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.ErrorCode

sealed class UIErrorState {
    data class DatabaseError(
        val errorCode: ErrorCode,
    ) : UIErrorState()
    data class SyncError(
        val errorCode: ErrorCode,
        val canRetry: Boolean = false,
    ) : UIErrorState()

    data object DeleteFeedSourceError : UIErrorState()

    data object Offline : UIErrorState()
}
