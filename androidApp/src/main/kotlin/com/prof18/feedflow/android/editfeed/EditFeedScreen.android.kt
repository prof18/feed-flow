package com.prof18.feedflow.android.editfeed

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.BrowserManager
import com.prof18.feedflow.android.categoryselection.EditCategorySheet
import com.prof18.feedflow.android.feed.ArticleOpenModeSelector
import com.prof18.feedflow.android.feedverification.WebsiteVerificationExplanationDialog
import com.prof18.feedflow.android.feedverification.message
import com.prof18.feedflow.android.notifications.BackgroundRefreshTurnedOnSnackbar
import com.prof18.feedflow.android.notifications.rememberNotificationPermission
import com.prof18.feedflow.android.ui.feed.FeedFormE2eIds
import com.prof18.feedflow.android.ui.feed.editfeed.EditFeedContent
import com.prof18.feedflow.android.ui.preview.PreviewPhone
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.ArticleOpenMode
import com.prof18.feedflow.core.model.FeedSourceSettings
import com.prof18.feedflow.core.utils.BrowserIds
import com.prof18.feedflow.i18n.FeedFlowStrings
import com.prof18.feedflow.shared.domain.model.FeedEditedState
import com.prof18.feedflow.shared.presentation.EditFeedViewModel
import com.prof18.feedflow.shared.presentation.preview.categoriesExpandedState
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

