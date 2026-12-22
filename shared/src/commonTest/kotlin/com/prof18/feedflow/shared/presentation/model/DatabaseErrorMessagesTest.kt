package com.prof18.feedflow.shared.presentation.model

import com.prof18.feedflow.core.model.DatabaseError
import com.prof18.feedflow.i18n.EnFeedFlowStrings
import kotlin.test.Test
import kotlin.test.assertEquals

class DatabaseErrorMessagesTest {
    @Test
    fun `a failed save says the changes were not saved`() {
        assertEquals(
            "Couldn't save your changes. Try again in a moment. Error code: DB3",
            EnFeedFlowStrings.databaseErrorMessage(DatabaseError.SaveFailed),
        )
    }

    @Test
    fun `a failed read says the articles were not loaded`() {
        assertEquals(
            "Couldn't load your articles. If this keeps happening, restart FeedFlow. Error code: DB1",
            EnFeedFlowStrings.databaseErrorMessage(DatabaseError.FeedRetrievalFailed),
        )
    }
}
