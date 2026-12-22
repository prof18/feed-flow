package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.DatabaseError
import com.prof18.feedflow.core.model.ErrorCode
import com.prof18.feedflow.i18n.FeedFlowStrings

fun FeedFlowStrings.databaseErrorMessage(errorCode: ErrorCode): String =
    when (errorCode) {
        DatabaseError.SaveFailed -> databaseSaveError(errorCode.code)
        else -> databaseError(errorCode.code)
    }
