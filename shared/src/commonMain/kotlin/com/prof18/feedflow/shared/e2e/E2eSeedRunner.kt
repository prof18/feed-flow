@file:Suppress("MagicNumber")

package com.prof18.feedflow.shared.e2e

import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.AudioEnclosure
import com.prof18.feedflow.core.model.AutoDeletePeriod
import com.prof18.feedflow.core.model.BackgroundSyncRestrictions
import com.prof18.feedflow.core.model.DescriptionLineLimit
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedItem
import com.prof18.feedflow.core.model.FeedItemId
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.NotificationMode
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.ReaderModeDefaults
import com.prof18.feedflow.core.model.SwipeActionType
import com.prof18.feedflow.core.model.SwipeDirection
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.ThemeMode
import com.prof18.feedflow.core.utils.AppEnvironment
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.dropbox.DropboxSettings
import com.prof18.feedflow.feedsync.googledrive.GoogleDriveSettings
import com.prof18.feedflow.feedsync.icloud.ICloudSettings
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentCacheMigration
import com.prof18.feedflow.shared.domain.feedsync.AccountsRepository
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import com.prof18.feedflow.shared.domain.model.SyncPeriod
import com.prof18.klead.KleadOutput
import com.russhwolf.settings.Settings
import kotlinx.coroutines.withContext

