package com.prof18.feedflow.shared.domain.feedsync

import com.prof18.feedflow.core.model.CloudPendingFeedOrCategoryChange
import com.prof18.feedflow.core.model.SyncAccounts
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.database.CloudArticleFlag
import com.prof18.feedflow.database.CloudPendingArticleFlag
import com.prof18.feedflow.database.DatabaseHelper
import com.prof18.feedflow.feedsync.database.data.SyncedDatabaseHelper
import com.prof18.feedflow.shared.data.SettingsRepository
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class PendingCloudChangesManager(
    private val database: DatabaseHelper,
    private val syncDatabase: SyncedDatabaseHelper,
    private val accounts: AccountsRepository,
    private val settings: SettingsRepository,
    private val dispatcherProvider: DispatcherProvider,
) {
    private val initialization = Mutex()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val isUploadRequired = combine(accounts.currentAccountState, settings.cloudSyncSessionState) { _, _ ->
        if (accounts.isSyncEnabled()) currentSession() else null
    }.flatMapLatest { session ->
        if (session == null) {
            flowOf(false)
        } else {
            combine(
                database.observeCloudPendingArticleFlags(session),
                database.observeCloudPendingFeedAndCategoryChanges(session),
                settings.isSyncUploadRequired,
            ) { articles, feedAndCategoryChanges, dirty ->
                articles || feedAndCategoryChanges || dirty
            }
        }
    }.flowOn(dispatcherProvider.io)

    private fun currentSession(): String = "${accounts.getCurrentSyncAccount().name}-${settings.cloudSyncSession()}"

    // The session lock is held during sync database writes, so waiting for it on the main thread can cause an ANR.
    suspend fun sessionForEdit(): String? = withContext(dispatcherProvider.io) {
        initialization.withLock {
            if (!accounts.isSyncEnabled()) return@withLock null
            val session = currentSession()
            database.ensureCloudSyncState(session)
            checkAccountSession(session)
            session
        }
    }

    fun checkAccountSession(session: String) {
        check(accounts.isSyncEnabled() && currentSession() == session) { "Cloud sync account changed" }
    }

    suspend fun hasPendingChanges(): Boolean {
        val session = sessionForEdit() ?: return false
        return database.getCloudPendingArticleFlags(session).isNotEmpty() ||
            database.getCloudPendingFeedAndCategoryChanges(session).isNotEmpty()
    }

    suspend fun capturePendingChanges(): CloudUploadBatch {
        val session = requireNotNull(sessionForEdit())
        val articleFlags = database.getCloudPendingArticleFlags(session)
        val feedAndCategoryChanges = database.getCloudPendingFeedAndCategoryChanges(session)
        return withAccountSession(session) {
            CloudUploadBatch(session, articleFlags, accounts.getCurrentSyncAccount(), feedAndCategoryChanges)
        }
    }

    suspend fun applyChangesToSyncDatabase(batch: CloudUploadBatch) {
        syncDatabase.applyPendingFeedAndCategoryChanges(batch.feedAndCategoryChanges) { block ->
            withAccountSession(batch.session, block)
        }
        syncDatabase.applyPendingArticleFlags(
            readFields = batch.articleFlags.filter { it.field == CloudArticleFlag.READ }
                .associate { it.itemId to it.value },
            bookmarkFields = batch.articleFlags.filter { it.field == CloudArticleFlag.BOOKMARK }
                .associate { it.itemId to it.value },
            withCurrentSession = { block -> withAccountSession(batch.session, block) },
        )
    }

    suspend fun markChangesAsUploaded(batch: CloudUploadBatch) {
        checkAccountSession(batch.session)
        database.acknowledgeCloudPendingArticleFlags(batch.session, batch.articleFlags)
        database.acknowledgeCloudPendingFeedAndCategoryChanges(batch.session, batch.feedAndCategoryChanges)
        if (hasPendingChanges()) settings.setIsSyncUploadRequired(true)
    }

    fun <T> withAccountSession(session: String?, block: () -> T): T = settings.withCloudSession {
        if (session != null) {
            checkAccountSession(session)
        } else {
            check(!accounts.isSyncEnabled()) { "Cloud sync account changed" }
        }
        block()
    }

    suspend fun mergeFeedAndCategoryChangesIntoAppDatabase(session: String) {
        val snapshot = syncDatabase.getFeedAndCategorySnapshot()
        database.applyCloudFeedAndCategoryChanges(snapshot, session) { block -> withAccountSession(session, block) }
    }
}

internal data class CloudUploadBatch(
    val session: String,
    val articleFlags: List<CloudPendingArticleFlag>,
    val account: SyncAccounts,
    val feedAndCategoryChanges: List<CloudPendingFeedOrCategoryChange>,
)
