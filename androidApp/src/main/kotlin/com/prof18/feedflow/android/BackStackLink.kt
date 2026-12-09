package com.prof18.feedflow.android

import com.prof18.feedflow.core.utils.AddFeedLinkParser

/**
 * Whether [dataString] is a link that changes the back stack when handled: an add-feed link, or a
 * feed or category filter link from a notification. A recreated activity gets its last intent again,
 * and handling one of these a second time would undo the back stack it just restored.
 */
internal fun isBackStackLink(dataString: String?): Boolean {
    val link = dataString.orEmpty()
    return AddFeedLinkParser.parse(link) != null || FILTER_LINK_PREFIXES.any(link::startsWith)
}

private val FILTER_LINK_PREFIXES = listOf("feedflow://feedsourcefilter/", "feedflow://category/")
