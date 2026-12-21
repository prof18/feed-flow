package com.prof18.feedflow.shared.domain.feed

import co.touchlab.kermit.Logger
import com.prof18.feedflow.core.domain.DateFormatter
import com.prof18.feedflow.core.domain.FeedSourceLogoRetriever
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.DataResult
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedSourceWithUnreadCount
import com.prof18.feedflow.core.model.FeedSyncError
import com.prof18.feedflow.core.model.FinishedFeedUpdateStatus
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.model.StartedFeedUpdateStatus
import com.prof18.feedflow.core.model.SuggestedFeed
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.model.fold
import com.prof18.feedflow.core.model.isError
import com.prof18.feedflow.core.model.isSuccess
import com.prof18.feedflow.core.model.onErrorSuspend
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.core.utils.HttpHostValidator
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.feedbin.domain.FeedbinRepository
import com.prof18.feedflow.feedsync.greader.domain.GReaderRepository
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feed.httpcache.FeedRefreshScheduler
import com.prof18.feedflow.shared.domain.feedsync.AccountsRepository
import com.prof18.feedflow.shared.domain.feedsync.FeedSyncRepository
import com.prof18.feedflow.shared.domain.mappers.RssChannelMapper
import com.prof18.feedflow.shared.domain.model.AddFeedResponse
import com.prof18.feedflow.shared.domain.model.FeedAddedState
import com.prof18.feedflow.shared.domain.model.FeedEditedState
import com.prof18.feedflow.shared.domain.recovery.FeedChallenge
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.FeedVerificationRequired
import com.prof18.feedflow.shared.presentation.model.DeleteFeedSourceError
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.utils.sanitizeUrl
import com.prof18.rssparser.exception.HttpException
import com.prof18.rssparser.model.RssChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

