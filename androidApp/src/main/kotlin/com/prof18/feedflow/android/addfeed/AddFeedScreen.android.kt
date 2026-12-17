package com.prof18.feedflow.android.addfeed

import android.widget.Toast
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.categoryselection.EditCategorySheet
import com.prof18.feedflow.android.feedverification.WebsiteVerificationExplanationDialog
import com.prof18.feedflow.android.notifications.BackgroundRefreshTurnedOnSnackbar
import com.prof18.feedflow.android.notifications.rememberNotificationPermission
import com.prof18.feedflow.android.ui.feed.addfeed.AddFeedContent
import com.prof18.feedflow.android.ui.preview.PreviewPhone
import com.prof18.feedflow.android.ui.theme.FeedFlowTheme
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.i18n.FeedFlowStrings
import com.prof18.feedflow.shared.domain.model.FeedAddedState
import com.prof18.feedflow.shared.presentation.AddFeedViewModel
import com.prof18.feedflow.shared.presentation.preview.categoriesExpandedState
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun AddFeedScreen(
    navigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialUrl: String? = null,
) {
    val viewModel = koinViewModel<AddFeedViewModel>()
    var feedUrl by remember(initialUrl) { mutableStateOf(initialUrl.orEmpty()) }
    var showError by remember { mutableStateOf(false) }
    val showLoading by viewModel.isAddingFeedState.collectAsStateWithLifecycle()
    var errorMessage by remember { mutableStateOf("") }
    var canForceAdd by remember { mutableStateOf(false) }
    var verificationDialogUrl by remember { mutableStateOf<String?>(null) }
    var verificationTooEarly by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val strings = LocalFeedFlowStrings.current

    val isNotificationEnabled by viewModel.isNotificationEnabledState.collectAsStateWithLifecycle()
    val notificationPermission = rememberNotificationPermission()
    val youTubeOptions by viewModel.youTubeOptionsState.collectAsStateWithLifecycle()
    DisposableEffect(viewModel) { onDispose { viewModel.cancelRecovery() } }

    val snackbarHostState = remember { SnackbarHostState() }
    BackgroundRefreshTurnedOnSnackbar(viewModel.backgroundRefreshTurnedOn, snackbarHostState)

    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCategorySheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.updateFeedUrlTextFieldValue(feedUrl)
        viewModel.feedAddedState.collect { feedAddedState ->
            when (feedAddedState) {
                is FeedAddedState.Error -> {
                    canForceAdd = feedAddedState.canForceAdd
                    val fetchFailure = feedAddedState as? FeedAddedState.Error.FetchFailed
                    val challengeUrl = fetchFailure?.verificationUrl
                    if (challengeUrl != null && viewModel.verificationAvailable) {
                        verificationDialogUrl = challengeUrl
                        verificationTooEarly = fetchFailure.verificationTooEarly
                        showError = false
                        errorMessage = ""
                        canForceAdd = false
                    } else {
                        verificationDialogUrl = null
                        showError = true
                        errorMessage = feedAddedState.message(strings)
                    }
                }

                is FeedAddedState.FeedAdded, is FeedAddedState.FeedAlreadyExists -> {
                    feedUrl = ""
                    showError = false
                    errorMessage = ""
                    canForceAdd = false
                    verificationDialogUrl = null
                    val addedState = feedAddedState as? FeedAddedState.FeedAdded
                    val feedName = addedState?.feedName
                    val message = if (feedAddedState is FeedAddedState.FeedAlreadyExists) {
                        strings.feedAlreadyExistsMessage(feedAddedState.feedName)
                    } else if (addedState?.shortsFilterFallback == true) {
                        strings.hideYoutubeShortsFallback
                    } else if (feedName != null) {
                        strings.feedAddedMessage(feedName)
                    } else {
                        strings.feedAddedMessageWithoutName
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT)
                        .show()
                }

                FeedAddedState.FeedNotAdded -> {
                    showError = false
                    errorMessage = ""
                    canForceAdd = false
                    verificationDialogUrl = null
                }

                FeedAddedState.Loading -> verificationDialogUrl = null
            }
        }
    }

    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()

    AddFeedContent(
        modifier = modifier,
        feedUrl = feedUrl,
        showError = showError,
        errorMessage = errorMessage,
        showLoading = showLoading,
        categoriesState = categoriesState,
        onFeedUrlUpdated = { url ->
            feedUrl = url
            verificationDialogUrl = null
            viewModel.updateFeedUrlTextFieldValue(url)
        },
        addFeed = {
            viewModel.addFeed()
        },
        onCategorySelectorClick = {
            showCategorySheet = true
        },
        isNotificationEnabled = isNotificationEnabled,
        notificationPermissionMissing = !notificationPermission.isGranted,
        onNotificationToggleChanged = { enabled ->
            viewModel.updateNotificationStatus(enabled)
            notificationPermission.requestIfTurnedOn(enabled)
        },
        youTubeOptions = youTubeOptions,
        onHideShortsToggleChanged = viewModel::updateHideShortsStatus,
        canForceAdd = canForceAdd,
        onForceAddFeed = {
            viewModel.forceAddFeed()
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topAppBar = {
            TopAppBar(
                title = {
                    Text(LocalFeedFlowStrings.current.addFeed)
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            navigateBack()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    )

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

private fun FeedAddedState.Error.message(strings: FeedFlowStrings): String = when (this) {
    is FeedAddedState.Error.InvalidUrl -> strings.invalidRssUrlWithRetryHint
    is FeedAddedState.Error.InvalidTitleLink -> strings.missingTitleAndLink
    is FeedAddedState.Error.GenericError -> strings.addFeedGenericError
    is FeedAddedState.Error.FetchFailed -> if (verificationUrl != null) {
        strings.feedVerificationUnsupported
    } else {
        strings.feedFetchRefusedError
    }
}

@PreviewPhone
@Composable
private fun AddScreenContentPreview() {
    FeedFlowTheme {
        AddFeedContent(
            feedUrl = "https://www.ablog.com/feed",
            showError = false,
            showLoading = false,
            errorMessage = "",
            categoriesState = categoriesExpandedState,
            onFeedUrlUpdated = {},
            addFeed = { },
            onCategorySelectorClick = {},
            isNotificationEnabled = false,
            onNotificationToggleChanged = {},
            canForceAdd = false,
            onForceAddFeed = {},
            topAppBar = {
                TopAppBar(
                    title = {
                        Text(LocalFeedFlowStrings.current.addFeed)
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
        )
    }
}
