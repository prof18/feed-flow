package com.prof18.feedflow.core.utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SentenceValueTest {
    @Test
    fun theValueIsFoundWhereTheTranslationPutsIt() {
        assertEquals("Als ".length, valueStartIn { "Als $it angemeldet" })
        assertEquals(0, valueStartIn { "$it としてログイン中" })
    }

    @Test
    fun aTranslationWithoutThePlaceholderHasNoValue() {
        assertNull(valueStartIn { "Signed in" })
    }
}