internal class FeedSourcesRepository(
    private val databaseHelper: DatabaseHelper,
    private val accountsRepository: AccountsRepository,
    private val feedSyncRepository: FeedSyncRepository,
    private val gReaderRepository: GReaderRepository,
    private val feedbinRepository: FeedbinRepository,
    private val dispatcherProvider: DispatcherProvider,
    private val logger: Logger,
    private val feedStateRepository: FeedStateRepository,
    private val feedUrlRetriever: FeedUrlRetriever,
    private val feedSourceLogoRetriever: FeedSourceLogoRetriever,
    private val rssParserWrapper: RssParserWrapper,
    private val dateFormatter: DateFormatter,
    private val rssChannelMapper: RssChannelMapper,
    private val settingsRepository: SettingsRepository,
    private val recoveryRepository: FeedRecoveryRepository,
) {
    private val knownUrlSuffix = listOf(
        "",
        "feed",
        "feed/",
        "feed.rss",
        "rss",
        "rss/",
        "rss.xml",
        "feed.xml",
        "index.xml",
        "index.rss",
        "atom",
        "atom.xml",
        "atom.json",
        "feed.json",
        "rss.json",
        "index.json",
    )

    fun getFeedSources(): Flow<List<FeedSource>> =
        databaseHelper.getFeedSourcesFlow()

    suspend fun deleteFeed(feedSource: FeedSource, backUp: Boolean = true) {
        when (accountsRepository.getCurrentSyncAccount()) {
            SyncAccounts.FRESH_RSS, SyncAccounts.MINIFLUX, SyncAccounts.BAZQUX -> {
                gReaderRepository.deleteFeedSource(feedSource.id)
                    .onErrorSuspend {
                        feedStateRepository.emitErrorState(SyncError(FeedSyncError.DeleteFeedSourceFailed))
                    }
            }

            SyncAccounts.FEEDBIN -> {
                feedbinRepository.deleteFeedSource(feedSource.id)
                    .onErrorSuspend {
                        feedStateRepository.emitErrorState(SyncError(FeedSyncError.DeleteFeedSourceFailed))
                    }
            }

            SyncAccounts.LOCAL,
            SyncAccounts.DROPBOX,
            SyncAccounts.GOOGLE_DRIVE,
            SyncAccounts.ICLOUD,
            -> {
                val cloudSessionId = feedSyncRepository.cloudSessionForEdit()
                val withCurrentSession = feedSyncRepository.cloudEditGuard(cloudSessionId)
                try {
                    databaseHelper.deleteFeedSource(feedSource.id, cloudSessionId, withCurrentSession)
                } catch (e: Exception) {
                    logger.e(e) { "Error while deleting feed source" }
                    feedStateRepository.emitErrorState(DeleteFeedSourceError())
                    return
                }
                feedSyncRepository.localEditCommitted(cloudSessionId)
                if (backUp) feedSyncRepository.performBackup()
            }
        }
    }

    suspend fun deleteAllFeeds() {
        val cloudSessionId = feedSyncRepository.cloudSessionForEdit()
        val withCurrentSession = feedSyncRepository.cloudEditGuard(cloudSessionId)
        if (cloudSessionId != null) {
            databaseHelper.deleteAllCloudSubscriptions(cloudSessionId, withCurrentSession)
        } else {
            databaseHelper.deleteAll()
        }
        feedSyncRepository.localEditCommitted(cloudSessionId)
    }

    fun observeFeedSourcesByCategoryWithUnreadCount(): Flow<Map<FeedSourceCategory?, List<FeedSourceWithUnreadCount>>> =
        combine(
            databaseHelper.getFeedSourcesWithUnreadCountFlow(),
            settingsRepository.uncategorizedPositionFlow,
        ) { feedSources, uncategorizedPosition ->
            val sourcesByCategory = feedSources.groupBy { it.feedSource.category }
            val sortedKeys = sourcesByCategory.keys.sortedWith(sidebarCategoryOrder(uncategorizedPosition))
            sortedKeys.associateWith {
                sourcesByCategory[it]
                    ?.sortedWith(
                        compareBy(
                            { sourceWithCount -> sourceWithCount.feedSource.position },
                            { sourceWithCount -> sourceWithCount.feedSource.title },
                        ),
                    )
                    .orEmpty()
            }
        }

    suspend fun reorderPinnedFeedSources(orderedIds: List<String>) = withContext(dispatcherProvider.io) {
        databaseHelper.updatePinnedPositions(orderedIds)
    }

    suspend fun reorderFeedSources(orderedIds: List<String>) = withContext(dispatcherProvider.io) {
        databaseHelper.updateFeedSourcePositions(orderedIds)
    }

    suspend fun updateFeedSourceName(feedSourceId: String, newName: String) =
        when (accountsRepository.getCurrentSyncAccount()) {
            SyncAccounts.FRESH_RSS, SyncAccounts.MINIFLUX, SyncAccounts.BAZQUX -> {
                gReaderRepository.editFeedSourceName(feedSourceId, newName)
                    .onErrorSuspend {
                        feedStateRepository.emitErrorState(SyncError(FeedSyncError.EditFeedSourceNameFailed))
                    }
            }

            SyncAccounts.FEEDBIN -> {
                feedbinRepository.editFeedSourceName(feedSourceId, newName)
                    .onErrorSuspend {
                        feedStateRepository.emitErrorState(SyncError(FeedSyncError.EditFeedSourceNameFailed))
                    }
            }
            SyncAccounts.LOCAL,
            SyncAccounts.DROPBOX,
            SyncAccounts.GOOGLE_DRIVE,
            SyncAccounts.ICLOUD,
            -> {
                val cloudSessionId = feedSyncRepository.cloudSessionForEdit()
                databaseHelper.updateFeedSourceName(
                    feedSourceId = feedSourceId,
                    newName = newName,
                    cloudSessionId = cloudSessionId,
                    withCurrentSession = feedSyncRepository.cloudEditGuard(cloudSessionId),
                )
                feedSyncRepository.localEditCommitted(cloudSessionId)
                feedSyncRepository.performBackup()
            }
        }

    fun getKeepUnreadOnScrollFeedSourceIds(): Flow<Set<String>> =
        databaseHelper.getKeepUnreadOnScrollFeedSourceIdsFlow()

    suspend fun insertFeedSourcePreference(
        feedSourceId: String,
        articleOpenMode: ArticleOpenMode,
        isHidden: Boolean,
        isPinned: Boolean,
        isNotificationEnabled: Boolean,
        isHideImagesEnabled: Boolean,
    ) = withContext(dispatcherProvider.io) {
        val pinnedFeedSourceIds = if (isPinned) {
            databaseHelper.getPinnedFeedSourceIds()
        } else {
            emptyList()
        }
        databaseHelper.insertFeedSourcePreference(
            feedSourceId = feedSourceId,
            articleOpenMode = articleOpenMode,
            isHidden = isHidden,
            isPinned = isPinned,
            isNotificationEnabled = isNotificationEnabled,
            isHideImagesEnabled = isHideImagesEnabled,
        )
        if (isPinned && feedSourceId !in pinnedFeedSourceIds) {
            databaseHelper.updatePinnedPositions(pinnedFeedSourceIds + feedSourceId)
        }
    }

    suspend fun addFeedSource(
        feedUrl: String,
        categoryName: FeedSourceCategory?,
        isNotificationEnabled: Boolean,
        hideYouTubeShorts: Boolean = false,
    ): FeedAddedState {
        dropMemoisedLogoLookups()
        val sanitizedUrl = sanitizeUrl(feedUrl.trim())
        if (!HttpHostValidator.isUrlSafeForHttpClient(sanitizedUrl)) {
            return FeedAddedState.Error.InvalidUrl(canForceAdd = false)
        }
        val url = YouTubeChannelUrl.normalizePlaylistUrl(sanitizedUrl)
            ?: YouTubeChannelUrl.normalizeFeedUrl(sanitizedUrl) ?: sanitizedUrl
        if (hideYouTubeShorts &&
            (YouTubeChannelUrl.parse(url) != null || YouTubeChannelUrl.channelIdFromFeedUrl(url) != null)
        ) {
            return addChannelWithoutShorts(url, categoryName, isNotificationEnabled)
        }
        return addResolvedFeed(url, categoryName, isNotificationEnabled)
    }

    private suspend fun addResolvedFeed(
        url: String,
        categoryName: FeedSourceCategory?,
        isNotificationEnabled: Boolean,
        fetchedFeed: AddFeedResponse.FeedFound? = null,
    ): FeedAddedState =
        when (accountsRepository.getCurrentSyncAccount()) {
            SyncAccounts.FRESH_RSS, SyncAccounts.MINIFLUX, SyncAccounts.BAZQUX -> addFeedSourceForFreshRss(
                url,
                categoryName,
                isNotificationEnabled,
            )

            SyncAccounts.FEEDBIN -> addFeedSourceForFeedbin(
                url,
                categoryName,
                isNotificationEnabled,
            )
            SyncAccounts.LOCAL,
            SyncAccounts.DROPBOX,
            SyncAccounts.GOOGLE_DRIVE,
            SyncAccounts.ICLOUD,
            -> if (fetchedFeed != null) {
                addFeedSource(fetchedFeed, isNotificationEnabled)
            } else {
                addFeedSourceForLocalAccount(url, categoryName, isNotificationEnabled)
            }
        }

    private suspend fun addChannelWithoutShorts(
        originalUrl: String,
        category: FeedSourceCategory?,
        notifications: Boolean,
    ): FeedAddedState {
        val channelUrl = YouTubeChannelUrl.normalizeFeedUrl(originalUrl)
            ?: feedUrlRetriever.getFeedUrl(originalUrl)
        val id = channelUrl?.let(YouTubeChannelUrl::channelIdFromFeedUrl)
        val fullFeed = channelUrl?.let { fetchSingleFeed(it, category) } as? AddFeedResponse.FeedFound
        val filteredUrl = id?.let(YouTubeChannelUrl::noShortsFeedUrl)
        val filteredFeed = if (fullFeed != null && filteredUrl != null) {
            fetchSingleFeed(filteredUrl, category) as? AddFeedResponse.FeedFound
        } else {
            null
        }
        currentCoroutineContext().ensureActive()
        if (fullFeed == null || filteredFeed == null || filteredFeed.rssChannel.items.isEmpty() ||
            fullFeed.parsedFeedSource.title.isBlank()
        ) {
            return addFullChannelFallback(originalUrl, fullFeed, category, notifications)
        }
        val title = fullFeed.parsedFeedSource.title
        return addResolvedFeed(
            filteredFeed.parsedFeedSource.url,
            category,
            notifications,
            fetchedFeed = filteredFeed.copy(parsedFeedSource = filteredFeed.parsedFeedSource.copy(title = title)),
        )
    }

    private suspend fun addFullChannelFallback(
        originalUrl: String,
        fullFeed: AddFeedResponse.FeedFound?,
        category: FeedSourceCategory?,
        notifications: Boolean,
    ): FeedAddedState {
        val result = addResolvedFeed(
            fullFeed?.parsedFeedSource?.url ?: originalUrl,
            category,
            notifications,
            fetchedFeed = fullFeed,
        )
        return if (result is FeedAddedState.FeedAdded) result.copy(shortsFilterFallback = true) else result
    }

    suspend fun editFeedSource(
        newFeedSource: FeedSource,
        originalFeedSource: FeedSource?,
    ): FeedEditedState {
        dropMemoisedLogoLookups()
        return feedStateRepository.runUserWrite<FeedEditedState>(FeedEditedState.Error.GenericError) {
            if (newFeedSource != originalFeedSource) {
                databaseHelper.insertFeedSourcePreference(
                    feedSourceId = newFeedSource.id,
                    articleOpenMode = newFeedSource.articleOpenMode,
                    isHidden = newFeedSource.isHiddenFromTimeline,
                    isPinned = newFeedSource.isPinned,
                    isNotificationEnabled = newFeedSource.isNotificationEnabled,
                    isHideImagesEnabled = newFeedSource.isHideImagesEnabled,
                )
                feedStateRepository.getFeeds()
            }
            return when (accountsRepository.getCurrentSyncAccount()) {
                SyncAccounts.FRESH_RSS, SyncAccounts.MINIFLUX, SyncAccounts.BAZQUX ->
                    editFeedSourceForFreshRss(newFeedSource, originalFeedSource)
                SyncAccounts.FEEDBIN -> editFeedSourceForFeedbin(newFeedSource, originalFeedSource)
                SyncAccounts.LOCAL,
                SyncAccounts.DROPBOX,
                SyncAccounts.GOOGLE_DRIVE,
                SyncAccounts.ICLOUD,
                -> editFeedSourceForLocalAccount(newFeedSource, originalFeedSource)
            }
        }
    }

    private suspend fun addFeedSourceForLocalAccount(
        feedUrl: String,
        categoryName: FeedSourceCategory?,
        isNotificationEnabled: Boolean,
    ): FeedAddedState {
        databaseHelper.getFeedSources().firstOrNull { it.url == feedUrl }?.let {
            return FeedAddedState.FeedAlreadyExists(it.title)
        }
        return when (val feedResponse = fetchSingleFeed(feedUrl, categoryName)) {
            is AddFeedResponse.FeedFound -> {
                addFeedSource(feedResponse, isNotificationEnabled)
            }

            is AddFeedResponse.FetchError -> FeedAddedState.Error.FetchFailed(feedResponse.statusCode)

            is AddFeedResponse.VerificationRequired -> feedResponse.failure.challenge.let { challenge ->
                val supported = recoveryRepository.supported
                FeedAddedState.Error.FetchFailed(
                    statusCode = challenge.statusCode,
                    verificationUrl = challenge.effectiveUrl.takeIf { supported },
                    blockedUntil = challenge.blockedUntil().takeIf { supported },
                    challengedUrl = challenge.requestedUrl.takeIf { supported },
                )
            }

            AddFeedResponse.EmptyFeed -> {
                FeedAddedState.Error.InvalidTitleLink(canForceAdd = true)
            }

            AddFeedResponse.NotRssFeed -> {
                FeedAddedState.Error.InvalidUrl(canForceAdd = true)
            }
        }
    }

    private suspend fun addFeedSourceForFreshRss(
        originalUrl: String,
        categoryName: FeedSourceCategory?,
        isNotificationEnabled: Boolean,
    ): FeedAddedState {
        for (actualUrl in getCandidateFeedUrls(originalUrl, allowServerDiscovery = true)) {
            logger.d { "Trying with actualUrl: $actualUrl" }

            val addResult = gReaderRepository.addFeedSource(
                url = actualUrl,
                categoryName = categoryName,
                isNotificationEnabled = isNotificationEnabled,
            )
            if (addResult.isSuccess()) {
                if (YouTubeChannelUrl.parse(originalUrl) != null || isYouTubeFeedUrl(originalUrl)) {
                    finalizeFreshRssFeedAddition()
                }
                return FeedAddedState.FeedAdded()
            }
        }

        logger.d { "Trying to get: $originalUrl" }
        val url = discoverDeclaredFeedUrl(originalUrl)
            ?: return FeedAddedState.Error.InvalidUrl(canForceAdd = false)
        logger.d { "Found url: $url" }

        val addResult = gReaderRepository.addFeedSource(
            url = url,
            categoryName = categoryName,
            isNotificationEnabled = isNotificationEnabled,
        )
        if (addResult.isError()) {
            return FeedAddedState.Error.GenericError(canForceAdd = false)
        }

        finalizeFreshRssFeedAddition()
        return FeedAddedState.FeedAdded()
    }

    private suspend fun finalizeFreshRssFeedAddition() {
        feedStateRepository.emitUpdateStatus(StartedFeedUpdateStatus)
        gReaderRepository.sync()
        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
        feedStateRepository.getFeeds()
    }

    /**
     * This repository lives as long as the screen that owns it. Per action, not per fetch: hiding
     * a YouTube channel's shorts parses two feeds and should still read the website once.
     */
    private suspend fun dropMemoisedLogoLookups() = feedSourceLogoRetriever.invalidateLookupCaches()

    private suspend fun fetchSingleFeed(
        url: String,
        category: FeedSourceCategory?,
    ): AddFeedResponse = withContext(dispatcherProvider.io) {
        val addResult = when (val outcome = guessLinkAndParseFeed(url)) {
            is GuessOutcome.Found -> outcome.result
            is GuessOutcome.HttpFailure -> return@withContext AddFeedResponse.FetchError(outcome.statusCode)
            is GuessOutcome.Challenge -> return@withContext AddFeedResponse.VerificationRequired(outcome.failure)
            GuessOutcome.NotFound -> return@withContext AddFeedResponse.NotRssFeed
        }
        val rssChannel = addResult.channel
        val urlToSave = addResult.usedUrl

        logger.d { "<- Got back ${rssChannel.title}" }

        val title = rssChannelMapper.getFeedTitle(rssChannel)

        if (title != null) {
            val logoUrl = feedSourceLogoRetriever.getFeedSourceLogoUrl(rssChannel, feedUrl = urlToSave)

            val parsedFeedSource = ParsedFeedSource(
                id = urlToSave.hashCode().toString(),
                url = urlToSave,
                title = title,
                category = category,
                logoUrl = logoUrl,
                websiteUrl = rssChannel.link,
            )

            return@withContext AddFeedResponse.FeedFound(
                rssChannel = rssChannel,
                parsedFeedSource = parsedFeedSource,
            )
        } else {
            return@withContext AddFeedResponse.EmptyFeed
        }
    }

    private suspend fun editFeedSourceForLocalAccount(
        newFeedSource: FeedSource,
        originalFeedSource: FeedSource?,
    ): FeedEditedState {
        val newUrl = sanitizeUrl(newFeedSource.url)
        val previousUrl = originalFeedSource?.url

        val newName = newFeedSource.title
        val previousName = originalFeedSource?.title
        if (newName != previousName) {
            feedStateRepository.updateCurrentFilterName(newName)
        }

        if (previousUrl != null && newUrl != previousUrl &&
            YouTubeChannelUrl.channelIdFromNoShortsFeedUrl(newUrl) != null
        ) {
            return editToNoShortsFeed(newFeedSource, newUrl, previousUrl)
        }

        return if (newUrl != previousUrl) {
            when (val response = fetchSingleFeed(newUrl, newFeedSource.category)) {
                is AddFeedResponse.FeedFound -> {
                    val duplicate = otherSourceWithUrl(response.parsedFeedSource.url, newFeedSource.id)
                    if (duplicate != null) return FeedEditedState.Error.FeedAlreadyExists(duplicate.title)
                    updateFeedSource(
                        newFeedSource.copy(
                            url = response.parsedFeedSource.url,
                            isHiddenFromTimeline = newFeedSource.isHiddenFromTimeline,
                        ),
                    )
                    FeedEditedState.FeedEdited(newName)
                }

                is AddFeedResponse.FetchError -> FeedEditedState.Error.FetchFailed(response.statusCode)

                is AddFeedResponse.VerificationRequired -> response.failure.challenge.let { challenge ->
                    val supported = recoveryRepository.supported
                    FeedEditedState.Error.FetchFailed(
                        statusCode = challenge.statusCode,
                        verificationUrl = challenge.effectiveUrl.takeIf { supported },
                        blockedUntil = challenge.blockedUntil().takeIf { supported },
                        challengedUrl = challenge.requestedUrl.takeIf { supported },
                    )
                }

                AddFeedResponse.EmptyFeed -> {
                    FeedEditedState.Error.InvalidTitleLink
                }

                AddFeedResponse.NotRssFeed -> {
                    FeedEditedState.Error.InvalidUrl
                }
            }
        } else {
            updateFeedSource(newFeedSource)
            FeedEditedState.FeedEdited(newName)
        }
    }

    private suspend fun editToNoShortsFeed(
        newFeedSource: FeedSource,
        noShortsUrl: String,
        previousUrl: String,
    ): FeedEditedState {
        val filteredFeed = fetchSingleFeed(noShortsUrl, newFeedSource.category) as? AddFeedResponse.FeedFound
        currentCoroutineContext().ensureActive()
        if (filteredFeed == null || filteredFeed.rssChannel.items.isEmpty()) {
            updateFeedSource(newFeedSource.copy(url = previousUrl))
            return FeedEditedState.FeedEdited(newFeedSource.title, shortsFilterFallback = true)
        }
        otherSourceWithUrl(filteredFeed.parsedFeedSource.url, newFeedSource.id)?.let { duplicate ->
            return FeedEditedState.Error.FeedAlreadyExists(duplicate.title)
        }
        // Cleanup first: if the URL update below fails, the channel URL stays and the user can save again
        val removedShorts = databaseHelper.deleteYouTubeShorts(newFeedSource.id)
        feedSyncRepository.deleteFeedItems(removedShorts)
        updateFeedSource(newFeedSource.copy(url = filteredFeed.parsedFeedSource.url))
        feedStateRepository.getFeeds()
        return FeedEditedState.FeedEdited(newFeedSource.title)
    }

    private suspend fun otherSourceWithUrl(url: String, feedSourceId: String): FeedSource? =
        databaseHelper.getFeedSources().firstOrNull { it.url == url && it.id != feedSourceId }

    private suspend fun editFeedSourceForFreshRss(
        newFeedSource: FeedSource,
        originalFeedSource: FeedSource?,
    ): FeedEditedState {
        gReaderRepository.editFeedSource(
            newFeedSource = newFeedSource,
            originalFeedSource = originalFeedSource,
        ).fold(
            onFailure = {
                return FeedEditedState.Error.GenericError
            },
            onSuccess = {
                feedStateRepository.updateCurrentFilterName(newFeedSource.title)
                return FeedEditedState.FeedEdited(newFeedSource.title)
            },
        )
    }

    private suspend fun addFeedSourceForFeedbin(
        originalUrl: String,
        categoryName: FeedSourceCategory?,
        isNotificationEnabled: Boolean,
    ): FeedAddedState {
        for (actualUrl in getCandidateFeedUrls(originalUrl, allowServerDiscovery = true)) {
            logger.d { "Trying with actualUrl: $actualUrl" }

            val addResult = feedbinRepository.addFeedSource(
                url = actualUrl,
                categoryName = categoryName,
                isNotificationEnabled = isNotificationEnabled,
            )
            if (addResult.isSuccess()) {
                return FeedAddedState.FeedAdded()
            }
        }

        logger.d { "Trying to get: $originalUrl" }
        val url = discoverDeclaredFeedUrl(originalUrl)
            ?: return FeedAddedState.Error.InvalidUrl(canForceAdd = false)
        logger.d { "Found url: $url" }

        val addResult = feedbinRepository.addFeedSource(
            url = url,
            categoryName = categoryName,
            isNotificationEnabled = isNotificationEnabled,
        )
        if (addResult.isError()) {
            return FeedAddedState.Error.GenericError(canForceAdd = false)
        }

        return FeedAddedState.FeedAdded()
    }

    private suspend fun editFeedSourceForFeedbin(
        newFeedSource: FeedSource,
        originalFeedSource: FeedSource?,
    ): FeedEditedState {
        feedbinRepository.editFeedSource(
            newFeedSource = newFeedSource,
            originalFeedSource = originalFeedSource,
        ).fold(
            onFailure = {
                return FeedEditedState.Error.GenericError
            },
            onSuccess = {
                feedStateRepository.updateCurrentFilterName(newFeedSource.title)
                return FeedEditedState.FeedEdited(newFeedSource.title)
            },
        )
    }

    private suspend fun addFeedSource(
        feedFound: AddFeedResponse.FeedFound,
        isNotificationEnabled: Boolean,
    ): FeedAddedState = withContext(dispatcherProvider.io) {
        val rssChannel = feedFound.rssChannel
        val parsedFeedSource = feedFound.parsedFeedSource
        val currentTimestamp = dateFormatter.currentTimeMillis()
        val feedSource = FeedSource(
            id = parsedFeedSource.url.hashCode().toString(),
            url = parsedFeedSource.url,
            title = parsedFeedSource.title,
            lastSyncTimestamp = currentTimestamp,
            category = parsedFeedSource.category,
            logoUrl = parsedFeedSource.logoUrl,
            websiteUrl = rssChannel.link,
            isHiddenFromTimeline = false,
            articleOpenMode = ArticleOpenMode.DEFAULT,
            isPinned = false,
            isNotificationEnabled = isNotificationEnabled,
            isHideImagesEnabled = false,
            fetchFailed = false,
        )

        val feedItems = rssChannelMapper.getFeedItems(
            rssChannel = rssChannel,
            feedSource = feedSource,
        )

        val existingSources = databaseHelper.getFeedSources()
        val exactMatch = existingSources.firstOrNull { it.url == parsedFeedSource.url }
        if (exactMatch != null) {
            return@withContext FeedAddedState.FeedAlreadyExists(exactMatch.title)
        }
        val cloudSessionId = feedSyncRepository.cloudSessionForEdit()
        databaseHelper.insertFeedSource(
            listOf(
                parsedFeedSource.copy(
                    websiteUrl = rssChannel.link,
                ),
            ),
            cloudSessionId = cloudSessionId,
            withCurrentSession = feedSyncRepository.cloudEditGuard(cloudSessionId),
        )
        databaseHelper.insertFeedItems(feedItems, currentTimestamp)
        // After the items, so enabling notifications marks the initial articles as already notified.
        databaseHelper.updateNotificationEnabledStatus(feedSource.id, isNotificationEnabled)
        feedSyncRepository.localEditCommitted(cloudSessionId)
        feedSyncRepository.performBackup()
        feedStateRepository.emitUpdateStatus(FinishedFeedUpdateStatus)
        feedStateRepository.getFeeds()
        FeedAddedState.FeedAdded(parsedFeedSource.title)
    }

    private suspend fun updateFeedSource(feedSource: FeedSource) {
        val cloudSessionId = feedSyncRepository.cloudSessionForEdit()
        databaseHelper.updateFeedSource(
            feedSource = feedSource,
            cloudSessionId = cloudSessionId,
            withCurrentSession = feedSyncRepository.cloudEditGuard(cloudSessionId),
        )
        feedSyncRepository.localEditCommitted(cloudSessionId)
        feedSyncRepository.enqueueBackup()
    }

    private suspend fun guessLinkAndParseFeed(originalUrl: String): GuessOutcome {
        val trimmedUrl = originalUrl.trim()
        val guess = FeedGuess(trimmedUrl)
        val candidates = getCandidateFeedUrls(originalUrl)
        candidates.firstOrNull()?.let { url ->
            guess.tryUrl(url, allowBrowserTier = url == trimmedUrl)?.let { return it }
        }
        // The feeds a page declares beat suffix guesses: on WordPress, <any page>/feed is that
        // page's comments feed, not the site feed the page links to.
        val declared = discoverDeclaredFeeds(originalUrl)
        val declaredUrls = declared.feedUrls
        for (url in pageFeedUrls(declared.pageUrl, declaredUrls)) {
            guess.tryUrl(url, allowBrowserTier = true)?.takeIf { it.result.channel.hasArticles() }?.let { return it }
        }
        declaredUrls.firstOrNull()?.let { url -> guess.tryUrl(url, allowBrowserTier = true)?.let { return it } }
        for (url in candidates.drop(1)) {
            guess.tryUrl(url, allowBrowserTier = url == trimmedUrl)?.let { return it }
        }
        return guess.failure()
    }

    private inner class FeedGuess(private val originalUrl: String) {
        private var originalHttpStatus: Int? = null

        // Website verification is the last resort: the other candidates still get a chance first
        private var originalChallenge: FeedVerificationRequired? = null
        private var otherChallenge: FeedVerificationRequired? = null
        private val triedUrls = mutableSetOf<String>()

        suspend fun tryUrl(url: String, allowBrowserTier: Boolean): GuessOutcome.Found? {
            if (!triedUrls.add(url)) return null
            logger.d { "Trying with url: $url" }
            return try {
                val channel = rssParserWrapper.getRssChannel(url, allowBrowserTier = allowBrowserTier)
                GuessOutcome.Found(AddResult(channel = channel, usedUrl = url))
            } catch (e: CancellationException) {
                throw e
            } catch (e: FeedVerificationRequired) {
                if (url == originalUrl) originalChallenge = e else otherChallenge = otherChallenge ?: e
                logger.d { "Website verification required: $url" }
                null
            } catch (e: Throwable) {
                if (url == originalUrl) originalHttpStatus = (e as? HttpException)?.code
                logger.d(e) { "Failed to parse rssChannel: $url" }
                null
            }
        }

        fun failure(): GuessOutcome = guessFailure(originalChallenge ?: otherChallenge, originalHttpStatus)
    }

    private fun FeedChallenge.blockedUntil(): Long? = FeedRefreshScheduler.computeBackoffTimestamp(
        now = dateFormatter.currentTimeMillis(),
        retryAfter = retryAfter,
    )

    private fun guessFailure(challenge: FeedVerificationRequired?, originalHttpStatus: Int?): GuessOutcome = when {
        challenge != null -> GuessOutcome.Challenge(challenge)
        originalHttpStatus != null -> GuessOutcome.HttpFailure(originalHttpStatus)
        else -> GuessOutcome.NotFound
    }

    private suspend fun getCandidateFeedUrls(
        originalUrl: String,
        allowServerDiscovery: Boolean = false,
    ): List<String> =
        if (isYouTubeFeedUrl(originalUrl)) {
            listOf(originalUrl)
        } else if (YouTubeChannelUrl.parse(originalUrl) != null) {
            listOfNotNull(
                feedUrlRetriever.getFeedUrl(originalUrl),
                originalUrl.takeIf { allowServerDiscovery },
            )
        } else {
            knownUrlSuffix.map { it.buildUrl(originalUrl).trim() }
        }

    private suspend fun discoverDeclaredFeedUrl(originalUrl: String): String? =
        discoverDeclaredFeeds(originalUrl).feedUrls.firstOrNull()

    private suspend fun discoverDeclaredFeeds(originalUrl: String): DeclaredFeeds =
        if (YouTubeChannelUrl.parse(originalUrl) != null || isYouTubeFeedUrl(originalUrl)) {
            DeclaredFeeds(pageUrl = originalUrl, feedUrls = emptyList())
        } else {
            feedUrlRetriever.getDeclaredFeeds(originalUrl)
        }

    /**
     * A category page declares its own feed after the site feed. A single post or page does the same
     * with its comments feed, so callers only take one of these when it carries articles.
     */
    private fun pageFeedUrls(pageUrl: String, declaredUrls: List<String>): List<String> {
        val pagePrefix = pageUrl.substringBefore('#').substringBefore('?').trimEnd('/') + "/"
        val siteFeedUrl = declaredUrls.firstOrNull() ?: return emptyList()
        if (siteFeedUrl.startsWith(pagePrefix)) return emptyList()
        return declaredUrls.drop(1).filter { it.startsWith(pagePrefix) }
    }

    private fun RssChannel.hasArticles(): Boolean =
        items.isNotEmpty() && items.none { it.link?.contains("#comment-") == true }

    private fun isYouTubeFeedUrl(url: String): Boolean =
        YouTubeChannelUrl.normalizeFeedUrl(url) != null || YouTubeChannelUrl.normalizePlaylistUrl(url) != null

    private fun String.buildUrl(originalUrl: String) =
        when {
            this.isEmpty() -> originalUrl
            originalUrl.endsWith("/") -> "$originalUrl$this"
            else -> "$originalUrl/$this"
        }

    suspend fun addFeedSourceWithoutFetching(
        feedUrl: String,
        feedTitle: String,
        category: FeedSourceCategory?,
        logoUrl: String?,
        isNotificationEnabled: Boolean = false,
        backUp: Boolean = true,
    ): DataResult<Unit> = withContext(dispatcherProvider.io) {
        when (accountsRepository.getCurrentSyncAccount()) {
            SyncAccounts.FRESH_RSS, SyncAccounts.MINIFLUX, SyncAccounts.BAZQUX -> {
                gReaderRepository.addFeedSource(
                    url = feedUrl,
                    categoryName = category,
                    isNotificationEnabled = isNotificationEnabled,
                )
            }

            SyncAccounts.FEEDBIN -> {
                feedbinRepository.addFeedSource(
                    url = feedUrl,
                    categoryName = category,
                    isNotificationEnabled = isNotificationEnabled,
                )
            }

            SyncAccounts.LOCAL,
            SyncAccounts.DROPBOX,
            SyncAccounts.GOOGLE_DRIVE,
            SyncAccounts.ICLOUD,
            -> {
                val cloudSessionId = feedSyncRepository.cloudSessionForEdit()
                val withCurrentSession = feedSyncRepository.cloudEditGuard(cloudSessionId)
                val parsedFeedSource = ParsedFeedSource(
                    id = feedUrl.hashCode().toString(),
                    url = feedUrl,
                    title = feedTitle,
                    category = category,
                    logoUrl = logoUrl,
                    websiteUrl = null,
                )

                if (category != null && cloudSessionId == null) {
                    databaseHelper.insertCategories(listOf(category))
                }

                databaseHelper.insertFeedSource(
                    feedSource = listOf(parsedFeedSource),
                    cloudSessionId = cloudSessionId,
                    withCurrentSession = withCurrentSession,
                )
                databaseHelper.updateNotificationEnabledStatus(parsedFeedSource.id, isNotificationEnabled)

                feedSyncRepository.localEditCommitted(cloudSessionId)
                if (backUp) feedSyncRepository.performBackup()
                DataResult.Success(Unit)
            }
        }
    }

    // Feed Suggestions refreshes and backs up once when the screen closes, not after every add or Undo.
    suspend fun addSuggestedFeed(feed: SuggestedFeed, categoryName: String) {
        val category = databaseHelper.getCategoryByName(categoryName)
            ?: FeedSourceCategory(id = categoryName.hashCode().toString(), title = categoryName)
        val result = addFeedSourceWithoutFetching(feed.url, feed.name, category, feed.logoUrl, backUp = false)
        check(result.isSuccess()) { "Unable to subscribe to ${feed.url}" }
    }

    suspend fun backupSuggestedFeeds() {
        feedSyncRepository.enqueueBackup()
    }

    private sealed interface GuessOutcome {
        data class Found(val result: AddResult) : GuessOutcome
        data class HttpFailure(val statusCode: Int) : GuessOutcome
        data class Challenge(val failure: FeedVerificationRequired) : GuessOutcome
        data object NotFound : GuessOutcome
    }

    private data class AddResult(
        val channel: RssChannel,
        val usedUrl: String,
    )
}

/** The order of the category groups in the sidebar, where null is Uncategorized. */
internal fun sidebarCategoryOrder(uncategorizedPosition: Int): Comparator<FeedSourceCategory?> =
    compareBy(
        { it?.position ?: uncategorizedPosition },
        { it?.title?.lowercase() },
    )