@Composable
internal fun EditScreen(
    viewModel: EditFeedViewModel,
    modifier: Modifier = Modifier,
    navigateBack: () -> Unit,
) {
    val feedUrl by viewModel.feedUrlState.collectAsStateWithLifecycle()
    var verificationDialogUrl by remember { mutableStateOf<String?>(null) }
    var verificationTooEarly by remember { mutableStateOf(false) }
    DisposableEffect(viewModel) { onDispose { viewModel.cancelRecovery() } }
    val feedName by viewModel.feedNameState.collectAsStateWithLifecycle()
    val savedFeedName by viewModel.savedFeedTitleState.collectAsStateWithLifecycle()
    val feedSourceSettings by viewModel.feedSourceSettingsState.collectAsStateWithLifecycle()
    val youTubeOptions by viewModel.youTubeOptionsState.collectAsStateWithLifecycle()
    var showLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val strings = LocalFeedFlowStrings.current

    val articleBrowserName = articleBrowserName(strings)

    val notificationPermission = rememberNotificationPermission()
    val isMarkReadWhenScrollingEnabled by viewModel.markReadWhenScrollingEnabledState.collectAsStateWithLifecycle()

    val latestNavigateBack by rememberUpdatedState(navigateBack)

    val snackbarHostState = remember { SnackbarHostState() }
    BackgroundRefreshTurnedOnSnackbar(viewModel.backgroundRefreshTurnedOn, snackbarHostState)

    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCategorySheet by rememberSaveable { mutableStateOf(false) }
    val hasUnsavedChanges by viewModel.hasUnsavedChangesState.collectAsStateWithLifecycle()
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = hasUnsavedChanges) { showDiscardDialog = true }

    LaunchedEffect(Unit) {
        viewModel.feedEditedState.collect { feedAddedState ->
            when (feedAddedState) {
                is FeedEditedState.Error -> {
                    showLoading = false
                    val fetchFailure = feedAddedState as? FeedEditedState.Error.FetchFailed
                    val challengeUrl = fetchFailure?.verificationUrl
                    if (challengeUrl != null && viewModel.verificationAvailable) {
                        verificationDialogUrl = challengeUrl
                        verificationTooEarly = fetchFailure.verificationTooEarly
                        showError = false
                        errorMessage = ""
                    } else {
                        verificationDialogUrl = null
                        showError = true
                        errorMessage = feedAddedState.toMessage(strings)
                    }
                }

                is FeedEditedState.FeedEdited -> {
                    showLoading = false
                    verificationDialogUrl = null
                    val message = if (feedAddedState.shortsFilterFallback) {
                        strings.hideYoutubeShortsEditFallback
                    } else {
                        strings.feedEditedMessage(feedAddedState.feedName)
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT)
                        .show()
                    latestNavigateBack()
                }

                FeedEditedState.Idle -> {
                    showLoading = false
                    showError = false
                    errorMessage = ""
                    verificationDialogUrl = null
                }

                FeedEditedState.Loading -> {
                    showLoading = true
                    verificationDialogUrl = null
                }
            }
        }
    }

    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.feedDeletedState.collect {
            showDeleteDialog = false
            latestNavigateBack()
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(LocalFeedFlowStrings.current.openFeedSettings)
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (hasUnsavedChanges) showDiscardDialog = true else navigateBack()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                        )
                    }
                },
                actions = {
                    SaveButton(
                        canSave = hasUnsavedChanges && feedUrl.isNotBlank() && feedName.isNotBlank(),
                        isSaving = showLoading,
                        onClick = { viewModel.editFeed() },
                    )
                },
            )
        },
    ) { innerPadding ->
        EditFeedContent(
            feedUrl = feedUrl,
            feedName = feedName,
            savedFeedName = savedFeedName,
            showError = showError,
            errorMessage = errorMessage,
            showLoading = showLoading,
            categoriesState = categoriesState,
            canEditUrl = viewModel.canEditUrl(),
            feedSourceSettings = feedSourceSettings,
            onFeedUrlUpdated = { url ->
                verificationDialogUrl = null
                viewModel.updateFeedUrlTextFieldValue(url)
            },
            onFeedNameUpdated = { name ->
                viewModel.updateFeedNameTextFieldValue(name)
            },
            articleOpenModeSelector = { selectorModifier ->
                ArticleOpenModeSelector(
                    modifier = selectorModifier,
                    currentMode = feedSourceSettings.articleOpenMode,
                    onModeSelected = { articleOpenMode ->
                        viewModel.updateArticleOpenMode(articleOpenMode)
                    },
                    articleBrowserName = articleBrowserName,
                    allowDefault = true,
                )
            },
            onHiddenToggled = { hidden ->
                viewModel.updateIsHiddenFromTimeline(hidden)
            },
            onHideImagesToggled = { hideImages ->
                viewModel.updateIsHideImagesEnabled(hideImages)
            },
            onKeepUnreadOnScrollToggled = { keepUnread ->
                viewModel.updateIsKeepUnreadOnScrollEnabled(keepUnread)
            },
            isMarkReadWhenScrollingEnabled = isMarkReadWhenScrollingEnabled,
            onPinnedToggled = { pinned ->
                viewModel.updateIsPinned(pinned)
            },
            notificationPermissionMissing = !notificationPermission.isGranted,
            youTubeOptions = youTubeOptions,
            onHideShortsToggled = viewModel::updateHideShortsStatus,
            onNotificationToggleChanged = { isNotificationEnabled ->
                viewModel.updateIsNotificationEnabled(isNotificationEnabled)
                notificationPermission.requestIfTurnedOn(isNotificationEnabled)
            },
            onCategorySelectorClick = {
                showCategorySheet = true
            },
            showDeleteDialog = showDeleteDialog,
            onShowDeleteDialog = { showDeleteDialog = true },
            onDismissDeleteDialog = { showDeleteDialog = false },
            onConfirmDelete = { viewModel.deleteFeed() },
            contentPadding = innerPadding,
        )
    }

    if (showDiscardDialog) {
        DiscardChangesDialog(
            onKeepEditing = { showDiscardDialog = false },
            onDiscard = {
                showDiscardDialog = false
                navigateBack()
            },
        )
    }

    verificationDialogUrl?.let { websiteUrl ->
        WebsiteVerificationExplanationDialog(
            websiteUrl = websiteUrl,
            onDismiss = { verificationDialogUrl = null },
            onConfirm = {
                verificationDialogUrl = null
                viewModel.verifyWebsite()
            },
            hint = strings.feedVerificationTooEarly.takeIf { verificationTooEarly },
        )
    }

    if (showCategorySheet) {
        EditCategorySheet(
            sheetState = sheetState,
            categoryState = categoriesState,
            onCategorySelected = { categoryId ->
                viewModel.onCategorySelected(categoryId)
            },
            onAddCategory = { categoryName ->
                viewModel.addNewCategory(categoryName)
            },
            onDeleteCategory = { categoryId ->
                viewModel.deleteCategory(categoryId.value)
            },
            onEditCategory = { categoryId, newName ->
                viewModel.editCategory(categoryId, newName)
            },
            validateCategoryName = viewModel::validateCategoryName,
            onDismiss = {
                scope.launch { sheetState.hide() }.invokeOnCompletion {
                    if (!sheetState.isVisible) {
                        showCategorySheet = false
                    }
                }
            },
        )
    }
}

