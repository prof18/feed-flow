package com.prof18.feedflow.shared.domain.mappers

import com.prof18.feedflow.core.model.DateFormat
import com.prof18.feedflow.core.model.TimeFormat

data class FeedItemMappingSettings(
    val removeTitleFromDescription: Boolean = false,
    val hideDescription: Boolean = false,
    val hideImages: Boolean = false,
    val hideDate: Boolean = false,
    val dateFormat: DateFormat = DateFormat.NORMAL,
    val timeFormat: TimeFormat = TimeFormat.HOURS_24,
)

internal fun FeedItemMappingSettings.resolveSubtitle(title: String?, subtitle: String?): String? {
    // Rows without a title show the subtitle in its place, so hiding it would leave them empty
    if (hideDescription && title != null) return null
    val text = if (removeTitleFromDescription && title != null) {
        subtitle?.replace(title, "")?.replace("  ", "")?.trim()
    } else {
        subtitle
    }
    return text?.takeIf { it.isNotBlank() }
}
