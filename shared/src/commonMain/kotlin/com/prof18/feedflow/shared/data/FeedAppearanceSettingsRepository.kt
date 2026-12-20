package com.prof18.feedflow.shared.data

import com.prof18.feedflow.core.model.DateFormat
import com.prof18.feedflow.core.model.DescriptionLineLimit
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeActions
import com.prof18.feedflow.core.model.SwipeDirection
import com.prof18.feedflow.core.model.TimeFormat
import com.prof18.feedflow.shared.domain.mappers.FeedItemMappingSettings
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FeedAppearanceSettingsRepository(
    private val settings: Settings,
) {
    private val swipeActionsMutableFlow = MutableStateFlow(
        SwipeActions(
            leftSwipeAction = getSwipeAction(SwipeDirection.LEFT),
            rightSwipeAction = getSwipeAction(SwipeDirection.RIGHT),
        ),
    )
    val swipeActions: StateFlow<SwipeActions> = swipeActionsMutableFlow.asStateFlow()

    private val feedLayoutMutableFlow = MutableStateFlow(getFeedLayout())
    val feedLayout: StateFlow<FeedLayout> = feedLayoutMutableFlow.asStateFlow()

    private val gridLayoutEnabledMutableFlow = MutableStateFlow(getGridLayoutEnabled())
    val gridLayoutEnabled: StateFlow<Boolean> = gridLayoutEnabledMutableFlow.asStateFlow()

    private val hideUnreadDotMutableFlow = MutableStateFlow(getHideUnreadDot())
    val hideUnreadDot: StateFlow<Boolean> = hideUnreadDotMutableFlow.asStateFlow()

    private val hideUnreadCountMutableFlow = MutableStateFlow(getHideUnreadCount())
    val hideUnreadCount: StateFlow<Boolean> = hideUnreadCountMutableFlow.asStateFlow()

    private val hideFeedSourceMutableFlow = MutableStateFlow(getHideFeedSource())
    val hideFeedSource: StateFlow<Boolean> = hideFeedSourceMutableFlow.asStateFlow()

    private val descriptionLineLimitMutableFlow = MutableStateFlow(getDescriptionLineLimit())
    val descriptionLineLimit: StateFlow<DescriptionLineLimit> = descriptionLineLimitMutableFlow.asStateFlow()

    private val feedOrderMutableFlow = MutableStateFlow(getFeedOrder())
    val feedOrder: StateFlow<FeedOrder> = feedOrderMutableFlow.asStateFlow()

    fun getHideUnreadDot(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.HIDE_UNREAD_DOT.name, false)

    fun setHideUnreadDot(value: Boolean) {
        settings.set(FeedAppearanceSettingsFields.HIDE_UNREAD_DOT.name, value)
        hideUnreadDotMutableFlow.update { value }
    }

    fun getHideUnreadCount(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.HIDE_UNREAD_COUNT.name, false)

    fun setHideUnreadCount(value: Boolean) {
        settings.set(FeedAppearanceSettingsFields.HIDE_UNREAD_COUNT.name, value)
        hideUnreadCountMutableFlow.update { value }
    }

    fun getHideFeedSource(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.HIDE_FEED_SOURCE.name, false)

    fun setHideFeedSource(value: Boolean) {
        settings.set(FeedAppearanceSettingsFields.HIDE_FEED_SOURCE.name, value)
        hideFeedSourceMutableFlow.update { value }
    }

    fun getDescriptionLineLimit(): DescriptionLineLimit =
        settings.getString(FeedAppearanceSettingsFields.DESCRIPTION_LINE_LIMIT.name, DescriptionLineLimit.THREE.name)
            .let { DescriptionLineLimit.valueOf(it) }

    fun setDescriptionLineLimit(limit: DescriptionLineLimit) {
        settings.set(FeedAppearanceSettingsFields.DESCRIPTION_LINE_LIMIT.name, limit.name)
        descriptionLineLimitMutableFlow.update { limit }
    }

    fun getRemoveTitleFromDescription(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.REMOVE_TITLE_FROM_DESCRIPTION.name, false)

    fun setRemoveTitleFromDescription(value: Boolean) =
        settings.set(FeedAppearanceSettingsFields.REMOVE_TITLE_FROM_DESCRIPTION.name, value)

    fun getHideDescription(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.HIDE_DESCRIPTION.name, false)

    fun setHideDescription(value: Boolean) =
        settings.set(FeedAppearanceSettingsFields.HIDE_DESCRIPTION.name, value)

    fun getHideAuthor(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.HIDE_AUTHOR.name, false)

    fun setHideAuthor(value: Boolean) =
        settings.set(FeedAppearanceSettingsFields.HIDE_AUTHOR.name, value)

    fun getFeedListFontScaleFactor(): Int =
        settings.getInt(
            FeedAppearanceSettingsFields.FEED_LIST_FONT_SCALE_FACTOR.name,
            DEFAULT_FEED_LIST_FONT_SCALE_FACTOR,
        )

    fun setFeedListFontScaleFactor(value: Int) =
        settings.set(FeedAppearanceSettingsFields.FEED_LIST_FONT_SCALE_FACTOR.name, value)

    fun getHideImages(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.HIDE_IMAGES.name, false)

    fun setHideImages(value: Boolean) =
        settings.set(FeedAppearanceSettingsFields.HIDE_IMAGES.name, value)

    fun getHideDate(): Boolean =
        settings.getBoolean(FeedAppearanceSettingsFields.HIDE_DATE.name, false)

    fun setHideDate(value: Boolean) =
        settings.set(FeedAppearanceSettingsFields.HIDE_DATE.name, value)

    fun getSwipeAction(direction: SwipeDirection): SwipeActionType {
        val fieldName = when (direction) {
            SwipeDirection.LEFT -> FeedAppearanceSettingsFields.LEFT_SWIPE_ACTION.name
            SwipeDirection.RIGHT -> FeedAppearanceSettingsFields.RIGHT_SWIPE_ACTION.name
        }
        return settings.getString(fieldName, SwipeActionType.NONE.name)
            .let { SwipeActionType.valueOf(it) }
    }

    fun setSwipeAction(direction: SwipeDirection, action: SwipeActionType) {
        val fieldName = when (direction) {
            SwipeDirection.LEFT -> FeedAppearanceSettingsFields.LEFT_SWIPE_ACTION.name
            SwipeDirection.RIGHT -> FeedAppearanceSettingsFields.RIGHT_SWIPE_ACTION.name
        }
        settings[fieldName] = action.name

        swipeActionsMutableFlow.update { currentSwipeActions ->
            when (direction) {
                SwipeDirection.LEFT -> currentSwipeActions.copy(leftSwipeAction = action)
                SwipeDirection.RIGHT -> currentSwipeActions.copy(rightSwipeAction = action)
            }
        }
    }

    fun getDateFormat(): DateFormat =
        settings.getString(FeedAppearanceSettingsFields.DATE_FORMAT.name, DateFormat.NORMAL.name)
            .let { DateFormat.valueOf(it) }

    fun setDateFormat(format: DateFormat) {
        settings.set(FeedAppearanceSettingsFields.DATE_FORMAT.name, format.name)
        saveWidgetDateSettings(format, getTimeFormat())
    }

    fun getTimeFormat(): TimeFormat =
        settings.getString(FeedAppearanceSettingsFields.TIME_FORMAT.name, TimeFormat.HOURS_24.name)
            .let { TimeFormat.valueOf(it) }

    fun setTimeFormat(format: TimeFormat) {
        settings.set(FeedAppearanceSettingsFields.TIME_FORMAT.name, format.name)
        saveWidgetDateSettings(getDateFormat(), format)
    }

    internal fun getFeedItemMappingSettings(): FeedItemMappingSettings = FeedItemMappingSettings(
        removeTitleFromDescription = getRemoveTitleFromDescription(),
        hideDescription = getHideDescription(),
        hideAuthor = getHideAuthor(),
        hideImages = getHideImages(),
        hideDate = getHideDate(),
        dateFormat = getDateFormat(),
        timeFormat = getTimeFormat(),
    )

    fun getFeedOrder(): FeedOrder =
        settings.getString(FeedAppearanceSettingsFields.FEED_ORDER.name, FeedOrder.NEWEST_FIRST.name)
            .let { FeedOrder.valueOf(it) }

    fun setFeedOrder(order: FeedOrder) {
        settings[FeedAppearanceSettingsFields.FEED_ORDER.name] = order.name
        feedOrderMutableFlow.update { order }
    }

    fun getFeedLayout(): FeedLayout {
        val storedLayout = settings.getString(FeedAppearanceSettingsFields.FEED_LAYOUT.name, FeedLayout.LIST.name)
        if (storedLayout == FeedLayout.GRID.name) {
            settings[FeedAppearanceSettingsFields.FEED_LAYOUT.name] = FeedLayout.BIG_IMAGE.name
            settings[FeedAppearanceSettingsFields.GRID_LAYOUT_ENABLED.name] = true
            return FeedLayout.BIG_IMAGE
        }
        return runCatching { FeedLayout.valueOf(storedLayout) }
            .getOrDefault(FeedLayout.LIST)
            .normalizeForFeedListSetting()
    }

    fun setFeedLayout(feedLayout: FeedLayout) {
        val normalizedLayout = feedLayout.normalizeForFeedListSetting()
        settings[FeedAppearanceSettingsFields.FEED_LAYOUT.name] = normalizedLayout.name
        feedLayoutMutableFlow.update { normalizedLayout }
        if (feedLayout == FeedLayout.GRID) {
            setGridLayoutEnabled(true)
        } else {
            gridLayoutEnabledMutableFlow.update { getGridLayoutEnabled(normalizedLayout) }
        }
    }

    fun getGridLayoutEnabled(): Boolean =
        getGridLayoutEnabled(getFeedLayout())

    private fun getGridLayoutEnabled(feedLayout: FeedLayout): Boolean =
        settings.getBoolean(
            key = FeedAppearanceSettingsFields.GRID_LAYOUT_ENABLED.name,
            defaultValue = feedLayout == FeedLayout.BIG_IMAGE,
        )

    fun setGridLayoutEnabled(isEnabled: Boolean) {
        settings[FeedAppearanceSettingsFields.GRID_LAYOUT_ENABLED.name] = isEnabled
        gridLayoutEnabledMutableFlow.update { isEnabled }
    }

    private companion object {
        const val DEFAULT_FEED_LIST_FONT_SCALE_FACTOR = 0
    }
}

private fun FeedLayout.normalizeForFeedListSetting(): FeedLayout =
    if (this == FeedLayout.GRID) FeedLayout.BIG_IMAGE else this

private enum class FeedAppearanceSettingsFields {
    FEED_ORDER,
    REMOVE_TITLE_FROM_DESCRIPTION,
    HIDE_DESCRIPTION,
    HIDE_AUTHOR,
    FEED_LIST_FONT_SCALE_FACTOR,
    HIDE_IMAGES,
    HIDE_DATE,
    LEFT_SWIPE_ACTION,
    RIGHT_SWIPE_ACTION,
    DATE_FORMAT,
    TIME_FORMAT,
    FEED_LAYOUT,
    HIDE_UNREAD_DOT,
    HIDE_UNREAD_COUNT,
    HIDE_FEED_SOURCE,
    DESCRIPTION_LINE_LIMIT,
    GRID_LAYOUT_ENABLED,
}
