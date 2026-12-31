package com.prof18.feedflow.shared.data

import co.touchlab.stately.concurrency.Lock
import co.touchlab.stately.concurrency.withLock
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.AutoDeletePeriod
import com.prof18.feedflow.core.model.BackgroundSyncRestrictions
import com.prof18.feedflow.core.model.NotificationMode
import com.prof18.feedflow.core.model.ReadArticlesVisibility
import com.prof18.feedflow.core.model.ReaderFontFamily
import com.prof18.feedflow.core.model.ReaderFontSettings
import com.prof18.feedflow.core.model.ReaderModeDefaults
import com.prof18.feedflow.core.model.ThemeMode
import com.prof18.feedflow.core.model.appDefaultArticleOpenMode
import com.prof18.feedflow.core.model.resolveWith
import com.prof18.feedflow.core.utils.BrowserIds
import com.prof18.feedflow.shared.domain.model.SyncPeriod
import com.russhwolf.settings.Settings
import com.russhwolf.settings.set
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

class SettingsRepository(
    private val settings: Settings,
    private val isMainThread: (() -> Boolean)? = null,
) {
    private var articleOpenMode: ArticleOpenMode? = null
    private var saveItemContentOnOpenEnabled: Boolean? = null
    private var prefetchArticleContentEnabled: Boolean? = null

    fun getLargeScreenSidebarVisible(): Boolean? =
        settings.getBooleanOrNull(SettingsFields.LARGE_SCREEN_SIDEBAR_VISIBLE.name)

    fun setLargeScreenSidebarVisible(value: Boolean) =
        settings.set(SettingsFields.LARGE_SCREEN_SIDEBAR_VISIBLE.name, value)

    internal fun cloudSyncSession(): String = withSyncUploadLock { readCloudSyncSession() }

    private fun readCloudSyncSession(): String =
        settings.getStringOrNull(SettingsFields.CLOUD_SYNC_SESSION.name) ?: Uuid.random().toString().also {
            settings[SettingsFields.CLOUD_SYNC_SESSION.name] = it
        }

    internal fun rotateCloudSyncSession() = withSyncUploadLock {
        val session = Uuid.random().toString()
        settings[SettingsFields.CLOUD_SYNC_SESSION.name] = session
        cloudSessionMutableState.value = session
    }

    internal fun <T> withCloudSession(block: () -> T): T = withSyncUploadLock(block = block)

    // The constructor may run on the main thread at startup, before any other caller can reach this instance.
    private val cloudSessionMutableState =
        MutableStateFlow(withSyncUploadLock(allowMainThread = true) { readCloudSyncSession() })
    internal val cloudSyncSessionState = cloudSessionMutableState.asStateFlow()

    private val isSyncUploadRequiredMutableFlow =
        MutableStateFlow(withSyncUploadLock(allowMainThread = true) { readIsSyncUploadRequired() })
    val isSyncUploadRequired: StateFlow<Boolean> = isSyncUploadRequiredMutableFlow.asStateFlow()

    private val syncPeriodMutableFlow = MutableStateFlow(getSyncPeriod())
    val syncPeriodFlow: StateFlow<SyncPeriod> = syncPeriodMutableFlow.asStateFlow()

    private val backgroundSyncRestrictionsMutableFlow =
        MutableStateFlow(getBackgroundSyncRestrictions())
    val backgroundSyncRestrictionsFlow: StateFlow<BackgroundSyncRestrictions> =
        backgroundSyncRestrictionsMutableFlow.asStateFlow()

    private val themeModeMutableFlow = MutableStateFlow(getThemeMode())
    val themeModeFlow: StateFlow<ThemeMode> = themeModeMutableFlow.asStateFlow()

    private val readerFontSettingsMutableState = MutableStateFlow(
        ReaderFontSettings(
            fontSize = getReaderModeFontSize(),
            lineHeight = getReaderModeLineHeight(),
            bodyFont = getReaderModeBodyFont(),
            headlineFont = getReaderModeHeadlineFont(),
            titleFontSize = getReaderModeTitleFontSize(),
        ),
    )
    val readerFontSettingsState: StateFlow<ReaderFontSettings> = readerFontSettingsMutableState.asStateFlow()

    private val reduceMotionEnabledMutableFlow = MutableStateFlow(getReduceMotionEnabled())
    val reduceMotionEnabledFlow: StateFlow<Boolean> = reduceMotionEnabledMutableFlow.asStateFlow()

    private val forceEnglishEnabledMutableFlow = MutableStateFlow(getForceEnglishEnabled())
    val forceEnglishEnabledFlow: StateFlow<Boolean> = forceEnglishEnabledMutableFlow.asStateFlow()

    private val showReadArticlesTimelineMutableFlow = MutableStateFlow(getShowReadArticlesTimeline())
    internal val showReadArticlesTimelineFlow: StateFlow<Boolean> = showReadArticlesTimelineMutableFlow.asStateFlow()

    private val markFeedAsReadWhenScrollingMutableFlow = MutableStateFlow(getMarkFeedAsReadWhenScrolling())
    internal val markFeedAsReadWhenScrollingFlow: StateFlow<Boolean> =
        markFeedAsReadWhenScrollingMutableFlow.asStateFlow()

    private val hideReadItemsMutableFlow = MutableStateFlow(getHideReadItems())
    internal val hideReadItemsFlow: StateFlow<Boolean> = hideReadItemsMutableFlow.asStateFlow()

    private val uncategorizedPositionMutableFlow = MutableStateFlow(getUncategorizedPosition())
    internal val uncategorizedPositionFlow: StateFlow<Int> = uncategorizedPositionMutableFlow.asStateFlow()

    private val expandedDrawerCategoryIdsMutableFlow = MutableStateFlow(getExpandedDrawerCategoryIds())
    internal val expandedDrawerCategoryIdsFlow: StateFlow<Set<String>> =
        expandedDrawerCategoryIdsMutableFlow.asStateFlow()

    fun getFavouriteBrowserId(): String? =
        settings.getStringOrNull(SettingsFields.FAVOURITE_BROWSER_ID.name)

    fun saveFavouriteBrowserId(browserId: String) {
        keepArticleBrowserBeforeFavouriteChange()
        settings[SettingsFields.FAVOURITE_BROWSER_ID.name] = browserId
    }

    fun clearFavouriteBrowserId() =
        settings.remove(SettingsFields.FAVOURITE_BROWSER_ID.name)

    fun getArticleBrowserId(): String? =
        settings.getStringOrNull(SettingsFields.ARTICLE_BROWSER_ID.name)

    fun clearArticleBrowserId() =
        settings.remove(SettingsFields.ARTICLE_BROWSER_ID.name)

    fun selectArticleBrowser(browserId: String) {
        if (browserId == BrowserIds.IN_APP_BROWSER) {
            setArticleOpenMode(ArticleOpenMode.INTERNAL_BROWSER)
        } else {
            settings[SettingsFields.ARTICLE_BROWSER_ID.name] = browserId
            setArticleOpenMode(ArticleOpenMode.PREFERRED_BROWSER)
        }
    }

    // Before ARTICLE_BROWSER_ID existed, PREFERRED_BROWSER opened the favourite browser.
    private fun keepArticleBrowserBeforeFavouriteChange() {
        if (getArticleBrowserId() != null) return
        if (getArticleOpenMode() != ArticleOpenMode.PREFERRED_BROWSER) return
        val oldFavourite = getFavouriteBrowserId()
        if (oldFavourite == null || oldFavourite == BrowserIds.IN_APP_BROWSER) {
            setArticleOpenMode(ArticleOpenMode.INTERNAL_BROWSER)
        } else {
            settings[SettingsFields.ARTICLE_BROWSER_ID.name] = oldFavourite
        }
    }

    // A legacy favourite stays the browser for Open in browser and per-feed Browser overrides.
    private fun keepArticleBrowserBeforeLeavingBrowserMode() {
        if (getArticleBrowserId() != null) return
        if (getArticleOpenMode() != ArticleOpenMode.PREFERRED_BROWSER) return
        val oldFavourite = getFavouriteBrowserId()
        if (oldFavourite != null && oldFavourite != BrowserIds.IN_APP_BROWSER) {
            settings[SettingsFields.ARTICLE_BROWSER_ID.name] = oldFavourite
        }
    }

    internal fun getMarkFeedAsReadWhenScrolling(): Boolean =
        settings.getBoolean(SettingsFields.MARK_FEED_AS_READ_WHEN_SCROLLING.name, true)

    internal fun setMarkFeedAsReadWhenScrolling(value: Boolean) {
        settings.set(SettingsFields.MARK_FEED_AS_READ_WHEN_SCROLLING.name, value)
        markFeedAsReadWhenScrollingMutableFlow.update { value }
    }

    internal fun getShowReadArticlesTimeline(): Boolean =
        settings.getBoolean(SettingsFields.SHOW_READ_ARTICLES_TIMELINE.name, false)

    internal fun setShowReadArticlesTimeline(value: Boolean) {
        settings.set(SettingsFields.SHOW_READ_ARTICLES_TIMELINE.name, value)
        showReadArticlesTimelineMutableFlow.update { value }
    }

    internal fun getHideReadItems(): Boolean =
        settings.getBoolean(SettingsFields.HIDE_READ_ITEMS.name, false)

    internal fun getEffectiveHideReadItems(): Boolean =
        hideReadItemsFlow.value && !markFeedAsReadWhenScrollingFlow.value && !showReadArticlesTimelineFlow.value

    internal fun getReadArticlesVisibility(): ReadArticlesVisibility = when {
        getShowReadArticlesTimeline() -> ReadArticlesVisibility.KEEP_IN_LIST
        getEffectiveHideReadItems() -> ReadArticlesVisibility.HIDE_RIGHT_AWAY
        else -> ReadArticlesVisibility.HIDE_ON_REFRESH
    }

    // Keep in list leaves the saved hide mode alone, so turning show-read off restores it.
    internal fun setReadArticlesVisibility(value: ReadArticlesVisibility) {
        setShowReadArticlesTimeline(value == ReadArticlesVisibility.KEEP_IN_LIST)
        if (value != ReadArticlesVisibility.KEEP_IN_LIST) {
            setHideReadItems(value == ReadArticlesVisibility.HIDE_RIGHT_AWAY)
        }
    }

    internal fun setHideReadItems(value: Boolean) {
        settings.set(SettingsFields.HIDE_READ_ITEMS.name, value)
        hideReadItemsMutableFlow.update { value }
    }

    internal fun getUncategorizedPosition(): Int =
        settings.getInt(SettingsFields.UNCATEGORIZED_CATEGORY_POSITION.name, 0)

    internal fun setUncategorizedPosition(value: Int) {
        settings.set(SettingsFields.UNCATEGORIZED_CATEGORY_POSITION.name, value)
        uncategorizedPositionMutableFlow.update { value }
    }

    private fun getExpandedDrawerCategoryIds(): Set<String> =
        settings.getStringOrNull(SettingsFields.EXPANDED_DRAWER_CATEGORY_IDS.name)
            ?.let { Json.decodeFromString<Set<String>>(it) }
            .orEmpty()

    internal fun setExpandedDrawerCategoryIds(value: Set<String>) {
        settings.set(SettingsFields.EXPANDED_DRAWER_CATEGORY_IDS.name, Json.encodeToString(value))
        expandedDrawerCategoryIdsMutableFlow.update { value }
    }

    fun isSaveItemContentOnOpenEnabled(): Boolean {
        if (saveItemContentOnOpenEnabled != null) {
            return requireNotNull(saveItemContentOnOpenEnabled)
        } else {
            val value = settings.getBoolean(SettingsFields.SAVE_ITEM_CONTENT_ON_OPEN.name, false)
            saveItemContentOnOpenEnabled = value
            return value
        }
    }

    fun setSaveItemContentOnOpen(value: Boolean) {
        saveItemContentOnOpenEnabled = value
        settings[SettingsFields.SAVE_ITEM_CONTENT_ON_OPEN.name] = value
    }

    fun isPrefetchArticleContentEnabled(): Boolean {
        if (prefetchArticleContentEnabled != null) {
            return requireNotNull(prefetchArticleContentEnabled)
        } else {
            val value = settings.getBoolean(SettingsFields.PREFETCH_ARTICLE_CONTENT.name, false)
            prefetchArticleContentEnabled = value
            return value
        }
    }

    fun setPrefetchArticleContent(value: Boolean) {
        prefetchArticleContentEnabled = value
        settings[SettingsFields.PREFETCH_ARTICLE_CONTENT.name] = value
    }

    internal fun getIsSyncUploadRequired(): Boolean = withSyncUploadLock { readIsSyncUploadRequired() }

    private fun readIsSyncUploadRequired(): Boolean =
        settings.getBoolean(SettingsFields.IS_SYNC_UPLOAD_REQUIRED.name, false) ||
            settings.hasKey(SettingsFields.SYNC_UPLOAD_GENERATION.name)

    internal fun setIsSyncUploadRequired(value: Boolean): Unit = withSyncUploadLock {
        if (value) {
            settings[SettingsFields.SYNC_UPLOAD_GENERATION.name] = Uuid.random().toString()
        }
        settings[SettingsFields.IS_SYNC_UPLOAD_REQUIRED.name] = value
        if (!value) settings.remove(SettingsFields.SYNC_UPLOAD_GENERATION.name)
        isSyncUploadRequiredMutableFlow.value = value
    }

    internal fun captureSyncUploadGeneration(): String? = withSyncUploadLock {
        settings.getStringOrNull(SettingsFields.SYNC_UPLOAD_GENERATION.name)
    }

    internal fun acknowledgeSyncUpload(generation: String?): Boolean = withSyncUploadLock {
        if (settings.getStringOrNull(SettingsFields.SYNC_UPLOAD_GENERATION.name) != generation) {
            return@withSyncUploadLock false
        }
        // Keep the generation until the legacy flag is cleared, so interrupted acknowledgment stays pending.
        settings[SettingsFields.IS_SYNC_UPLOAD_REQUIRED.name] = false
        settings.remove(SettingsFields.SYNC_UPLOAD_GENERATION.name)
        isSyncUploadRequiredMutableFlow.value = false
        true
    }

    // Cloud sync holds this lock during database writes, so a main-thread caller can freeze the app.
    private fun <T> withSyncUploadLock(allowMainThread: Boolean = false, block: () -> T): T {
        check(allowMainThread || isMainThread?.invoke() != true) {
            "The cloud sync lock was taken on the main thread: switch to dispatcherProvider.io first"
        }
        return syncUploadLock.withLock(block)
    }

    fun getReaderModeFontSize(): Int =
        settings.getInt(SettingsFields.READER_MODE_FONT_SIZE.name, ReaderModeDefaults.FONT_SIZE)

    fun setReaderModeFontSize(value: Int) {
        settings.set(SettingsFields.READER_MODE_FONT_SIZE.name, value)
        readerFontSettingsMutableState.update { it.copy(fontSize = value) }
    }

    internal fun getReaderContentCacheVersion(): Int =
        settings.getInt(SettingsFields.READER_CONTENT_CACHE_VERSION.name, 0)

    internal fun setReaderContentCacheVersion(value: Int) =
        settings.set(SettingsFields.READER_CONTENT_CACHE_VERSION.name, value)

    fun getReaderModeLineHeight(): Int =
        settings.getInt(SettingsFields.READER_MODE_LINE_HEIGHT.name, ReaderModeDefaults.LINE_HEIGHT)

    fun setReaderModeLineHeight(value: Int) {
        settings.set(SettingsFields.READER_MODE_LINE_HEIGHT.name, value)
        readerFontSettingsMutableState.update { it.copy(lineHeight = value) }
    }

    fun getReaderModeBodyFont(): ReaderFontFamily =
        ReaderFontFamily.fromStorageName(
            settings.getStringOrNull(SettingsFields.READER_MODE_BODY_FONT.name),
        )

    fun setReaderModeBodyFont(value: ReaderFontFamily) {
        settings.set(SettingsFields.READER_MODE_BODY_FONT.name, value.name)
        readerFontSettingsMutableState.update { it.copy(bodyFont = value) }
    }

    fun getReaderModeHeadlineFont(): ReaderFontFamily =
        ReaderFontFamily.fromStorageName(
            settings.getStringOrNull(SettingsFields.READER_MODE_HEADLINE_FONT.name),
        )

    fun setReaderModeHeadlineFont(value: ReaderFontFamily) {
        settings.set(SettingsFields.READER_MODE_HEADLINE_FONT.name, value.name)
        readerFontSettingsMutableState.update { it.copy(headlineFont = value) }
    }

    fun getReaderModeTitleFontSize(): Int =
        settings.getInt(SettingsFields.READER_MODE_TITLE_FONT_SIZE.name, ReaderModeDefaults.TITLE_FONT_SIZE)

    fun setReaderModeTitleFontSize(value: Int) {
        settings.set(SettingsFields.READER_MODE_TITLE_FONT_SIZE.name, value)
        readerFontSettingsMutableState.update { it.copy(titleFontSize = value) }
    }

    /**
     * The app-wide default, always a concrete mode. [ArticleOpenMode.DEFAULT] only means "follow the
     * global setting" on a feed, so here it resolves to [appDefaultArticleOpenMode].
     */
    fun getArticleOpenMode(): ArticleOpenMode {
        articleOpenMode?.let { return it }
        val stored = settings.getStringOrNull(SettingsFields.ARTICLE_OPEN_MODE.name)
        val value = if (stored != null) {
            runCatching { ArticleOpenMode.valueOf(stored) }
                .getOrNull()
                ?.resolveWith(appDefaultArticleOpenMode)
                ?: appDefaultArticleOpenMode
        } else {
            legacyArticleOpenMode()
        }
        articleOpenMode = value
        return value
    }

    fun setArticleOpenMode(mode: ArticleOpenMode) {
        val value = mode.resolveWith(appDefaultArticleOpenMode)
        if (value != ArticleOpenMode.PREFERRED_BROWSER) keepArticleBrowserBeforeLeavingBrowserMode()
        articleOpenMode = value
        settings[SettingsFields.ARTICLE_OPEN_MODE.name] = value.name
    }

    // Pre-unification installs only stored a "use reader mode" flag; browser meant the favourite browser.
    private fun legacyArticleOpenMode(): ArticleOpenMode =
        if (settings.getBoolean(SettingsFields.USE_READER_MODE.name, true)) {
            appDefaultArticleOpenMode
        } else {
            ArticleOpenMode.PREFERRED_BROWSER
        }

    internal fun getAutoDeletePeriod(): AutoDeletePeriod =
        settings.getString(SettingsFields.AUTO_DELETE_PERIOD.name, AutoDeletePeriod.DISABLED.name)
            .let { AutoDeletePeriod.valueOf(it) }

    internal fun setAutoDeletePeriod(period: AutoDeletePeriod) =
        settings.set(SettingsFields.AUTO_DELETE_PERIOD.name, period.name)

    fun getCrashReportingEnabled(): Boolean =
        settings.getBoolean(SettingsFields.CRASH_REPORTING_ENABLED.name, true)

    fun setCrashReportingEnabled(value: Boolean) =
        settings.set(SettingsFields.CRASH_REPORTING_ENABLED.name, value)

    fun getSyncPeriod(): SyncPeriod =
        settings.getString(SettingsFields.SYNC_PERIOD.name, SyncPeriod.NEVER.name)
            .let { SyncPeriod.valueOf(it) }

    fun setSyncPeriod(period: SyncPeriod) {
        settings[SettingsFields.SYNC_PERIOD.name] = period.name
        syncPeriodMutableFlow.update { period }
    }

    fun getBackgroundSyncRestrictions(): BackgroundSyncRestrictions =
        BackgroundSyncRestrictions(
            syncOnlyOnWifi = settings.getBoolean(
                SettingsFields.BACKGROUND_SYNC_WIFI_ONLY.name,
                false,
            ),
            syncOnlyWhenCharging = settings.getBoolean(
                SettingsFields.BACKGROUND_SYNC_CHARGING_ONLY.name,
                false,
            ),
        )

    fun setBackgroundSyncRestrictions(restrictions: BackgroundSyncRestrictions) {
        settings[SettingsFields.BACKGROUND_SYNC_WIFI_ONLY.name] = restrictions.syncOnlyOnWifi
        settings[SettingsFields.BACKGROUND_SYNC_CHARGING_ONLY.name] =
            restrictions.syncOnlyWhenCharging
        backgroundSyncRestrictionsMutableFlow.update { restrictions }
    }

    fun setBackgroundSyncOnlyOnWifi(value: Boolean) {
        setBackgroundSyncRestrictions(
            getBackgroundSyncRestrictions().copy(syncOnlyOnWifi = value),
        )
    }

    fun setBackgroundSyncOnlyWhenCharging(value: Boolean) {
        setBackgroundSyncRestrictions(
            getBackgroundSyncRestrictions().copy(syncOnlyWhenCharging = value),
        )
    }

    internal fun getRefreshFeedsOnLaunch(): Boolean =
        settings.getBoolean(SettingsFields.REFRESH_FEEDS_ON_LAUNCH.name, true)

    internal fun setRefreshFeedsOnLaunch(value: Boolean) =
        settings.set(SettingsFields.REFRESH_FEEDS_ON_LAUNCH.name, value)

    fun getThemeMode(): ThemeMode =
        settings.getString(SettingsFields.THEME_MODE.name, ThemeMode.SYSTEM.name)
            .let { ThemeMode.valueOf(it) }

    fun setThemeMode(mode: ThemeMode) {
        settings[SettingsFields.THEME_MODE.name] = mode.name
        themeModeMutableFlow.update { mode }
    }

    fun getReduceMotionEnabled(): Boolean =
        settings.getBoolean(SettingsFields.REDUCE_MOTION_ENABLED.name, false)

    fun setReduceMotionEnabled(value: Boolean) {
        settings[SettingsFields.REDUCE_MOTION_ENABLED.name] = value
        reduceMotionEnabledMutableFlow.update { value }
    }

    fun getNotificationMode(): NotificationMode =
        settings.getString(SettingsFields.NOTIFICATION_MODE.name, NotificationMode.FEED_SOURCE.name)
            .let { NotificationMode.valueOf(it) }

    fun getForceEnglishEnabled(): Boolean =
        settings.getBoolean(SettingsFields.FORCE_ENGLISH_ENABLED.name, false)

    fun setForceEnglishEnabled(value: Boolean) {
        settings[SettingsFields.FORCE_ENGLISH_ENABLED.name] = value
        forceEnglishEnabledMutableFlow.value = value
    }

    fun setNotificationMode(mode: NotificationMode) =
        settings.set(SettingsFields.NOTIFICATION_MODE.name, mode.name)

    internal companion object {
        private val syncUploadLock = Lock()
        const val DEFAULT_READER_MODE_FONT_SIZE = ReaderModeDefaults.FONT_SIZE
    }
}

