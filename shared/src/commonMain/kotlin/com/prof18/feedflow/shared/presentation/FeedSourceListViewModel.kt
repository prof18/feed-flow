package com.prof18.feedflow.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.FeedOperation
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.FeedSourceListState
import com.prof18.feedflow.core.model.FeedSourceState
import com.prof18.feedflow.core.model.RecoveryMode
import com.prof18.feedflow.core.model.canonical
import com.prof18.feedflow.core.model.canonicalCategoryName
import com.prof18.feedflow.core.model.trimmed
import com.prof18.feedflow.shared.data.SettingsRepository
import com.prof18.feedflow.shared.domain.feed.FeedSourcesRepository
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feedcategories.FeedCategoryRepository
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRequest
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryService
import com.prof18.feedflow.shared.domain.recovery.FeedSourceRecoveryUiState
import com.prof18.feedflow.shared.domain.recovery.RecoveryTicket
import com.prof18.feedflow.shared.domain.recovery.VerificationFailure
import com.prof18.feedflow.shared.domain.recovery.WebsiteProfileCleaner
import com.prof18.feedflow.shared.domain.recovery.WebsiteVerificationFailure
import com.prof18.feedflow.shared.presentation.model.DatabaseError
import com.prof18.feedflow.shared.presentation.model.DeleteFeedSourceError
import com.prof18.feedflow.shared.presentation.model.OfflineError
import com.prof18.feedflow.shared.presentation.model.SyncError
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
class FeedSourceListViewModel internal constructor(
    private val feedSourcesRepository: FeedSourcesRepository,
    private val feedCategoryRepository: FeedCategoryRepository,
    private val feedStateRepository: FeedStateRepository,
    private val settingsRepository: SettingsRepository,
    private val recoveryRepository: FeedRecoveryRepository,
    private val recoveryService: FeedRecoveryService,
    private val coordinator: FeedRecoveryCoordinator,
    private val profileCleaner: WebsiteProfileCleaner?,
) : ViewModel() {

    val verificationAvailable: Boolean = coordinator.available
    private var verificationTicket: RecoveryTicket? = null

    val recoveryStates: StateFlow<Map<String, FeedSourceRecoveryUiState>> = combine(
        recoveryRepository.accountEpochState.flatMapLatest { epoch -> recoveryRepository.recordsFlow(epoch) },
        recoveryRepository.accountEpochState,
        feedSourcesRepository.getFeedSources(),
    ) { records, epoch, sources ->
        records.filter { record ->
            record.accountEpoch == epoch && sources.any { it.id == record.sourceId && it.url == record.subscriptionUrl }
        }.associate { record ->
            record.sourceId to FeedSourceRecoveryUiState(
                verificationRequired = record.mode == RecoveryMode.VerificationRequired,
                approved = record.mode == RecoveryMode.SessionApproved,
                profileId = record.profileId,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000), emptyMap())

    fun verifyWebsite(source: FeedSource) {
        verificationTicket?.revoke()
        val ticket = recoveryRepository.issueTicket()
        verificationTicket = ticket
        viewModelScope.launch {
            val record = recoveryRepository.records(ticket.accountEpoch)[source.id]
                ?.takeIf { it.subscriptionUrl == source.url }
                ?: return@launch
            try {
                recoveryService.recover(FeedRecoveryRequest.Refresh(source, record), ticket)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = (e as? WebsiteVerificationFailure)?.reason ?: VerificationFailure.InvalidContent
                coordinator.reportFailure(reason)
            }
        }
    }

    fun cancelRecovery() {
        verificationTicket?.revoke()
        verificationTicket = null
    }

    fun clearWebsiteVerification(source: FeedSource) {
        val profileId = recoveryStates.value[source.id]?.profileId ?: return
        cancelRecovery()
        viewModelScope.launch {
            recoveryRepository.clearWebsite(profileId)
            profileCleaner?.clean()
        }
    }

    private val feedsMutableState: MutableStateFlow<FeedSourceListState> =
        MutableStateFlow(FeedSourceListState(isLoading = true))
    val feedSourcesState: StateFlow<FeedSourceListState> = feedsMutableState.asStateFlow()

    private val mutableUIErrorState: MutableSharedFlow<UIErrorState> = MutableSharedFlow()
    val errorState: SharedFlow<UIErrorState> = mutableUIErrorState.asSharedFlow()

    private val feedOperationMutableState = MutableStateFlow<FeedOperation>(FeedOperation.None)
    val feedOperationState: StateFlow<FeedOperation> = feedOperationMutableState.asStateFlow()

    private val expandedCategories = mutableSetOf<CategoryId?>()

    private val allCategories: StateFlow<List<FeedSourceCategory>> = feedCategoryRepository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        observeErrorState()
        viewModelScope.launch {
            combine(
                feedSourcesRepository.getFeedSources(),
                settingsRepository.uncategorizedPositionFlow,
            ) { feeds, uncategorizedPosition ->
                feeds to uncategorizedPosition
            }.collect { (feeds, uncategorizedPosition) ->
                val groupedSources = feeds.groupBy { it.category }

                val containsOnlyNullKey = groupedSources.keys.all { it == null }

                val feedSourceStates = mutableListOf<FeedSourceState>()

                if (containsOnlyNullKey) {
                    feedsMutableState.update {
                        FeedSourceListState(
                            feedSourcesWithoutCategory = feeds
                                .sortedWith(
                                    compareBy(
                                        { it.position },
                                        { it.title },
                                    ),
                                )
                                .toImmutableList(),
                            feedSourcesWithCategory = persistentListOf(),
                        )
                    }
                } else {
                    groupedSources.forEach { (category: FeedSourceCategory?, feedSources: List<FeedSource>) ->
                        feedSourceStates.add(
                            FeedSourceState(
                                categoryId = category?.id?.let { CategoryId(it) },
                                categoryName = category?.title,
                                categoryPosition = category?.position ?: uncategorizedPosition,
                                isExpanded = category?.id?.let { CategoryId(it) } in expandedCategories,
                                feedSources = feedSources
                                    .sortedWith(
                                        compareBy(
                                            { it.position },
                                            { it.title },
                                        ),
                                    )
                                    .toImmutableList(),
                            ),
                        )
                    }

                    feedsMutableState.update {
                        FeedSourceListState(
                            feedSourcesWithoutCategory = persistentListOf(),
                            feedSourcesWithCategory = feedSourceStates
                                .sortedWith(
                                    compareBy(
                                        { it.categoryPosition },
                                        { it.categoryName },
                                    ),
                                )
                                .toImmutableList(),
                        )
                    }
                }
            }
        }
    }

    private fun observeErrorState() {
        viewModelScope.launch {
            feedStateRepository.errorState
                .collect { error ->
                    when (error) {
                        is DatabaseError -> {
                            mutableUIErrorState.emit(
                                UIErrorState.DatabaseError(errorCode = error.errorCode),

                            )
                        }

                        is SyncError -> {
                            mutableUIErrorState.emit(
                                UIErrorState.SyncError(errorCode = error.errorCode, canRetry = error.canRetryRefresh),
                            )
                        }

                        is OfflineError -> {
                            mutableUIErrorState.emit(UIErrorState.Offline)
                        }

                        is DeleteFeedSourceError -> {
                            mutableUIErrorState.emit(UIErrorState.DeleteFeedSourceError)
                        }
                    }
                }
        }
    }

    fun deleteFeedSource(feedSource: FeedSource) {
        viewModelScope.launch {
            feedOperationMutableState.update { FeedOperation.Deleting }
            feedSourcesRepository.deleteFeed(feedSource)
            feedStateRepository.getFeeds()
            feedOperationMutableState.update { FeedOperation.None }
        }
    }

    fun deleteAllFeedsInCategory(feedSources: List<FeedSource>) {
        viewModelScope.launch {
            feedOperationMutableState.update { FeedOperation.Deleting }
            for (feedSource in feedSources) {
                feedSourcesRepository.deleteFeed(feedSource)
            }
            feedStateRepository.getFeeds()
            feedOperationMutableState.update { FeedOperation.None }
        }
    }

    fun updateCategoryName(categoryId: CategoryId, newName: CategoryName) {
        viewModelScope.launch {
            feedCategoryRepository.updateCategoryName(categoryId, newName)
        }
    }

    fun validateCategoryName(categoryId: CategoryId?, newName: CategoryName): CategoryNameValidationResult {
        if (newName.trimmed().name.isBlank()) {
            return CategoryNameValidationResult.BLANK
        }

        // Checks every category, including those without feeds, which the feed list doesn't show.
        val isDuplicate = allCategories.value.any { category ->
            category.id != categoryId?.value &&
                category.title.canonicalCategoryName() == newName.canonical()
        }

        return if (isDuplicate) {
            CategoryNameValidationResult.DUPLICATE
        } else {
            CategoryNameValidationResult.VALID
        }
    }

    fun deleteCategory(categoryId: CategoryId) {
        viewModelScope.launch {
            feedOperationMutableState.update { FeedOperation.Deleting }
            feedCategoryRepository.deleteCategory(categoryId.value)
            feedStateRepository.getFeeds()
            feedOperationMutableState.update { FeedOperation.None }
        }
    }

    fun expandCategory(categoryId: CategoryId?) {
        if (!expandedCategories.add(categoryId)) {
            expandedCategories.remove(categoryId)
        }

        feedsMutableState.update { oldState ->
            val newFeedSourceStates = oldState.feedSourcesWithCategory.map { feedSourceState ->
                if (categoryId == feedSourceState.categoryId) {
                    feedSourceState.copy(isExpanded = feedSourceState.isExpanded.not())
                } else {
                    feedSourceState
                }
            }
            oldState.copy(feedSourcesWithCategory = newFeedSourceStates.toImmutableList())
        }
    }

    fun updateFeedName(feedSource: FeedSource, newName: String) {
        viewModelScope.launch {
            feedSourcesRepository.updateFeedSourceName(feedSource.id, newName)
            feedStateRepository.getFeeds()
        }
    }

    fun toggleFeedPin(feedSource: FeedSource) {
        viewModelScope.launch {
            feedSourcesRepository.insertFeedSourcePreference(
                feedSourceId = feedSource.id,
                articleOpenMode = feedSource.articleOpenMode,
                isHidden = feedSource.isHiddenFromTimeline,
                isPinned = !feedSource.isPinned,
                isNotificationEnabled = feedSource.isNotificationEnabled,
                isHideImagesEnabled = feedSource.isHideImagesEnabled,
            )
        }
    }

    fun reorderCategories(categories: List<FeedSourceState>) {
        feedsMutableState.update { oldState ->
            oldState.copy(feedSourcesWithCategory = categories.toImmutableList())
        }
        viewModelScope.launch {
            feedCategoryRepository.reorderCategories(categories.map { it.categoryId?.value })
        }
    }

    fun reorderFeedSources(feedSources: List<FeedSource>) {
        feedsMutableState.update { oldState ->
            oldState.withReorderedFeedSources(feedSources)
        }
        viewModelScope.launch {
            feedSourcesRepository.reorderFeedSources(feedSources.map { it.id })
        }
    }

    private fun FeedSourceListState.withReorderedFeedSources(feedSources: List<FeedSource>): FeedSourceListState {
        val reorderedIds = feedSources.map { it.id }.toSet()

        if (feedSourcesWithoutCategory.map { it.id }.toSet() == reorderedIds) {
            return copy(feedSourcesWithoutCategory = feedSources.toImmutableList())
        }

        return copy(
            feedSourcesWithCategory = feedSourcesWithCategory.map { feedSourceState ->
                if (feedSourceState.feedSources.map { it.id }.toSet() == reorderedIds) {
                    feedSourceState.copy(feedSources = feedSources.toImmutableList())
                } else {
                    feedSourceState
                }
            }.toImmutableList(),
        )
    }
}
