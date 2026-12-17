package com.prof18.feedflow.shared.di

import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.shared.domain.recovery.FeedChallenge
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.RecoveryUpdate

/** Points two seeded feeds at one unreachable HTTPS website and records them as waiting for verification. */
internal suspend fun applyIosVerificationFixture(
    fixture: String,
    databaseHelper: DatabaseHelper,
    feedRecoveryRepository: FeedRecoveryRepository,
) {
    check(fixture == "pending") { "Unknown iOS verification fixture: $fixture" }

    fixtureUrls.forEach { (sourceId, url) ->
        val seededSource = databaseHelper.getFeedSources().first { it.id == sourceId }
        val source = seededSource.copy(url = url, websiteUrl = null)
        databaseHelper.updateFeedSource(source)
        val challenge = FeedChallenge(
            requestedUrl = source.url,
            effectiveUrl = source.url,
            statusCode = 403,
            retryAfter = null,
        )
        feedRecoveryRepository.apply(
            update = RecoveryUpdate.RecordChallenge(source = source, challenge = challenge, previous = null),
            ticket = feedRecoveryRepository.issueTicket(),
        )
    }
}

private val fixtureUrls = mapOf(
    "e2e-feed-android-weekly" to "https://feed-verification.invalid/rss",
    "e2e-feed-swift-weekly" to "https://feed-verification.invalid/second",
)
