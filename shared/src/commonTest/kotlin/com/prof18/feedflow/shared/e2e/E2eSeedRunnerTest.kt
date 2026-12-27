@file:Suppress("MagicNumber")

package com.prof18.feedflow.shared.e2e

import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.DescriptionLineLimit
import com.prof18.feedflow.core.model.FeedFilter
import com.prof18.feedflow.core.model.FeedLayout
import com.prof18.feedflow.core.model.FeedOrder
import com.prof18.feedflow.core.model.FeedUpdateStatus
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.NoFeedSourcesStatus
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.utils.ContentDirection
import com.prof18.feedflow.core.utils.ContentDirectionDetector
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.networkcore.NetworkSettings
import com.prof18.feedflow.shared.data.FeedAppearanceSettingsRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.audio.AudioPlaybackPositionRepository
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feeditem.FeedItemContentFileHandler
import com.prof18.feedflow.shared.domain.feeditem.ReaderContentCacheMigration
import com.prof18.feedflow.shared.domain.feedsync.AccountsRepository
import com.prof18.feedflow.shared.domain.parser.readerContentFormat
import com.prof18.feedflow.shared.test.KoinTestBase
import com.prof18.klead.KleadOutput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.koin.test.inject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class E2eSeedRunnerTest : KoinTestBase() {

    @Test
    fun `report seed publishes the cached report article to the current timeline`() = runTest {
        val feedStateRepository: FeedStateRepository by inject()
        seedRunner.run(action = "report-accepted", profileName = null)

        assertEquals("e2e-article-report", feedStateRepository.feedState.value.first().id)
        assertNotNull(feedItemContentFileHandler.loadFeedItemContent("e2e-article-report"))
    }

    @Test
    fun `audio seed accepts a validated fixture URL override only for audio profile`() = runTest {
        val fixture = "http://127.0.0.1:18765/episode.wav"
        val positions: AudioPlaybackPositionRepository by inject()
        positions.savePosition(E2eSeedRunner.SEED_AUDIO_ID, 55_000, 60_000)
        positions.savePosition("user-episode", 42_000)
        val seededSpeechId = "speech:${E2eSeedRunner.SEED_AUDIO_ID}:content"
        positions.savePosition(seededSpeechId, 70_000, 81_000)
        seedRunner.run(
            action = E2eSeedRunner.ACTION_RESET_AND_SEED,
            profileName = "audio-episode",
            audioUrl = fixture,
        )
        assertEquals(fixture, databaseHelper.getFeedItemAudioUrl(E2eSeedRunner.SEED_AUDIO_ID))
        assertEquals(0L, positions.getPosition(E2eSeedRunner.SEED_AUDIO_ID))
        assertEquals(0L, positions.getPosition(seededSpeechId))
        assertEquals(42_000L, positions.getPosition("user-episode"))
        seedRunner.run(
            action = E2eSeedRunner.ACTION_RESET_AND_SEED,
            profileName = "audio-episode",
            audioUrl = "file:///episode.wav",
        )
        assertEquals(E2eSeedRunner.SEED_AUDIO_URL, databaseHelper.getFeedItemAudioUrl(E2eSeedRunner.SEED_AUDIO_ID))
    }

    private val seedRunner: E2eSeedRunner by inject()
    private val databaseHelper: DatabaseHelper by inject()
    private val settingsRepository: SettingsRepository by inject()
    private val feedAppearanceSettingsRepository: FeedAppearanceSettingsRepository by inject()
    private val feedItemContentFileHandler: FeedItemContentFileHandler by inject()
    private val accountsRepository: AccountsRepository by inject()
    private val networkSettings: NetworkSettings by inject()

    @Test
    fun `content-rich profile seeds deterministic content and settings`() = runTest {
        settingsRepository.setForceEnglishEnabled(true)
        seedRunner.resetAndSeed(E2eSeedProfile.CONTENT_RICH)

        assertFalse(settingsRepository.getForceEnglishEnabled())

        assertEquals(3, databaseHelper.getFeedSourceCategories().size)
        assertEquals(7, databaseHelper.getFeedSources().size)

        val timelineItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 50,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val timelineTitles = timelineItems.mapNotNull { it.title }

        assertTrue(timelineTitles.first().startsWith("E2E Newest Unread Article"))
        assertFalse("E2E Hidden Feed Article" in timelineTitles)
        assertFalse("E2E blockedword Article" in timelineTitles)

        val bookmarkedItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Bookmarks,
            pageSize = 50,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        assertEquals(2, bookmarkedItems.size)

        val fetchFailedFeed = databaseHelper.getFeedSources()
            .first { it.title == "VeneziaToday" }
        assertTrue(fetchFailedFeed.fetchFailed)

        assertFalse(settingsRepository.getRefreshFeedsOnLaunch())
        assertEquals(ArticleOpenMode.FULL_ARTICLE, settingsRepository.getArticleOpenMode())
        assertEquals(FeedLayout.LIST, feedAppearanceSettingsRepository.getFeedLayout())
        assertEquals(DescriptionLineLimit.THREE, feedAppearanceSettingsRepository.getDescriptionLineLimit())
        assertTrue(
            feedItemContentFileHandler.isContentAvailable(E2eSeedRunner.READER_SUCCESS_ARTICLE_ID),
        )
    }

    @Test
    fun `seeding closes the open drawer categories`() = runTest {
        settingsRepository.setExpandedDrawerCategoryIds(setOf("uncategorized"))

        seedRunner.resetAndSeed(E2eSeedProfile.CONTENT_RICH)

        assertEquals(emptySet(), settingsRepository.expandedDrawerCategoryIdsFlow.value)
    }

    @Test
    fun `the empty profile clears the no feeds status that a refresh on launch left`() = runTest {
        val feedStateRepository: FeedStateRepository by inject()
        feedStateRepository.emitUpdateStatus(NoFeedSourcesStatus)

        seedRunner.resetAndSeed(E2eSeedProfile.EMPTY)

        assertEquals<FeedUpdateStatus>(FinishedFeedUpdateStatus, feedStateRepository.updateState.value)
    }

    @Test
    fun `seeding puts Uncategorized back at the top of the sidebar after a reorder`() = runTest {
        settingsRepository.setUncategorizedPosition(3)

        seedRunner.resetAndSeed(E2eSeedProfile.CONTENT_RICH)

        assertEquals(0, settingsRepository.uncategorizedPositionFlow.value)
    }

    @Test
    fun `seeding clears the stored article browser`() = runTest {
        settingsRepository.selectArticleBrowser("org.mozilla.firefox")

        seedRunner.resetAndSeed(E2eSeedProfile.CONTENT_RICH)

        assertNull(settingsRepository.getArticleBrowserId())
    }

    @Test
    fun `reader-mode profile stores reader content in the format this platform caches`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.READER_MODE)

        val articles = listOf(
            E2eSeedRunner.READER_SUCCESS_ARTICLE_ID,
            E2eSeedRunner.READER_FALLBACK_ARTICLE_ID,
            E2eSeedRunner.READER_LONG_ARTICLE_ID,
        )
        articles.forEach { id ->
            val content = assertNotNull(feedItemContentFileHandler.loadFeedItemContent(id), id)
            when (readerContentFormat) {
                KleadOutput.MARKDOWN -> {
                    assertFalse("<" in content, "$id holds HTML: $content")
                    assertFalse(content.lines().any { it.startsWith("    ") }, "$id has an indented code block")
                }
                KleadOutput.HTML -> assertTrue(content.trim().startsWith("<article>"), id)
            }
        }
        val success = feedItemContentFileHandler.loadFeedItemContent(E2eSeedRunner.READER_SUCCESS_ARTICLE_ID)
        assertTrue("E2E cached reader content loaded from the seed fixture." in success.orEmpty())
        assertTrue("E2E reader image" in success.orEmpty())
    }

    @Test
    fun `seeded reader content survives the reader cache migration that runs after the seed`() = runTest {
        val migration: ReaderContentCacheMigration by inject()
        settingsRepository.setReaderContentCacheVersion(0)

        seedRunner.resetAndSeed(E2eSeedProfile.READER_MODE)
        migration.clearOutdatedContent()

        assertTrue(
            feedItemContentFileHandler.isContentAvailable(E2eSeedRunner.READER_SUCCESS_ARTICLE_ID),
        )
    }

    @Test
    fun `audio-episode profile seeds an audio item and a plain control without changing base items`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.CONTENT_RICH)

        val baselineRows = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 50,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        ).map { it.url_hash to it.title }

        seedRunner.resetAndSeed(E2eSeedProfile.AUDIO_EPISODE)

        val seededRows = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 50,
            showReadItems = true,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val audioItem = seededRows.single { it.url_hash == E2eSeedRunner.SEED_AUDIO_ID }
        val controlItem = seededRows.single { it.url_hash == E2eSeedRunner.SEED_PLAIN_ID }
        val audioUrlInfo = requireNotNull(
            databaseHelper.getFeedItemUrlInfo(E2eSeedRunner.SEED_AUDIO_ID),
        )
        val controlUrlInfo = requireNotNull(
            databaseHelper.getFeedItemUrlInfo(E2eSeedRunner.SEED_PLAIN_ID),
        )

        assertEquals("audio-episode", E2eSeedProfile.AUDIO_EPISODE.queryValue)
        assertEquals(E2eSeedProfile.AUDIO_EPISODE, E2eSeedProfile.fromQueryValue("audio-episode"))
        assertEquals(E2eSeedRunner.SEED_AUDIO_TITLE, audioItem.title)
        assertEquals(E2eSeedRunner.SEED_PLAIN_TITLE, controlItem.title)
        assertEquals(E2eSeedRunner.SEED_ARTICLE_URL, audioUrlInfo.url)
        assertEquals(E2eSeedRunner.SEED_CONTROL_URL, controlUrlInfo.url)
        assertEquals(E2eSeedRunner.SEED_AUDIO_URL, audioItem.audio_url)
        assertNull(controlItem.audio_url)
        assertNull(audioItem.image_url)
        assertNull(controlItem.image_url)
        assertEquals(audioItem.pub_date?.minus(1), controlItem.pub_date)
        assertFalse(audioItem.is_read)
        assertFalse(audioItem.is_bookmarked)
        assertNotNull(
            databaseHelper.getFeedItemContent(E2eSeedRunner.SEED_AUDIO_ID)?.takeIf { it.isNotBlank() },
        )
        assertNotNull(
            databaseHelper.getFeedItemContent(E2eSeedRunner.SEED_PLAIN_ID)?.takeIf { it.isNotBlank() },
        )
        assertEquals(ArticleOpenMode.FEED_CONTENT, settingsRepository.getArticleOpenMode())
        assertTrue(feedAppearanceSettingsRepository.getHideFeedSource())
        assertTrue(feedAppearanceSettingsRepository.getHideUnreadDot())
        assertEquals(3, databaseHelper.getFeedSourceCategories().size)
        assertEquals(7, databaseHelper.getFeedSources().size)
        assertEquals(2, seededRows.size - baselineRows.size)
        assertEquals(
            baselineRows,
            seededRows.filterNot {
                it.url_hash == E2eSeedRunner.SEED_AUDIO_ID || it.url_hash == E2eSeedRunner.SEED_PLAIN_ID
            }.map { it.url_hash to it.title },
        )
        assertTrue(seededRows.indexOf(audioItem) < seededRows.indexOf(controlItem))
    }

    @Test
    fun `compact-list profile applies dense feed settings`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.COMPACT_LIST)

        assertEquals(FeedLayout.LIST, feedAppearanceSettingsRepository.getFeedLayout())
        assertTrue(feedAppearanceSettingsRepository.getHideImages())
        assertTrue(feedAppearanceSettingsRepository.getHideDate())
        assertTrue(feedAppearanceSettingsRepository.getHideFeedSource())
        assertTrue(feedAppearanceSettingsRepository.getHideUnreadDot())
        assertTrue(feedAppearanceSettingsRepository.getHideDescription())
        assertTrue(feedAppearanceSettingsRepository.getRemoveTitleFromDescription())
    }

    @Test
    fun `development feeds replace E2E data and refresh on launch`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.CONTENT_RICH)

        seedRunner.resetAndSeedDevelopmentFeeds(
            listOf(
                requireNotNull(
                    ParsedFeedSource.Builder()
                        .title("Development Feed")
                        .url("https://example.com/feed.xml")
                        .category("Development")
                        .build(),
                ),
            ),
        )

        assertEquals(listOf("Development"), databaseHelper.getFeedSourceCategories().map { it.title })
        assertEquals(listOf("https://example.com/feed.xml"), databaseHelper.getFeedSources().map { it.url })
        assertTrue(settingsRepository.getRefreshFeedsOnLaunch())
    }

    @Test
    fun `reader-mode profile seeds cached reader content and font size`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.READER_MODE)

        assertTrue(settingsRepository.isSaveItemContentOnOpenEnabled())
        assertFalse(settingsRepository.isPrefetchArticleContentEnabled())
        assertEquals(20, settingsRepository.getReaderModeFontSize())
        assertNotNull(
            databaseHelper.getFeedItemUrlInfo(E2eSeedRunner.READER_FALLBACK_ARTICLE_ID),
        )
        assertTrue(
            feedItemContentFileHandler.isContentAvailable(E2eSeedRunner.READER_FALLBACK_ARTICLE_ID),
        )
    }

    @Test
    fun `pagination-scroll-read profile seeds enough unread items and scroll-read settings`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.PAGINATION_SCROLL_READ)

        val timelineItems = databaseHelper.getFeedItems(
            feedFilter = FeedFilter.Timeline,
            pageSize = 200,
            showReadItems = false,
            sortOrder = FeedOrder.NEWEST_FIRST,
        )
        val scrollReadTitles = timelineItems
            .mapNotNull { it.title }
            .filter { it.startsWith("E2E Scroll Read Article") }

        assertEquals(90, scrollReadTitles.size)
        assertEquals("E2E Scroll Read Article 001", scrollReadTitles.first())
        assertTrue("E2E Scroll Read Article 050: Skip Needle" in scrollReadTitles)
        assertTrue("E2E Scroll Read Article 090" in scrollReadTitles)

        assertTrue(settingsRepository.getMarkFeedAsReadWhenScrolling())
        assertTrue(settingsRepository.getHideReadItems())
        assertFalse(settingsRepository.getShowReadArticlesTimeline())
    }

    @Test
    fun `rtl-content profile seeds articles covering every content direction case`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.RTL_CONTENT)

        assertNotNull(databaseHelper.getFeedItemUrlInfo(E2eSeedRunner.RTL_ARTICLE_ID))
        assertNotNull(databaseHelper.getFeedItemUrlInfo(E2eSeedRunner.RTL_NEIGHBOUR_LTR_ARTICLE_ID))
        assertNotNull(databaseHelper.getFeedItemUrlInfo(E2eSeedRunner.RTL_LATIN_PREFIX_ARTICLE_ID))
        assertNotNull(databaseHelper.getFeedItemUrlInfo(E2eSeedRunner.RTL_NEUTRAL_TITLE_ARTICLE_ID))

        // The flows assert on layout direction, so the seeded text must keep resolving the way
        // each case is meant to exercise the detector.
        assertEquals(
            ContentDirection.RIGHT_TO_LEFT,
            ContentDirectionDetector.detect(E2eSeedRunner.RTL_ARTICLE_TITLE),
        )
        assertEquals(
            ContentDirection.LEFT_TO_RIGHT,
            ContentDirectionDetector.detect(E2eSeedRunner.RTL_LATIN_PREFIX_TITLE),
        )
        assertNull(ContentDirectionDetector.detect(E2eSeedRunner.RTL_NEUTRAL_TITLE))
        assertEquals(
            ContentDirection.RIGHT_TO_LEFT,
            ContentDirectionDetector.detect(
                listOf(E2eSeedRunner.RTL_NEUTRAL_TITLE, E2eSeedRunner.RTL_ARTICLE_SUBTITLE),
            ),
        )
    }

    @Test
    fun `sync-linked-mock profile seeds selected network account`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.SYNC_LINKED_MOCK, E2eSeedAccount.FRESH_RSS)

        assertEquals(SyncAccounts.FRESH_RSS, accountsRepository.getCurrentSyncAccount())
        assertEquals(SyncAccounts.FRESH_RSS, networkSettings.getSyncAccountType())
        assertEquals("https://e2e.feedflow.local/greader", networkSettings.getSyncUrl())
        assertEquals("e2e-user", networkSettings.getSyncUsername())
        assertEquals("e2e-pass", networkSettings.getSyncPwd())
        assertNotNull(networkSettings.getLastSyncDate())
    }

    @Test
    fun `reset clears seeded content settings and cached files`() = runTest {
        seedRunner.resetAndSeed(E2eSeedProfile.CONTENT_RICH)

        seedRunner.reset()

        assertEquals(emptyList(), databaseHelper.getFeedSourceCategories())
        assertEquals(emptyList(), databaseHelper.getFeedSources())
        assertEquals(emptyList(), databaseHelper.observeBlockedWords().first())
        assertFalse(
            feedItemContentFileHandler.isContentAvailable(E2eSeedRunner.READER_SUCCESS_ARTICLE_ID),
        )
        assertEquals(FeedOrder.NEWEST_FIRST, feedAppearanceSettingsRepository.getFeedOrder())
        assertFalse(settingsRepository.getShowReadArticlesTimeline())
    }
}