@PreviewPhone
@Composable
private fun EditScreenPreview() {
    FeedFlowTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(LocalFeedFlowStrings.current.openFeedSettings)
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {},
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null,
                            )
                        }
                    },
                )
            },
        ) { innerPadding ->
            EditFeedContent(
                feedUrl = "https://www.ablog.com/feed",
                feedName = "Feed Name",
                savedFeedName = "Feed Name",
                showError = false,
                showLoading = false,
                errorMessage = "",
                canEditUrl = true,
                categoriesState = categoriesExpandedState,
                feedSourceSettings = FeedSourceSettings(),
                onFeedUrlUpdated = {},
                onFeedNameUpdated = {},
                articleOpenModeSelector = { selectorModifier ->
                    ArticleOpenModeSelector(
                        modifier = selectorModifier,
                        currentMode = ArticleOpenMode.DEFAULT,
                        onModeSelected = {},
                        articleBrowserName = "Chrome",
                        allowDefault = true,
                    )
                },
                onHiddenToggled = {},
                onHideImagesToggled = {},
                onKeepUnreadOnScrollToggled = {},
                isMarkReadWhenScrollingEnabled = true,
                onPinnedToggled = {},
                onNotificationToggleChanged = {},
                onCategorySelectorClick = {},
                showDeleteDialog = true,
                onShowDeleteDialog = {},
                onDismissDeleteDialog = {},
                onConfirmDelete = {},
                contentPadding = innerPadding,
            )
        }
    }
}

// The per-feed "Browser" option opens the browser chosen in the global setting.
@Composable
private fun articleBrowserName(strings: FeedFlowStrings): String {
    val browserManager = koinInject<BrowserManager>()
    val browserListState by browserManager.browserListState.collectAsStateWithLifecycle()
    val articleBrowserId = browserManager.articleBrowserId()
    return if (articleBrowserId == BrowserIds.IN_APP_BROWSER) {
        strings.inAppBrowser
    } else {
        browserListState.firstOrNull { it.id == articleBrowserId }?.name ?: strings.defaultBrowser
    }
}

@Composable
private fun DiscardChangesDialog(
    onKeepEditing: () -> Unit,
    onDiscard: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onKeepEditing,
        title = { Text(LocalFeedFlowStrings.current.discardChangesDialogTitle) },
        text = { Text(LocalFeedFlowStrings.current.discardChangesDialogMessage) },
        confirmButton = {
            TextButton(onClick = onDiscard) {
                Text(LocalFeedFlowStrings.current.discardChangesConfirmButton)
            }
        },
        dismissButton = {
            TextButton(onClick = onKeepEditing) {
                Text(LocalFeedFlowStrings.current.keepEditingButton)
            }
        },
    )
}

@Composable
private fun SaveButton(canSave: Boolean, isSaving: Boolean, onClick: () -> Unit) {
    TextButton(
        modifier = Modifier.testTag(FeedFormE2eIds.SAVE_BUTTON),
        enabled = canSave && !isSaving,
        onClick = onClick,
    ) {
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(ButtonDefaults.IconSize),
            )
        } else {
            Text(LocalFeedFlowStrings.current.actionSave)
        }
    }
}

private fun FeedEditedState.Error.toMessage(strings: FeedFlowStrings): String = when (this) {
    FeedEditedState.Error.InvalidUrl -> strings.invalidRssUrl
    FeedEditedState.Error.InvalidTitleLink -> strings.missingTitleAndLink
    FeedEditedState.Error.GenericError -> strings.editFeedGenericError
    is FeedEditedState.Error.VerificationFailed -> reason.message(strings)
    is FeedEditedState.Error.FeedAlreadyExists -> strings.feedAlreadyExistsMessage(feedName)
    is FeedEditedState.Error.FetchFailed -> if (verificationUrl != null) {
        strings.feedVerificationUnsupported
    } else {
        strings.feedFetchRefusedError
    }
}