private enum class SettingsFields {
    LARGE_SCREEN_SIDEBAR_VISIBLE,
    EXPANDED_DRAWER_CATEGORY_IDS,
    READER_CONTENT_CACHE_VERSION,
    FAVOURITE_BROWSER_ID,
    MARK_FEED_AS_READ_WHEN_SCROLLING,
    SHOW_READ_ARTICLES_TIMELINE,
    HIDE_READ_ITEMS,
    USE_READER_MODE,
    SAVE_ITEM_CONTENT_ON_OPEN,
    PREFETCH_ARTICLE_CONTENT,
    IS_SYNC_UPLOAD_REQUIRED,
    SYNC_UPLOAD_GENERATION,
    CLOUD_SYNC_SESSION,
    READER_MODE_FONT_SIZE,
    READER_MODE_LINE_HEIGHT,
    READER_MODE_BODY_FONT,
    READER_MODE_HEADLINE_FONT,
    READER_MODE_TITLE_FONT_SIZE,
    ARTICLE_OPEN_MODE,
    AUTO_DELETE_PERIOD,
    CRASH_REPORTING_ENABLED,
    SYNC_PERIOD,
    BACKGROUND_SYNC_WIFI_ONLY,
    BACKGROUND_SYNC_CHARGING_ONLY,
    THEME_MODE,
    REDUCE_MOTION_ENABLED,
    FORCE_ENGLISH_ENABLED,
    REFRESH_FEEDS_ON_LAUNCH,
    NOTIFICATION_MODE,
    UNCATEGORIZED_CATEGORY_POSITION,
    ARTICLE_BROWSER_ID,
}