class E2eSeedRunner internal constructor(
    private val databaseHelper: DatabaseHelper,
    private val settingsRepository: SettingsRepository,
    private val feedAppearanceSettingsRepository: FeedAppearanceSettingsRepository,
    private val feedItemContentFileHandler: FeedItemContentFileHandler,
    private val accountsRepository: AccountsRepository,
    private val feedSyncRepository: FeedSyncRepository,
    private val feedStateRepository: FeedStateRepository,
    private val dropboxSettings: DropboxSettings,
    private val googleDriveSettings: GoogleDriveSettings,
    private val icloudSettings: ICloudSettings,
    private val networkSettings: NetworkSettings,
    private val audioPositions: AudioPlaybackPositionRepository,
    private val appEnvironment: AppEnvironment,
    private val settings: Settings,
    private val readerContentFormat: KleadOutput,
    private val dispatcherProvider: DispatcherProvider,
) {
    suspend fun reset() {
        databaseHelper.deleteAllE2eData()
        feedSyncRepository.deleteAll()
        accountsRepository.clearAllAccounts()
        feedItemContentFileHandler.clearAllContent()
        applyBaseSettings()
        // A fresh install refreshes on launch and finds no feeds; that status would outlive the reset.
        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
        feedStateRepository.updateFeedFilter(FeedFilter.Timeline)
    }

    suspend fun seed(
        profile: E2eSeedProfile,
        account: E2eSeedAccount? = null,
    ) {
        applyBaseSettings()
        if (profile == E2eSeedProfile.EMPTY) {
            feedStateRepository.updateFeedFilter(FeedFilter.Timeline)
            return
        }

        seedContentRichData()
        applyProfileSettings(profile, account)
        feedStateRepository.updateFeedFilter(FeedFilter.Timeline)
    }

    suspend fun resetAndSeed(
        profile: E2eSeedProfile,
        account: E2eSeedAccount? = null,
    ) {
        reset()
        seed(profile, account)
    }

    suspend fun resetAndSeedDevelopmentFeeds(feedSources: List<ParsedFeedSource>) {
        if (appEnvironment.isDebug()) selectArticleReportResponse(settings, null)
        reset()
        databaseHelper.insertCategories(feedSources.mapNotNull { it.category }.distinct())
        databaseHelper.insertFeedSource(feedSources)
        settingsRepository.setRefreshFeedsOnLaunch(true)
        feedStateRepository.updateFeedFilter(FeedFilter.Timeline)
    }

    suspend fun run(
        action: String,
        profileName: String?,
        accountName: String? = null,
        audioUrl: String? = null,
    ) {
        if (action.startsWith("report-")) {
            check(appEnvironment.isDebug())
            selectArticleReportResponse(settings, action.removePrefix("report-"))
            resetAndSeed(E2eSeedProfile.CONTENT_RICH)
            val reportArticle = feedItem(
                id = "e2e-article-report",
                title = "E2E Report Article",
                subtitle = "Cached reporting fixture",
                feedSource = swiftWeekly,
                url = "https://reports.example.com/article?fixture=1#context",
                pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS,
                content = "<p>Deterministic report content.</p>",
            )
            databaseHelper.insertFeedItems(listOf(reportArticle), lastSyncTimestamp = SEED_NOW_MILLIS)
            feedItemContentFileHandler.saveFeedItemContentToFile(
                feedItemId = reportArticle.id,
                content = "<h1>E2E Report Article</h1><p>Deterministic report content.</p>",
            )
            feedStateRepository.updateFeedFilter(FeedFilter.Timeline)
            return
        }
        val profile = E2eSeedProfile.fromQueryValue(profileName)
            ?: E2eSeedProfile.CONTENT_RICH
        val account = E2eSeedAccount.fromQueryValue(accountName)
        when (action) {
            ACTION_RESET -> reset()
            ACTION_SEED -> seed(profile, account)
            ACTION_RESET_AND_SEED -> resetAndSeed(profile, account)
            else -> error("Unsupported E2E seed action: $action")
        }
        if (profile == E2eSeedProfile.AUDIO_EPISODE && action != ACTION_RESET) {
            AudioEnclosure.validatedUrl(audioUrl)?.let { applyAudioEpisodeSettings(it) }
        }
    }

    private suspend fun applyBaseSettings() {
        settingsRepository.clearFavouriteBrowserId()
        settingsRepository.clearArticleBrowserId()
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        settingsRepository.setShowReadArticlesTimeline(false)
        settingsRepository.setUncategorizedPosition(0)
        settingsRepository.setHideReadItems(false)
        settingsRepository.setArticleOpenMode(ArticleOpenMode.FULL_ARTICLE)
        settingsRepository.setSaveItemContentOnOpen(false)
        settingsRepository.setPrefetchArticleContent(false)
        withContext(dispatcherProvider.io) { settingsRepository.setIsSyncUploadRequired(false) }
        settingsRepository.setReaderModeFontSize(SettingsRepository.DEFAULT_READER_MODE_FONT_SIZE)
        settingsRepository.setReaderModeLineHeight(ReaderModeDefaults.LINE_HEIGHT)
        settingsRepository.setReaderModeTitleFontSize(ReaderModeDefaults.TITLE_FONT_SIZE)
        settingsRepository.setReaderModeBodyFont(ReaderModeDefaults.BODY_FONT)
        settingsRepository.setReaderModeHeadlineFont(ReaderModeDefaults.HEADLINE_FONT)
        settingsRepository.setAutoDeletePeriod(AutoDeletePeriod.DISABLED)
        settingsRepository.setCrashReportingEnabled(false)
        settingsRepository.setSyncPeriod(SyncPeriod.NEVER)
        settingsRepository.setBackgroundSyncRestrictions(
            BackgroundSyncRestrictions(
                syncOnlyOnWifi = false,
                syncOnlyWhenCharging = false,
            ),
        )
        settingsRepository.setThemeMode(ThemeMode.SYSTEM)
        settingsRepository.setReduceMotionEnabled(true)
        settingsRepository.setForceEnglishEnabled(false)
        settingsRepository.setRefreshFeedsOnLaunch(false)
        settingsRepository.setNotificationMode(NotificationMode.FEED_SOURCE)
        settingsRepository.setExpandedDrawerCategoryIds(emptySet())
        // Seeded reader content is written in the current format; without this, a seed applied before the
        // home screen starts (desktop startup seed) is wiped by the cache migration that runs afterwards.
        settingsRepository.setReaderContentCacheVersion(ReaderContentCacheMigration.CURRENT_VERSION)

        feedAppearanceSettingsRepository.setFeedOrder(FeedOrder.NEWEST_FIRST)
        feedAppearanceSettingsRepository.setRemoveTitleFromDescription(false)
        feedAppearanceSettingsRepository.setHideDescription(false)
        feedAppearanceSettingsRepository.setFeedListFontScaleFactor(0)
        feedAppearanceSettingsRepository.setHideImages(false)
        feedAppearanceSettingsRepository.setHideDate(false)
        feedAppearanceSettingsRepository.setSwipeAction(SwipeDirection.LEFT, SwipeActionType.NONE)
        feedAppearanceSettingsRepository.setSwipeAction(SwipeDirection.RIGHT, SwipeActionType.NONE)
        feedAppearanceSettingsRepository.setFeedLayout(FeedLayout.LIST)
        feedAppearanceSettingsRepository.setHideUnreadDot(false)
        feedAppearanceSettingsRepository.setHideUnreadCount(false)
        feedAppearanceSettingsRepository.setHideFeedSource(false)
        feedAppearanceSettingsRepository.setDescriptionLineLimit(DescriptionLineLimit.THREE)
    }

    private suspend fun seedContentRichData() {
        databaseHelper.addBlockedWord(BLOCKED_WORD)
        databaseHelper.insertCategories(seedCategories)
        databaseHelper.insertFeedSource(seedParsedFeedSources)
        seedFeedSourcePreferences()
        databaseHelper.insertFeedItems(seedFeedItems, lastSyncTimestamp = SEED_NOW_MILLIS)
        databaseHelper.updateFeedSourceFetchFailed(
            feedSourceId = FETCH_FAILED_FEED_ID,
            fetchFailed = true,
        )
        seedReadAndBookmarkState()
        seedReaderContent()
    }

    private suspend fun seedFeedSourcePreferences() {
        seedFeedSources.forEach { feedSource ->
            databaseHelper.insertFeedSourcePreference(
                feedSourceId = feedSource.id,
                articleOpenMode = feedSource.articleOpenMode,
                isHidden = feedSource.isHiddenFromTimeline,
                isPinned = feedSource.isPinned,
                isNotificationEnabled = feedSource.isNotificationEnabled,
                isHideImagesEnabled = feedSource.isHideImagesEnabled,
            )
        }
    }

    private suspend fun seedReadAndBookmarkState() {
        val readItems = listOf(
            READ_ARTICLE_ID,
            BOOKMARKED_READ_ARTICLE_ID,
        )
        readItems.forEach { itemId ->
            databaseHelper.updateReadStatus(
                feedItemId = FeedItemId(itemId),
                isRead = true,
            )
        }

        val bookmarkedItems = listOf(
            BOOKMARKED_UNREAD_ARTICLE_ID,
            BOOKMARKED_READ_ARTICLE_ID,
        )
        bookmarkedItems.forEach { itemId ->
            databaseHelper.updateBookmarkStatus(
                feedItemId = FeedItemId(itemId),
                isBookmarked = true,
            )
        }
    }

    // Each platform caches reader content in its own format (readerContentFormat): Desktop renders
    // Markdown, Android and iOS render HTML. The seed stores the same article in the cached format.
    private fun readerContent(html: String, markdown: String): String = when (readerContentFormat) {
        KleadOutput.HTML -> html
        KleadOutput.MARKDOWN -> markdown
    }

    private suspend fun seedReaderContent() {
        feedItemContentFileHandler.saveFeedItemContentToFile(
            feedItemId = READER_SUCCESS_ARTICLE_ID,
            content = readerContent(html = READER_SUCCESS_HTML, markdown = READER_SUCCESS_MARKDOWN),
        )
        databaseHelper.updateContentFetchedStatus(
            feedItemId = READER_SUCCESS_ARTICLE_ID,
            fetched = true,
        )

        feedItemContentFileHandler.saveFeedItemContentToFile(
            feedItemId = READER_FALLBACK_ARTICLE_ID,
            content = readerContent(html = READER_FALLBACK_HTML, markdown = READER_FALLBACK_MARKDOWN),
        )
        databaseHelper.updateContentFetchedStatus(
            feedItemId = READER_FALLBACK_ARTICLE_ID,
            fetched = true,
        )

        feedItemContentFileHandler.saveFeedItemContentToFile(
            feedItemId = READER_LONG_ARTICLE_ID,
            content = readerContent(html = READER_LONG_HTML, markdown = READER_LONG_MARKDOWN),
        )
        databaseHelper.updateContentFetchedStatus(
            feedItemId = READER_LONG_ARTICLE_ID,
            fetched = true,
        )
    }

    private suspend fun applyProfileSettings(
        profile: E2eSeedProfile,
        account: E2eSeedAccount?,
    ) {
        when (profile) {
            E2eSeedProfile.EMPTY,
            E2eSeedProfile.CONTENT_RICH,
            -> Unit

            E2eSeedProfile.CARD_LAYOUT,
            E2eSeedProfile.BIG_IMAGE_LAYOUT,
            E2eSeedProfile.GRID_LAYOUT,
            E2eSeedProfile.COMPACT_LIST,
            E2eSeedProfile.READER_MODE,
            E2eSeedProfile.EXTERNAL_BROWSER,
            E2eSeedProfile.READ_BEHAVIOR,
            E2eSeedProfile.OLDEST_FIRST,
            -> applyDisplayProfileSettings(profile)

            E2eSeedProfile.SWIPE_ACTIONS,
            E2eSeedProfile.SWIPE_LEFT_ONLY,
            E2eSeedProfile.SWIPE_DISABLED,
            -> applySwipeProfileSettings(profile)

            E2eSeedProfile.NOTIFICATIONS,
            E2eSeedProfile.ANDROID_WIDGET,
            E2eSeedProfile.SYNC_LINKED_MOCK,
            E2eSeedProfile.SYNC_UPLOAD_REQUIRED,
            E2eSeedProfile.LARGE_CONTENT,
            E2eSeedProfile.PAGINATION_SCROLL_READ,
            E2eSeedProfile.REORDER_DRAG,
            E2eSeedProfile.FEED_CONTENT,
            E2eSeedProfile.AUDIO_EPISODE,
            E2eSeedProfile.RTL_CONTENT,
            -> applyFeatureProfileSettings(profile, account)
        }
    }

    private suspend fun applyDisplayProfileSettings(profile: E2eSeedProfile) {
        when (profile) {
            E2eSeedProfile.CARD_LAYOUT -> applyCardLayoutSettings()
            E2eSeedProfile.BIG_IMAGE_LAYOUT -> applyBigImageLayoutSettings()
            E2eSeedProfile.GRID_LAYOUT -> applyGridLayoutSettings()
            E2eSeedProfile.COMPACT_LIST -> applyCompactListSettings()
            E2eSeedProfile.READER_MODE -> applyReaderModeSettings()
            E2eSeedProfile.EXTERNAL_BROWSER -> applyExternalBrowserSettings()
            E2eSeedProfile.READ_BEHAVIOR -> applyReadBehaviorSettings()
            E2eSeedProfile.OLDEST_FIRST -> feedAppearanceSettingsRepository.setFeedOrder(FeedOrder.OLDEST_FIRST)
            else -> Unit
        }
    }

    private fun applySwipeProfileSettings(profile: E2eSeedProfile) {
        when (profile) {
            E2eSeedProfile.SWIPE_ACTIONS -> applySwipeActionSettings()
            E2eSeedProfile.SWIPE_LEFT_ONLY -> applySwipeLeftOnlySettings()
            E2eSeedProfile.SWIPE_DISABLED -> applySwipeDisabledSettings()
            else -> Unit
        }
    }

    private suspend fun applyFeatureProfileSettings(
        profile: E2eSeedProfile,
        account: E2eSeedAccount?,
    ) {
        when (profile) {
            E2eSeedProfile.NOTIFICATIONS -> applyNotificationSettings()
            E2eSeedProfile.ANDROID_WIDGET -> applyCardLayoutSettings()
            E2eSeedProfile.SYNC_LINKED_MOCK -> applyMockLinkedAccount(account ?: E2eSeedAccount.FRESH_RSS)
            E2eSeedProfile.SYNC_UPLOAD_REQUIRED -> applySyncUploadRequiredSettings(account ?: E2eSeedAccount.FRESH_RSS)
            E2eSeedProfile.LARGE_CONTENT -> applyLargeContentSettings()
            E2eSeedProfile.PAGINATION_SCROLL_READ -> applyPaginationScrollReadSettings()
            E2eSeedProfile.REORDER_DRAG -> applyReorderDragSettings()
            E2eSeedProfile.FEED_CONTENT -> applyFeedContentSettings()
            E2eSeedProfile.AUDIO_EPISODE -> applyAudioEpisodeSettings()
            E2eSeedProfile.RTL_CONTENT -> applyRtlContentSettings()
            else -> Unit
        }
    }

    /**
     * Articles that exercise per-item content direction. Each one is laid out from its own text,
     * so a right-to-left article must mirror while a left-to-right one in the same list must not.
     */
    private suspend fun applyRtlContentSettings() {
        databaseHelper.insertFeedItems(
            listOf(
                // Persian throughout: the item must mirror.
                feedItem(
                    id = RTL_ARTICLE_ID,
                    title = RTL_ARTICLE_TITLE,
                    subtitle = RTL_ARTICLE_SUBTITLE,
                    feedSource = androidWeekly,
                    imageUrl = RTL_IMAGE_URL,
                    pubDateMillis = SEED_NOW_MILLIS + (ONE_HOUR_MILLIS * 4),
                ),
                // Latin throughout, in the same list: the item must stay left-to-right.
                feedItem(
                    id = RTL_NEIGHBOUR_LTR_ARTICLE_ID,
                    title = "E2E Latin Neighbour Article",
                    subtitle = "Latin item seeded next to the right-to-left ones",
                    feedSource = androidWeekly,
                    imageUrl = RTL_IMAGE_URL,
                    pubDateMillis = SEED_NOW_MILLIS + (ONE_HOUR_MILLIS * 3),
                ),
                // Latin first, Persian after: the first strong character wins, so this stays
                // left-to-right even though most of the text is Persian.
                feedItem(
                    id = RTL_LATIN_PREFIX_ARTICLE_ID,
                    title = RTL_LATIN_PREFIX_TITLE,
                    subtitle = RTL_ARTICLE_SUBTITLE,
                    feedSource = androidWeekly,
                    imageUrl = RTL_IMAGE_URL,
                    pubDateMillis = SEED_NOW_MILLIS + (ONE_HOUR_MILLIS * 2),
                ),
                // Title has no strongly directional character, so the subtitle decides.
                feedItem(
                    id = RTL_NEUTRAL_TITLE_ARTICLE_ID,
                    title = RTL_NEUTRAL_TITLE,
                    subtitle = RTL_ARTICLE_SUBTITLE,
                    feedSource = androidWeekly,
                    imageUrl = RTL_IMAGE_URL,
                    pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS,
                ),
            ),
            lastSyncTimestamp = SEED_NOW_MILLIS,
        )
    }

    private suspend fun applyFeedContentSettings() {
        // A URL-less item that ships its content inside the feed. It opens straight into the
        // reader (feed content) and exposes no browser/share/comments actions.
        databaseHelper.insertFeedItems(
            listOf(
                feedItem(
                    id = FEED_CONTENT_NO_URL_ARTICLE_ID,
                    title = "E2E Feed Content Article Without Link",
                    subtitle = "Seeded URL-less item shown from its feed content",
                    feedSource = androidWeekly,
                    url = "",
                    imageUrl = FEED_CONTENT_IMAGE_URL,
                    content = FEED_CONTENT_NO_URL_HTML,
                    pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS,
                ),
                // Neither a url nor feed content: the reader has nothing to show and nowhere to
                // fall back to, so it must render the unavailable message.
                feedItem(
                    id = NO_URL_NO_CONTENT_ARTICLE_ID,
                    title = "E2E Article Without Link Or Content",
                    subtitle = "Seeded URL-less item that ships no content either",
                    feedSource = androidWeekly,
                    url = "",
                    imageUrl = null,
                    content = null,
                    pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS - 1,
                ),
            ),
            lastSyncTimestamp = SEED_NOW_MILLIS,
        )
    }

    private suspend fun applyAudioEpisodeSettings(audioUrl: String = SEED_AUDIO_URL) {
        // Reader speech of the seeded episode is keyed separately; leaving it would make each run resume
        // where the previous one stopped until playback ends mid-flow.
        audioPositions.clearItemPositions(SEED_AUDIO_ID)
        databaseHelper.insertFeedItems(
            listOf(
                feedItem(
                    id = SEED_AUDIO_ID,
                    title = SEED_AUDIO_TITLE,
                    subtitle = "A language episode for deterministic audio badge coverage",
                    feedSource = androidWeekly,
                    url = SEED_ARTICLE_URL,
                    imageUrl = null,
                    content = AUDIO_EPISODE_HTML,
                    pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS,
                ).copy(audioUrl = audioUrl),
                feedItem(
                    id = SEED_PLAIN_ID,
                    title = SEED_PLAIN_TITLE,
                    subtitle = "A plain article for audio badge control coverage",
                    feedSource = androidWeekly,
                    url = SEED_CONTROL_URL,
                    imageUrl = null,
                    content = AUDIO_CONTROL_HTML,
                    pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS - 1,
                ),
            ),
            lastSyncTimestamp = SEED_NOW_MILLIS,
        )
        settingsRepository.setArticleOpenMode(ArticleOpenMode.FEED_CONTENT)
        feedAppearanceSettingsRepository.setHideFeedSource(true)
        feedAppearanceSettingsRepository.setHideUnreadDot(true)
    }

    private suspend fun applyReorderDragSettings() {
        val feedSource = seedFeedSources.first { it.id == ANDROID_WEEKLY_FEED_ID }
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = feedSource.id,
            articleOpenMode = feedSource.articleOpenMode,
            isHidden = feedSource.isHiddenFromTimeline,
            isPinned = true,
            isNotificationEnabled = feedSource.isNotificationEnabled,
            isHideImagesEnabled = feedSource.isHideImagesEnabled,
        )
    }

    private suspend fun applyLargeContentSettings() {
        databaseHelper.insertFeedItems(largeFeedItems, lastSyncTimestamp = SEED_NOW_MILLIS)
    }

    private suspend fun applyPaginationScrollReadSettings() {
        // Scrolled-past items stay in the current list, while subsequent pages use the
        // shrinking unread-only database query.
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        settingsRepository.setHideReadItems(true)
        settingsRepository.setShowReadArticlesTimeline(false)
        databaseHelper.insertFeedItems(paginationScrollReadFeedItems, lastSyncTimestamp = SEED_NOW_MILLIS)
    }

    private suspend fun applySyncUploadRequiredSettings(account: E2eSeedAccount) {
        applyMockLinkedAccount(account)
        withContext(dispatcherProvider.io) { settingsRepository.setIsSyncUploadRequired(true) }
    }

    private suspend fun applyMockLinkedAccount(account: E2eSeedAccount) {
        when (account) {
            E2eSeedAccount.DROPBOX -> {
                accountsRepository.setDropboxAccount()
                dropboxSettings.setDropboxData(DROPBOX_MOCK_CREDENTIALS)
                dropboxSettings.setLastUploadTimestamp(SEED_NOW_MILLIS)
                dropboxSettings.setLastDownloadTimestamp(SEED_NOW_MILLIS)
            }

            E2eSeedAccount.GOOGLE_DRIVE -> {
                accountsRepository.setGoogleDriveAccount()
                googleDriveSettings.setGoogleDriveLinked(true)
                googleDriveSettings.setLastUploadTimestamp(SEED_NOW_MILLIS)
                googleDriveSettings.setLastDownloadTimestamp(SEED_NOW_MILLIS)
                googleDriveSettings.setBackupFileId("e2e-google-drive-backup")
            }

            E2eSeedAccount.ICLOUD -> {
                accountsRepository.setICloudAccount()
                icloudSettings.setUseICloud(true)
                icloudSettings.setLastUploadTimestamp(SEED_NOW_MILLIS)
                icloudSettings.setLastDownloadTimestamp(SEED_NOW_MILLIS)
            }

            E2eSeedAccount.FRESH_RSS -> seedGReaderAccount(SyncAccounts.FRESH_RSS)
            E2eSeedAccount.MINIFLUX -> seedGReaderAccount(SyncAccounts.MINIFLUX)
            E2eSeedAccount.FEEDBIN -> seedFeedbinAccount()
            E2eSeedAccount.BAZQUX -> seedGReaderAccount(SyncAccounts.BAZQUX)
        }
    }

    private suspend fun seedGReaderAccount(account: SyncAccounts) {
        when (account) {
            SyncAccounts.FRESH_RSS -> accountsRepository.setFreshRssAccount()
            SyncAccounts.MINIFLUX -> accountsRepository.setMinifluxAccount()
            SyncAccounts.BAZQUX -> accountsRepository.setBazquxAccount()
            else -> error("Unsupported GReader E2E account: $account")
        }
        seedNetworkAccount(account)
        networkSettings.setSyncUrl("https://e2e.feedflow.local/greader")
        networkSettings.setLastSyncDate(SEED_NOW_MILLIS)
    }

    private suspend fun seedFeedbinAccount() {
        accountsRepository.setFeedbinAccount()
        seedNetworkAccount(SyncAccounts.FEEDBIN)
        networkSettings.setLastSyncDate(SEED_NOW_MILLIS)
    }

    private fun seedNetworkAccount(account: SyncAccounts) {
        networkSettings.setSyncAccountType(account)
        networkSettings.setSyncUsername("e2e-user")
        networkSettings.setSyncPwd("e2e-pass")
    }

    private fun applyCardLayoutSettings() {
        feedAppearanceSettingsRepository.setFeedLayout(FeedLayout.CARD)
        feedAppearanceSettingsRepository.setGridLayoutEnabled(false)
        feedAppearanceSettingsRepository.setHideImages(false)
        feedAppearanceSettingsRepository.setHideDate(false)
        feedAppearanceSettingsRepository.setHideDescription(false)
        feedAppearanceSettingsRepository.setDescriptionLineLimit(DescriptionLineLimit.THREE)
    }

    private fun applyBigImageLayoutSettings() {
        feedAppearanceSettingsRepository.setFeedLayout(FeedLayout.BIG_IMAGE)
        feedAppearanceSettingsRepository.setGridLayoutEnabled(true)
        feedAppearanceSettingsRepository.setHideImages(false)
        feedAppearanceSettingsRepository.setHideDate(false)
        feedAppearanceSettingsRepository.setHideDescription(false)
        feedAppearanceSettingsRepository.setDescriptionLineLimit(DescriptionLineLimit.THREE)
    }

    private fun applyGridLayoutSettings() {
        feedAppearanceSettingsRepository.setFeedLayout(FeedLayout.BIG_IMAGE)
        feedAppearanceSettingsRepository.setGridLayoutEnabled(true)
        feedAppearanceSettingsRepository.setHideImages(false)
        feedAppearanceSettingsRepository.setHideDate(false)
        feedAppearanceSettingsRepository.setHideDescription(false)
        feedAppearanceSettingsRepository.setDescriptionLineLimit(DescriptionLineLimit.THREE)
    }

    private fun applyCompactListSettings() {
        feedAppearanceSettingsRepository.setFeedLayout(FeedLayout.LIST)
        feedAppearanceSettingsRepository.setGridLayoutEnabled(false)
        feedAppearanceSettingsRepository.setHideImages(true)
        feedAppearanceSettingsRepository.setHideDate(true)
        feedAppearanceSettingsRepository.setHideFeedSource(true)
        feedAppearanceSettingsRepository.setHideUnreadDot(true)
        feedAppearanceSettingsRepository.setHideDescription(true)
        feedAppearanceSettingsRepository.setRemoveTitleFromDescription(true)
    }

    private fun applyReaderModeSettings() {
        settingsRepository.setArticleOpenMode(ArticleOpenMode.FULL_ARTICLE)
        settingsRepository.setSaveItemContentOnOpen(true)
        settingsRepository.setPrefetchArticleContent(false)
        settingsRepository.setReaderModeFontSize(READER_MODE_PROFILE_FONT_SIZE)
    }

    private suspend fun applyExternalBrowserSettings() {
        settingsRepository.setArticleOpenMode(ArticleOpenMode.PREFERRED_BROWSER)
        val preferencesByFeedId = mapOf(
            ANDROID_WEEKLY_FEED_ID to ArticleOpenMode.DEFAULT,
            SWIFT_WEEKLY_FEED_ID to ArticleOpenMode.FULL_ARTICLE,
            WORLD_NEWS_FEED_ID to ArticleOpenMode.INTERNAL_BROWSER,
            UNCATEGORIZED_FEED_ID to ArticleOpenMode.PREFERRED_BROWSER,
        )
        preferencesByFeedId.forEach { (feedId, articleOpenMode) ->
            val feedSource = seedFeedSources.first { it.id == feedId }
            databaseHelper.insertFeedSourcePreference(
                feedSourceId = feedId,
                articleOpenMode = articleOpenMode,
                isHidden = feedSource.isHiddenFromTimeline,
                isPinned = feedSource.isPinned,
                isNotificationEnabled = feedSource.isNotificationEnabled,
                isHideImagesEnabled = feedSource.isHideImagesEnabled,
            )
        }
    }

    private fun applyReadBehaviorSettings() {
        settingsRepository.setShowReadArticlesTimeline(true)
        settingsRepository.setMarkFeedAsReadWhenScrolling(true)
        settingsRepository.setHideReadItems(true)
    }

    private fun applySwipeActionSettings() {
        applySwipeDisabledSettings()
        feedAppearanceSettingsRepository.setSwipeAction(
            SwipeDirection.LEFT,
            SwipeActionType.TOGGLE_READ_STATUS,
        )
        feedAppearanceSettingsRepository.setSwipeAction(
            SwipeDirection.RIGHT,
            SwipeActionType.TOGGLE_BOOKMARK_STATUS,
        )
    }

    private fun applySwipeLeftOnlySettings() {
        applySwipeDisabledSettings()
        feedAppearanceSettingsRepository.setSwipeAction(
            SwipeDirection.LEFT,
            SwipeActionType.TOGGLE_READ_STATUS,
        )
    }

    private fun applySwipeDisabledSettings() {
        settingsRepository.setMarkFeedAsReadWhenScrolling(false)
        feedAppearanceSettingsRepository.setSwipeAction(
            SwipeDirection.LEFT,
            SwipeActionType.NONE,
        )
        feedAppearanceSettingsRepository.setSwipeAction(
            SwipeDirection.RIGHT,
            SwipeActionType.NONE,
        )
    }

    private suspend fun applyNotificationSettings() {
        settingsRepository.setNotificationMode(NotificationMode.FEED_SOURCE)
        settingsRepository.setSyncPeriod(SyncPeriod.THIRTY_MINUTES)
        val enabledFeedIds = setOf(
            ANDROID_WEEKLY_FEED_ID,
            WORLD_NEWS_FEED_ID,
            PINNED_FEED_ID,
        )
        seedFeedSources.forEach { feedSource ->
            databaseHelper.updateNotificationEnabledStatus(
                feedSourceId = feedSource.id,
                enabled = feedSource.id in enabledFeedIds,
            )
        }
    }

    companion object {
        const val ACTION_RESET = "reset"
        const val ACTION_SEED = "seed"
        const val ACTION_RESET_AND_SEED = "reset-and-seed"

        const val BLOCKED_WORD = "blockedword"
        const val READER_SUCCESS_ARTICLE_ID = "e2e-article-reader-success"
        const val READER_FALLBACK_ARTICLE_ID = "e2e-article-reader-fallback"
        const val READER_LONG_ARTICLE_ID = "e2e-article-reader-long"
        const val FEED_CONTENT_NO_URL_ARTICLE_ID = "e2e-article-feed-content-no-url"
        const val NO_URL_NO_CONTENT_ARTICLE_ID = "e2e-article-no-content-no-url"

        // No id may be a prefix of another one: Maestro matches accessibility ids by regex, so a
        // shared prefix would resolve to several elements at once.
        const val RTL_ARTICLE_ID = "e2e-article-rtl-persian"
        const val RTL_NEIGHBOUR_LTR_ARTICLE_ID = "e2e-article-rtl-latin-neighbour"
        const val RTL_LATIN_PREFIX_ARTICLE_ID = "e2e-article-rtl-latin-prefix"
        const val RTL_NEUTRAL_TITLE_ARTICLE_ID = "e2e-article-rtl-neutral-title"

        // Persian text kept verbatim in the flows, so it must stay byte-identical here.
        const val RTL_ARTICLE_TITLE = "خبر فوری درباره تاسیسات نفتی"
        const val RTL_ARTICLE_SUBTITLE = "توضیح کوتاه برای این خبر آزمایشی"
        const val RTL_LATIN_PREFIX_TITLE = "BBC گزارش تازه از تهران"
        const val RTL_NEUTRAL_TITLE = "2026 (#1) — 12:45"

        const val SEED_AUDIO_ID = "e2e-audio-episode"
        const val SEED_PLAIN_ID = "e2e-audio-control"
        const val SEED_AUDIO_TITLE = "E2E Audio Episode: Language Notes"
        const val SEED_PLAIN_TITLE = "E2E Audio Control Article"
        const val SEED_AUDIO_URL = "https://example.com/episode.mp3?token=seed&part=1"
        const val SEED_ARTICLE_URL = "https://example.com/audio-notes"
        const val SEED_CONTROL_URL = "https://example.com/audio-control"

        private const val READER_SUCCESS_IMAGE_URL =
            "https://static-prod.cdnilpost.com/wp-content/uploads/2026/05/25/" +
                "680x453/1779707841-GettyImages-113189195.jpg"

        private const val RTL_IMAGE_URL =
            "https://cdn.mos.cms.futurecdn.net/kDPsA7KqMQchuAKRoTZozb-1280-80.jpg"

        private const val FEED_CONTENT_IMAGE_URL =
            "https://cdn.mos.cms.futurecdn.net/kDPsA7KqMQchuAKRoTZozb-1280-80.jpg"

        // Must exceed the ReaderModeViewModel "substantial text" threshold (~200 chars) so it is
        // rendered as feed content instead of being treated as a stub.
        private const val FEED_CONTENT_NO_URL_HTML =
            "<p><img src=\"$FEED_CONTENT_IMAGE_URL\" style=\"float: left\">" +
                "This article ships no link at all, so there is no web page to fetch or parse. " +
                "FeedFlow renders it entirely from the content included inside the RSS feed item, " +
                "and opening it goes straight into the reader. Because there is no URL, the reader " +
                "hides the open-in-browser, share, and archive actions that only make sense for a " +
                "real web address.</p>" +
                "<details><summary>E2E details summary</summary>" +
                "<p>E2E details body hidden until the summary is opened.</p></details>" +
                "<p>E2E paragraph after the details block.</p>"

        private val AUDIO_EPISODE_HTML = "<p>Listen to this episode about language notes.</p>" +
            (
                "<p>A familiar story becomes easier to follow when we listen carefully. " +
                    "The speaker pauses between ideas and explains how each example connects to the next. " +
                    "Reading and listening offer different ways to explore the same article. " +
                    "We can move to an earlier passage, change the speaking speed, or pause and return later. " +
                    "These language notes describe everyday conversations, interesting questions, " +
                    "and the small details that help us understand one another.</p>"
                ).repeat(6)
        private const val AUDIO_CONTROL_HTML = "<p>This plain article is the non-audio control.</p>"

        private const val TECHNOLOGY_CATEGORY_ID = "e2e-category-technology"
        private const val NEWS_CATEGORY_ID = "e2e-category-news"
        private const val EMPTY_CATEGORY_ID = "e2e-category-empty"

        private const val ANDROID_WEEKLY_FEED_ID = "e2e-feed-android-weekly"
        private const val SWIFT_WEEKLY_FEED_ID = "e2e-feed-swift-weekly"
        private const val WORLD_NEWS_FEED_ID = "e2e-feed-world-news"
        private const val UNCATEGORIZED_FEED_ID = "e2e-feed-uncategorized"
        private const val FETCH_FAILED_FEED_ID = "e2e-feed-fetch-failed"
        private const val HIDDEN_FEED_ID = "e2e-feed-hidden"
        private const val PINNED_FEED_ID = "e2e-feed-pinned"

        private const val NEWEST_ARTICLE_ID = "e2e-article-newest-unread"
        private const val READ_ARTICLE_ID = "e2e-article-read"
        private const val BOOKMARKED_UNREAD_ARTICLE_ID = "e2e-article-bookmarked-unread"
        private const val BOOKMARKED_READ_ARTICLE_ID = "e2e-article-bookmarked-read"
        private const val IMAGE_ARTICLE_ID = "e2e-article-image"
        private const val NO_IMAGE_ARTICLE_ID = "e2e-article-no-image"
        private const val COMMENTS_ARTICLE_ID = "e2e-article-comments"
        private const val OLD_ARTICLE_ID = "e2e-article-old"
        private const val DUPLICATED_TITLE_ARTICLE_ID = "e2e-article-duplicate-title"
        private const val BLOCKED_ARTICLE_ID = "e2e-article-blocked"
        private const val HIDDEN_ARTICLE_ID = "e2e-article-hidden"
        private const val PINNED_ARTICLE_ID = "e2e-article-pinned"
        private const val DROPBOX_MOCK_CREDENTIALS = """{"access_token":"e2e-dropbox-token"}"""

        private const val SEED_NOW_MILLIS = 1_765_152_000_000L
        private const val ONE_HOUR_MILLIS = 3_600_000L
        private const val ONE_DAY_MILLIS = 86_400_000L
        private const val OLD_ARTICLE_OFFSET_MILLIS = ONE_DAY_MILLIS * 90
        private const val READER_MODE_PROFILE_FONT_SIZE = 20

        private val technologyCategory = FeedSourceCategory(
            id = TECHNOLOGY_CATEGORY_ID,
            title = "Technology",
        )
        private val newsCategory = FeedSourceCategory(
            id = NEWS_CATEGORY_ID,
            title = "News",
        )
        private val emptyCategory = FeedSourceCategory(
            id = EMPTY_CATEGORY_ID,
            title = "Empty Category",
        )

        private val seedCategories = listOf(
            technologyCategory,
            newsCategory,
            emptyCategory,
        )

        private val seedFeedSources = listOf(
            feedSource(
                id = ANDROID_WEEKLY_FEED_ID,
                url = "https://www.androidcentral.com/feed",
                title = "Android Central RSS Feed",
                category = technologyCategory,
                logoUrl = "https://cdn.mos.cms.futurecdn.net/flexiimages/ojylbffmdc1632303233.png",
                websiteUrl = "https://www.androidcentral.com/feeds.xml",
            ),
            feedSource(
                id = SWIFT_WEEKLY_FEED_ID,
                url = "https://www.androidpolice.com/feed/",
                title = "Android Police",
                category = technologyCategory,
                logoUrl = "https://www.androidpolice.com/public/build/images/favicon-48x48.png",
                websiteUrl = "https://www.androidpolice.com",
            ),
            feedSource(
                id = WORLD_NEWS_FEED_ID,
                url = "https://feeds.bloomberg.com/technology/news.rss",
                title = "Bloomberg Technology",
                category = newsCategory,
                logoUrl = "https://www.bloomberg.com/feeds/static/images/bloomberg_logo_blue.png",
                websiteUrl = "https://bloomberg.com/technology/",
            ),
            feedSource(
                id = UNCATEGORIZED_FEED_ID,
                url = "https://feeds.feedburner.com/hd-blog",
                title = "HDblog.it",
                category = null,
                logoUrl = "https://www.hdblog.it/new_files/templates/theme_darklight/img/logos_wt/logohd.png",
                websiteUrl = "https://www.hdblog.it",
            ),
            feedSource(
                id = FETCH_FAILED_FEED_ID,
                url = "https://www.veneziatoday.it/rss",
                title = "VeneziaToday",
                category = newsCategory,
                fetchFailed = true,
                logoUrl = "https://citynews-veneziatoday.stgy.ovh/images/v2015/brand/favicon.png",
                websiteUrl = "https://www.veneziatoday.it/",
            ),
            feedSource(
                id = HIDDEN_FEED_ID,
                url = "https://feeds.bloomberg.com/politics/news.rss",
                title = "Bloomberg Politics",
                category = technologyCategory,
                isHiddenFromTimeline = true,
                logoUrl = "https://www.bloomberg.com/feeds/static/images/bloomberg_logo_blue.png",
                websiteUrl = "https://bloomberg.com/politics/",
            ),
            feedSource(
                id = PINNED_FEED_ID,
                url = "https://feeds.arstechnica.com/arstechnica/index",
                title = "Ars Technica",
                category = null,
                isPinned = true,
                logoUrl = "https://cdn.arstechnica.net/wp-content/uploads/2016/10/cropped-ars-logo-512_480-60x60.png",
                websiteUrl = "https://arstechnica.com",
            ),
        )

        private val seedParsedFeedSources = seedFeedSources.map { feedSource ->
            ParsedFeedSource(
                id = feedSource.id,
                url = feedSource.url,
                title = feedSource.title,
                category = feedSource.category,
                logoUrl = feedSource.logoUrl,
                websiteUrl = feedSource.websiteUrl,
            )
        }

        private val androidWeekly = seedFeedSources.first { it.id == ANDROID_WEEKLY_FEED_ID }
        private val swiftWeekly = seedFeedSources.first { it.id == SWIFT_WEEKLY_FEED_ID }
        private val worldNews = seedFeedSources.first { it.id == WORLD_NEWS_FEED_ID }
        private val uncategorizedFeed = seedFeedSources.first { it.id == UNCATEGORIZED_FEED_ID }
        private val fetchFailedFeed = seedFeedSources.first { it.id == FETCH_FAILED_FEED_ID }
        private val hiddenFeed = seedFeedSources.first { it.id == HIDDEN_FEED_ID }
        private val pinnedFeed = seedFeedSources.first { it.id == PINNED_FEED_ID }

        private val seedFeedItems = listOf(
            feedItem(
                id = NEWEST_ARTICLE_ID,
                title = "E2E Newest Unread Article: Motorola Razr deals",
                subtitle = "A realistic seeded item using Android Central image metadata",
                feedSource = androidWeekly,
                url = "https://www.androidcentral.com/phones/motorola/" +
                    "best-motorola-razr-2026-deals-of-the-month",
                imageUrl = "https://cdn.mos.cms.futurecdn.net/kDPsA7KqMQchuAKRoTZozb-1280-80.jpg",
                pubDateMillis = SEED_NOW_MILLIS,
            ),
            feedItem(
                id = READ_ARTICLE_ID,
                title = "E2E Read Article: Gemini in Android Auto",
                subtitle = "Already read seeded item with Android Police source metadata",
                feedSource = androidWeekly,
                url = "https://www.androidpolice.com/tips-to-get-best-out-of-gemini-in-android-auto/",
                imageUrl = "https://static0.anpoimages.com/wordpress/wp-content/uploads/2026/05/" +
                    "gemini-in-android-auto.png",
                pubDateMillis = SEED_NOW_MILLIS - ONE_HOUR_MILLIS,
            ),
            feedItem(
                id = BOOKMARKED_UNREAD_ARTICLE_ID,
                title = "E2E Bookmarked Unread Article: Pixel battery debate",
                subtitle = "Unread bookmark seeded item with real image metadata",
                feedSource = swiftWeekly,
                url = "https://www.androidpolice.com/" +
                    "pixel-phones-getting-better-why-battery-complaints-still-follow/",
                imageUrl = "https://static0.anpoimages.com/wordpress/wp-content/uploads/2026/05/" +
                    "two-google-pixel-smartphones-with-a-battery-warning-symbol.png",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 2),
            ),
            feedItem(
                id = BOOKMARKED_READ_ARTICLE_ID,
                title = "E2E Bookmarked Read Article: Quantum computing deal",
                subtitle = "Read bookmark seeded item with comments URL",
                feedSource = swiftWeekly,
                url = "https://arstechnica.com/tech-policy/2026/05/" +
                    "uss-big-bet-on-quantum-computing-may-not-be-entirely-legal/",
                imageUrl = "https://cdn.arstechnica.net/wp-content/uploads/2026/05/image-2-1152x648.jpeg",
                commentsUrl = "https://arstechnica.com/tech-policy/2026/05/" +
                    "uss-big-bet-on-quantum-computing-may-not-be-entirely-legal/#comments",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 3),
            ),
            feedItem(
                id = IMAGE_ARTICLE_ID,
                title = "E2E Article With Image: Delivery Hero stake",
                subtitle = "Seeded item with Bloomberg image metadata",
                feedSource = worldNews,
                url = "https://www.bloomberg.com/news/articles/2026-05-25/" +
                    "prosus-asks-eu-to-end-forced-sale-of-delivery-hero-stake",
                imageUrl = "https://assets.bwbx.io/images/users/iqjWHBFdfxIU/iAAytUdL0AHw/v0/1200x-1.jpg",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 4),
            ),
            feedItem(
                id = NO_IMAGE_ARTICLE_ID,
                title = "E2E Article Without Image: DeepSeek pricing",
                subtitle = "Seeded item without media",
                feedSource = uncategorizedFeed,
                url = "https://www.hdblog.it/tecnologia/articoli/n659380/deepseek-sconto-v4-permanente/",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 5),
            ),
            feedItem(
                id = COMMENTS_ARTICLE_ID,
                title = "E2E Article With Comments: Pixel Glow",
                subtitle = "Seeded item with an HDblog comments URL",
                feedSource = worldNews,
                url = "https://www.hdblog.it/smartphone/articoli/n659372/pixel-11-google-glow-led/",
                imageUrl = "https://hd2.tudocdn.net/1344815?w=180&h=180&ext=file.jpg",
                commentsUrl = "https://www.hdblog.it/smartphone/articoli/n659372/pixel-11-google-glow-led/#comments",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 6),
            ),
            feedItem(
                id = OLD_ARTICLE_ID,
                title = "E2E Old Article Eligible For Delete: Venezia council",
                subtitle = "Seeded item older than cleanup thresholds",
                feedSource = fetchFailedFeed,
                url = "https://www.veneziatoday.it/politica/elezioni/comunali-2026/" +
                    "composizione-consiglio-comunale.html",
                imageUrl = "https://citynews-veneziatoday.stgy.ovh/~media/original-hi/" +
                    "54141317733786/consiglio-comunale-ca-loredan-ca-farsetti-2.jpg",
                pubDateMillis = SEED_NOW_MILLIS - OLD_ARTICLE_OFFSET_MILLIS,
            ),
            feedItem(
                id = DUPLICATED_TITLE_ARTICLE_ID,
                title = "E2E Duplicated Title",
                subtitle = "E2E Duplicated Title",
                feedSource = androidWeekly,
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 7),
            ),
            feedItem(
                id = BLOCKED_ARTICLE_ID,
                title = "E2E blockedword Article",
                subtitle = "This item should be hidden by the seeded blocked word",
                feedSource = worldNews,
                url = "https://www.hdblog.it/sicurezza/articoli/n659388/" +
                    "claude-mythos-preview-vulnerabilita-primo-mese/",
                imageUrl = "https://hd2.tudocdn.net/1341310?w=180&h=180&ext=file.jpg",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 8),
            ),
            feedItem(
                id = READER_SUCCESS_ARTICLE_ID,
                title = "E2E Reader Mode Success Article: Interstitium",
                subtitle = "Seeded item with cached reader content",
                feedSource = swiftWeekly,
                url = "https://www.ilpost.it/2026/05/25/interstitium/",
                imageUrl = READER_SUCCESS_IMAGE_URL,
                content = FEED_CONTENT_NO_URL_HTML,
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 9),
            ),
            feedItem(
                id = READER_FALLBACK_ARTICLE_ID,
                title = "E2E Reader Mode Fallback Article: The Witcher 3",
                subtitle = "Seeded item for fallback reader behavior",
                feedSource = uncategorizedFeed,
                url = "https://arstechnica.com/gaming/2026/05/" +
                    "the-witcher-3-is-a-good-game-but-that-doesnt-mean-you-have-to-like-it/",
                imageUrl = "https://cdn.arstechnica.net/wp-content/uploads/2026/05/" +
                    "The-Witcher-3-hero-image-1152x648-1779476972.jpg",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 10),
            ),
            feedItem(
                id = READER_LONG_ARTICLE_ID,
                title = "E2E Reader Mode Long Article: Scroll Retention",
                subtitle = "Seeded item long enough to scroll inside reader mode",
                feedSource = swiftWeekly,
                url = "https://e2e.feedflow.local/reader/long-article",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 10) - 1,
            ),
            feedItem(
                id = HIDDEN_ARTICLE_ID,
                title = "E2E Hidden Feed Article",
                subtitle = "This item belongs to a hidden feed",
                feedSource = hiddenFeed,
                url = "https://www.bloomberg.com/news/newsletters/2026-05-25/" +
                    "donald-trump-pushes-back-against-republican-critics-of-emerging-iran-deal",
                imageUrl = "https://assets.bwbx.io/images/users/iqjWHBFdfxIU/iOiXl22S1Ky4/v8/1200x-1.jpg",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 11),
            ),
            feedItem(
                id = PINNED_ARTICLE_ID,
                title = "E2E Pinned Feed Article: Eufy C15",
                subtitle = "This item belongs to a pinned feed",
                feedSource = pinnedFeed,
                url = "https://www.hdblog.it/home/articoli/n659381/" +
                    "anker-eufy-c15-tagliaerba-robot-economico/",
                imageUrl = "https://hd2.tudocdn.net/1344809?w=180&h=180&ext=file.jpg",
                pubDateMillis = SEED_NOW_MILLIS - (ONE_HOUR_MILLIS * 12),
            ),
        )

        private val largeFeedItems = (1..55).map { index ->
            val formattedIndex = index.toString().padStart(length = 3, padChar = '0')
            val title = if (index == 45) {
                "E2E Large Article $formattedIndex: Pagination Needle"
            } else {
                "E2E Large Article $formattedIndex"
            }
            feedItem(
                id = "e2e-large-article-$formattedIndex",
                title = title,
                subtitle = "Large seeded pagination item $formattedIndex",
                feedSource = androidWeekly,
                url = "https://e2e.feedflow.local/large/$formattedIndex",
                pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS - index,
            )
        }

        // Item 050 sits inside the 41..80 window that offset pagination used to skip once
        // scrolled-past items were flushed as read (issue #1319).
        private val paginationScrollReadFeedItems = (1..90).map { index ->
            val formattedIndex = index.toString().padStart(length = 3, padChar = '0')
            val title = if (index == 50) {
                "E2E Scroll Read Article $formattedIndex: Skip Needle"
            } else {
                "E2E Scroll Read Article $formattedIndex"
            }
            feedItem(
                id = "e2e-scroll-read-article-$formattedIndex",
                title = title,
                subtitle = "Scroll-read pagination item $formattedIndex",
                feedSource = androidWeekly,
                url = "https://e2e.feedflow.local/scroll-read/$formattedIndex",
                pubDateMillis = SEED_NOW_MILLIS + ONE_HOUR_MILLIS - index,
            )
        }

        // The leading image carries alt text so REG-111/166 can tap it by its accessibility label
        // instead of a screen point that moves whenever the title or byline reflows. It also
        // replaces the decorative (alt="") hero the reader would otherwise add.
        private const val READER_SUCCESS_HTML = """
            <article>
              <p><img src="$READER_SUCCESS_IMAGE_URL" alt="E2E reader image"></p>
              <p>E2E cached reader content loaded from the seed fixture.</p>
            </article>
        """

        // Long enough to scroll: REG-165 scrolls to the tail anchor, backgrounds the app and
        // asserts the reader did not jump back to the top. REG-188 opens the tail link and
        // asserts the same after coming back from the in-app browser.
        private const val READER_LONG_HTML = """
            <article>
              <h1>E2E Reader Mode Long Article Heading</h1>
              <p>E2E long reader head anchor.</p>
              <p>E2E long reader filler paragraph 01. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 02. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 03. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 04. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 05. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 06. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 07. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 08. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 09. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 10. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 11. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 12. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 13. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader filler paragraph 14. It exists only to make the seeded article tall enough that the reader has somewhere to scroll to, so a test can prove the scroll position survives.</p>
              <p>E2E long reader tail anchor.</p>
              <p><a href="https://example.com/e2e-reader-link">E2E long reader tail link</a></p>
            </article>
        """

        private const val READER_SUCCESS_MARKDOWN =
            "![E2E reader image]($READER_SUCCESS_IMAGE_URL)\n\n" +
                "E2E cached reader content loaded from the seed fixture.\n"

        private const val READER_FALLBACK_MARKDOWN = "E2E fallback reader content loaded from the seed fixture.\n"

        private val READER_LONG_MARKDOWN = buildString {
            append("# E2E Reader Mode Long Article Heading\n\n")
            append("E2E long reader head anchor.\n\n")
            for (index in 1..14) {
                val number = index.toString().padStart(2, '0')
                append("E2E long reader filler paragraph $number. It exists only to make the seeded article tall ")
                append("enough that the reader has somewhere to scroll to, so a test can prove the scroll position ")
                append("survives.\n\n")
            }
            append("E2E long reader tail anchor.\n\n")
            append("[E2E long reader tail link](https://example.com/e2e-reader-link)\n")
        }

        private const val READER_FALLBACK_HTML = """
            <article>
              <p>E2E fallback reader content loaded from the seed fixture.</p>
            </article>
        """

        private fun feedSource(
            id: String,
            url: String,
            title: String,
            category: FeedSourceCategory?,
            fetchFailed: Boolean = false,
            isHiddenFromTimeline: Boolean = false,
            isPinned: Boolean = false,
            logoUrl: String? = null,
            websiteUrl: String = url.removeSuffix(".xml"),
        ): FeedSource =
            FeedSource(
                id = id,
                url = url,
                title = title,
                category = category,
                lastSyncTimestamp = SEED_NOW_MILLIS,
                logoUrl = logoUrl,
                websiteUrl = websiteUrl,
                fetchFailed = fetchFailed,
                articleOpenMode = ArticleOpenMode.DEFAULT,
                isHiddenFromTimeline = isHiddenFromTimeline,
                isPinned = isPinned,
                isNotificationEnabled = false,
                isHideImagesEnabled = false,
            )

        private fun feedItem(
            id: String,
            title: String,
            subtitle: String,
            feedSource: FeedSource,
            pubDateMillis: Long,
            url: String = "https://e2e.feedflow.local/articles/$id",
            imageUrl: String? = null,
            commentsUrl: String? = null,
            content: String? = null,
        ): FeedItem =
            FeedItem(
                id = id,
                url = url,
                title = title,
                subtitle = subtitle,
                content = content,
                imageUrl = imageUrl,
                feedSource = feedSource,
                pubDateMillis = pubDateMillis,
                isRead = false,
                dateString = null,
                commentsUrl = commentsUrl,
                isBookmarked = false,
            )
    }
}
