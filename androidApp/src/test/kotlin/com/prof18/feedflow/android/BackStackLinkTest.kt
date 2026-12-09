package com.prof18.feedflow.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackStackLinkTest {

    @Test
    fun `filter links from notifications are not handled again on recreation`() {
        assertTrue(isBackStackLink("feedflow://feedsourcefilter/source-id"))
        assertTrue(isBackStackLink("feedflow://category/category-id"))
    }

    @Test
    fun `add feed links are not handled again on recreation`() {
        assertTrue(isBackStackLink("feed://example.com/feed.xml"))
    }

    @Test
    fun `article links, launches without data and other links are handled again`() {
        assertFalse(isBackStackLink("feedflow://feed/article-id"))
        assertFalse(isBackStackLink(null))
        assertFalse(isBackStackLink("https://example.com/article"))
    }
}
