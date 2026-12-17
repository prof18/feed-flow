package com.prof18.feedflow.shared.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.YouTubeOptionsState
import com.prof18.feedflow.core.utils.withSuspensionGuard
import com.prof18.feedflow.shared.domain.feed.FeedSourcesRepository
import com.prof18.feedflow.shared.domain.feed.FeedStateRepository
import com.prof18.feedflow.shared.domain.feed.YouTubeChannelUrl
import com.prof18.feedflow.shared.domain.feedcategories.FeedCategoryRepository
import com.prof18.feedflow.shared.domain.model.FeedAddedState
import com.prof18.feedflow.shared.domain.model.SyncPeriod
import com.prof18.feedflow.shared.domain.notification.NotificationRefreshEnabler
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryCoordinator
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRepository
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryRequest
import com.prof18.feedflow.shared.domain.recovery.FeedRecoveryService
import com.prof18.feedflow.shared.domain.recovery.RecoveryTicket
import com.prof18.feedflow.shared.domain.recovery.VerificationFailure
import com.prof18.feedflow.shared.domain.recovery.WebsiteVerificationFailure
import com.prof18.feedflow.shared.utils.sanitizeUrl
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class AddFeedViewModel internal constructor(
    private val categoryRepository: FeedCategoryRepository,
    private val feedSourcesRepository: FeedSourcesRepository,
    private val feedStateRepository: FeedStateRepository,
    private val recoveryService: FeedRecoveryService,
    private val recoveryRepository: FeedRecoveryRepository,
    private val coordinator: FeedRecoveryCoordinator,
    private val notificationRefreshEnabler: NotificationRefreshEnabler,
) : ViewModel() {

    private var feedUrl: String = ""
    private var channelIdentity: String? = null
    private val isAddingFeedMutableState = MutableStateFlow(false)
    val isAddingFeedState = isAddingFeedMutableState.asStateFlow()
    private val youTubeOptionsMutableState = MutableStateFlow(YouTubeOptionsState())
    val youTubeOptionsState = youTubeOptionsMutableState.asStateFlow()
    private val feedAddedMutableState: MutableSharedFlow<FeedAddedState> = MutableSharedFlow()

    val feedAddedState = feedAddedMutableState.asSharedFlow()
    val categoriesState = categoryRepository.categoriesState

    private val isNotificationEnabledMutableStateFlow: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val isNotificationEnabledState = isNotificationEnabledMutableStateFlow.asStateFlow()

    private val backgroundRefreshTurnedOnMutable = MutableSharedFlow<SyncPeriod>()
    val backgroundRefreshTurnedOn: SharedFlow<SyncPeriod> = backgroundRefreshTurnedOnMutable.asSharedFlow()

    val verificationAvailable: Boolean = coordinator.available
    private val verificationRequiredMutableState = MutableStateFlow(false)
    val verificationRequiredState = verificationRequiredMutableState.asStateFlow()
    private var pendingVerification: PendingVerification? = null
    private var verificationTicket: RecoveryTicket? = null

    init {
        viewModelScope.launch {
            categoryRepository.initCategories()
        }
    }

    fun updateFeedUrlTextFieldValue(feedUrlTextFieldValue: String) {
        if (feedUrlTextFieldValue != feedUrl) clearPendingVerification()
        feedUrl = feedUrlTextFieldValue
        val url = sanitizeUrl(feedUrlTextFieldValue.trim())
        val channel = YouTubeChannelUrl.parse(url)
        val id = channel?.channelId ?: YouTubeChannelUrl.channelIdFromFeedUrl(url)
        val identity = id?.let(YouTubeChannelUrl::feedUrl) ?: channel?.pageUrl
        youTubeOptionsMutableState.update {
            YouTubeOptionsState(
                showHideShortsToggle = identity != null,
                hideShorts = identity != null && identity == channelIdentity && it.hideShorts,
            )
        }
        channelIdentity = identity
        viewModelScope.launch {
            if (!isAddingFeedMutableState.value) {
                feedAddedMutableState.emit(FeedAddedState.FeedNotAdded)
            }
        }
    }

    fun updateNotificationStatus(status: Boolean) {
        isNotificationEnabledMutableStateFlow.update { status }
        if (status) {
            viewModelScope.launch {
                notificationRefreshEnabler.enableIfOff()?.let { period ->
                    backgroundRefreshTurnedOnMutable.emit(period)
                }
            }
        }
    }

    fun updateHideShortsStatus(status: Boolean) {
        if (!isAddingFeedMutableState.value) {
            youTubeOptionsMutableState.update { it.copy(hideShorts = status && it.showHideShortsToggle) }
        }
    }

    fun addFeed() {
        if (isAddingFeedMutableState.value) return
        isAddingFeedMutableState.value = true
        val submittedUrl = feedUrl
        val categoryName = categoryRepository.getSelectedCategory()
        val notifications = isNotificationEnabledMutableStateFlow.value
        val hideShorts = youTubeOptionsMutableState.value.hideShorts
        // The iOS share extension can be dismissed mid-add; the guard keeps it alive until the
        // writes to the app-group database finish (0xdead10cc otherwise).
        viewModelScope.launch {
            withSuspensionGuard("FeedFlow add feed") {
                try {
                    feedAddedMutableState.emit(FeedAddedState.Loading)
                    if (submittedUrl.isEmpty()) return@withSuspensionGuard
                    // Contacting the website again would start a new Retry-After delay
                    val delayed = pendingVerification?.challenge?.takeIf { it.blockedUntil != null }
                    if (delayed != null) {
                        verificationRequiredMutableState.value = true
                        feedAddedMutableState.emit(delayed)
                        return@withSuspensionGuard
                    }
                    val feedAddedState = feedSourcesRepository.addFeedSource(
                        feedUrl = submittedUrl,
                        categoryName = categoryName,
                        isNotificationEnabled = notifications,
                        hideYouTubeShorts = hideShorts,
                    )
                    val challenge = feedAddedState as? FeedAddedState.Error.FetchFailed
                    val verificationUrl = challenge?.verificationUrl
                    if (verificationUrl != null && submittedUrl == feedUrl) {
                        pendingVerification = PendingVerification(
                            subscriptionUrl = challenge.challengedUrl ?: sanitizeUrl(submittedUrl.trim()),
                            verificationUrl = verificationUrl,
                            challenge = challenge,
                        )
                        verificationRequiredMutableState.value = true
                    }
                    feedAddedMutableState.emit(feedAddedState)
                    if (feedAddedState is FeedAddedState.FeedAdded ||
                        feedAddedState is FeedAddedState.FeedAlreadyExists
                    ) {
                        isNotificationEnabledMutableStateFlow.update { false }
                        youTubeOptionsMutableState.value = YouTubeOptionsState()
                        channelIdentity = null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    feedAddedMutableState.emit(FeedAddedState.Error.GenericError(canForceAdd = false))
                } finally {
                    isAddingFeedMutableState.value = false
                }
            }
        }
    }

    fun forceAddFeed() {
        if (isAddingFeedMutableState.value) return
        isAddingFeedMutableState.value = true
        val submittedUrl = sanitizeUrl(feedUrl.trim())
        val categoryName = categoryRepository.getSelectedCategory()
        val notifications = isNotificationEnabledMutableStateFlow.value
        viewModelScope.launch {
            withSuspensionGuard("FeedFlow add feed") {
                feedAddedMutableState.emit(FeedAddedState.Loading)
                try {
                    val feedTitle = runCatching { Url(submittedUrl).host }.getOrNull() ?: submittedUrl
                    feedSourcesRepository.addFeedSourceWithoutFetching(
                        feedUrl = submittedUrl,
                        feedTitle = feedTitle,
                        category = categoryName,
                        logoUrl = null,
                        isNotificationEnabled = notifications,
                    )
                    feedStateRepository.getFeeds()
                    isNotificationEnabledMutableStateFlow.update { false }
                    youTubeOptionsMutableState.value = YouTubeOptionsState()
                    channelIdentity = null
                    feedAddedMutableState.emit(FeedAddedState.FeedAdded(feedTitle))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    feedAddedMutableState.emit(FeedAddedState.Error.GenericError(canForceAdd = false))
                } finally {
                    isAddingFeedMutableState.value = false
                }
            }
        }
    }

    fun onCategorySelected(categoryId: CategoryId) {
        categoryRepository.onCategorySelected(categoryId)
    }

    fun addNewCategory(categoryName: CategoryName) {
        viewModelScope.launch {
            categoryRepository.addNewCategory(categoryName)
        }
    }

    fun deleteCategory(categoryId: String) {
        viewModelScope.launch {
            categoryRepository.deleteCategory(categoryId)
        }
    }

    fun editCategory(categoryId: CategoryId, newName: CategoryName) {
        viewModelScope.launch {
            categoryRepository.updateCategoryName(categoryId, newName)
        }
    }

    fun validateCategoryName(categoryId: CategoryId?, newName: CategoryName): CategoryNameValidationResult =
        categoryRepository.validateCategoryName(categoryId, newName)

    fun verifyWebsite() {
        val pending = pendingVerification ?: return
        verificationTicket?.revoke()
        val ticket = recoveryRepository.issueTicket()
        verificationTicket = ticket
        val request = FeedRecoveryRequest.Add(
            subscriptionUrl = pending.subscriptionUrl,
            verificationUrl = pending.verificationUrl,
            blockedUntil = pending.challenge.blockedUntil,
            category = categoryRepository.getSelectedCategory(),
            notificationsEnabled = isNotificationEnabledMutableStateFlow.value,
        )
        viewModelScope.launch {
            try {
                val source = recoveryService.recover(request, ticket)
                pendingVerification = null
                verificationRequiredMutableState.value = false
                isNotificationEnabledMutableStateFlow.update { false }
                feedAddedMutableState.emit(FeedAddedState.FeedAdded(source.title))
            } catch (e: CancellationException) {
                throw e
            } catch (e: WebsiteVerificationFailure) {
                if (e.reason == VerificationFailure.AccessDenied) {
                    feedAddedMutableState.emit(pending.challenge.copy(verificationTooEarly = true))
                    return@launch
                }
                coordinator.reportFailure(e.reason)
                feedAddedMutableState.emit(FeedAddedState.Error.GenericError(canForceAdd = false))
            } catch (_: Exception) {
                feedAddedMutableState.emit(FeedAddedState.Error.GenericError(canForceAdd = false))
            }
        }
    }

    fun cancelRecovery() {
        verificationTicket?.revoke()
        verificationTicket = null
        verificationRequiredMutableState.value = false
    }

    private fun clearPendingVerification() {
        pendingVerification = null
        cancelRecovery()
    }

    private data class PendingVerification(
        val subscriptionUrl: String,
        val verificationUrl: String,
        val challenge: FeedAddedState.Error.FetchFailed,
    )
}
