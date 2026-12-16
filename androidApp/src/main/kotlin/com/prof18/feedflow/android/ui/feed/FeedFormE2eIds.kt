package com.prof18.feedflow.android.ui.feed

object FeedFormE2eIds {
    const val ADD_FEED_URL_INPUT = "add_feed_url_input"
    const val ADD_FEED_SAVE_BUTTON = "add_feed_save_button"
    const val ADD_FEED_ANYWAY_BUTTON = "add_feed_anyway_button"
    const val ADD_FEED_HIDE_YOUTUBE_SHORTS = "add_feed_hide_youtube_shorts"
    const val NAME_INPUT = "edit_feed_name"
    const val URL_INPUT = "edit_feed_url_input"
    const val EDIT_HIDE_YOUTUBE_SHORTS_TOGGLE = "edit_feed_hide_youtube_shorts_toggle"
    const val HIDDEN_TOGGLE = "edit_feed_hidden_toggle"
    const val HIDE_IMAGES_TOGGLE = "edit_feed_hide_images_toggle"
    const val KEEP_UNREAD_ON_SCROLL_TOGGLE = "edit_feed_keep_unread_on_scroll_toggle"
    const val PINNED_TOGGLE = "edit_feed_pinned_toggle"
    const val CATEGORY_SELECTOR = "edit_feed_category_selector"
    const val CATEGORY_SHEET_SAVE = "edit_feed_category_sheet_save"
    const val CATEGORY_SHEET_ADD = "edit_feed_category_sheet_add"
    const val CATEGORY_ADD_INPUT = "edit_feed_category_add_input"
    const val CATEGORY_ADD_CONFIRM = "edit_feed_category_add_confirm"
    const val CATEGORY_RENAME_INPUT = "edit_feed_category_rename_input"
    const val CATEGORY_RENAME_SAVE = "edit_feed_category_rename_save"
    const val SAVE_BUTTON = "edit_feed_save"
    const val NOTIFICATIONS_TOGGLE = "feed_form_notifications_toggle"

    fun categoryChip(label: String): String =
        "edit_feed_category_${label.toE2eIdSuffix()}"
}

private fun String.toE2eIdSuffix(): String =
    map { char ->
        if (char.isLetterOrDigit() || char == '_') {
            char.lowercaseChar()
        } else {
            '_'
        }
    }.joinToString(separator = "")
