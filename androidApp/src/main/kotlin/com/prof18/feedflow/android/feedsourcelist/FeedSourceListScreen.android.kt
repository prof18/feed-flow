package com.prof18.feedflow.android.feedsourcelist

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.prof18.feedflow.android.BrowserManager
import com.prof18.feedflow.android.categoryselection.EditCategorySheet
import com.prof18.feedflow.android.ui.home.components.LoadingOperationDialog
import com.prof18.feedflow.android.ui.utils.LocalFeedFlowStrings
import com.prof18.feedflow.core.model.FeedOperation
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.shared.presentation.ChangeFeedCategoryViewModel
import com.prof18.feedflow.shared.presentation.FeedSourceListViewModel
import com.prof18.feedflow.shared.presentation.model.UIErrorState
import com.prof18.feedflow.shared.presentation.model.databaseErrorMessage
import com.prof18.feedflow.shared.presentation.model.syncErrorMessage
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun FeedSourceListScreen(
    onAddFeedClick: () -> Unit,
    onEditFeedClick: (feedSource: FeedSource) -> Unit,
    navigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel = koinViewModel<FeedSourceListViewModel>()
    val feedSources by viewModel.feedSourcesState.collectAsStateWithLifecycle()
    val feedOperation by viewModel.feedOperationState.collectAsStateWithLifecycle()

    val strings = LocalFeedFlowStrings.current
    val snackbarHostState = remember { SnackbarHostState() }
    val browserManager = koinInject<BrowserManager>()
    val context = LocalContext.current
    DisposableEffect(viewModel) { onDispose { viewModel.cancelRecovery() } }

    val changeFeedCategoryViewModel: ChangeFeedCategoryViewModel = koinInject()
    val categoriesState by changeFeedCategoryViewModel.categoriesState.collectAsStateWithLifecycle()
    var showChangeCategorySheet by rememberSaveable { mutableStateOf(false) }
    val changeCategorySheetState = rememberModalBottomSheetState()

    LaunchedEffect(Unit) {
        changeFeedCategoryViewModel.categoryChangedState.collect {
            showChangeCategorySheet = false
        }
    }

    if (feedOperation != FeedOperation.None) {
        LoadingOperationDialog(feedOperation)
    }

    LaunchedEffect(Unit) {
        viewModel.errorState.collect { errorState ->
            when (errorState) {
                is UIErrorState.DatabaseError -> {
                    snackbarHostState.showSnackbar(
                        strings.databaseErrorMessage(errorState.errorCode),
                        duration = SnackbarDuration.Short,
                    )
                }

                is UIErrorState.SyncError -> {
                    snackbarHostState.showSnackbar(
                        strings.syncErrorMessage(errorState.errorCode),
                        duration = SnackbarDuration.Short,
                    )
                }

                is UIErrorState.DeleteFeedSourceError -> {
                    snackbarHostState.showSnackbar(
                        strings.deleteFeedSourceError,
                        duration = SnackbarDuration.Short,
                    )
                }

                is UIErrorState.Offline -> {
                    snackbarHostState.showSnackbar(
                        strings.offlineRefreshMessage,
                        duration = SnackbarDuration.Short,
                    )
                }
            }
        }
    }

    FeedSourceListContent(
        modifier = modifier,
        feedSourceListState = feedSources,
        onAddFeedClick = onAddFeedClick,
        onDeleteFeedClick = { feedSource ->
            viewModel.deleteFeedSource(feedSource)
        },
        onExpandClicked = { categoryId ->
            viewModel.expandCategory(categoryId)
        },
        navigateBack = navigateBack,
        onRenameFeedSourceClick = { feedSource, newName ->
            viewModel.updateFeedName(feedSource, newName)
        },
        onEditFeedSourceClick = onEditFeedClick,
        onPinFeedClick = { feedSource ->
            viewModel.toggleFeedPin(feedSource)
        },
        onChangeFeedCategoryClick = { feedSource ->
            changeFeedCategoryViewModel.loadFeedSource(feedSource)
            showChangeCategorySheet = true
        },
        snackbarHost = {
            SnackbarHost(snackbarHostState)
        },
        onOpenWebsite = { url -> browserManager.openUrlWithFavoriteBrowser(url, context) },
        categoryActions = remember(viewModel) {
            FeedSourceListCategoryActions(
                onRenameCategory = viewModel::updateCategoryName,
                validateCategoryName = viewModel::validateCategoryName,
                onDeleteCategory = viewModel::deleteCategory,
                onDeleteAllFeeds = viewModel::deleteAllFeedsInCategory,
            )
        },
        onReorderCategories = { categories ->
            viewModel.reorderCategories(categories)
        },
        onReorderFeedSources = { feedSources ->
            viewModel.reorderFeedSources(feedSources)
        },
    )

    if (showChangeCategorySheet) {
        EditCategorySheet(
            sheetState = changeCategorySheetState,
            categoryState = categoriesState,
            onCategorySelected = { categoryId ->
                changeFeedCategoryViewModel.onCategorySelected(categoryId)
            },
            onAddCategory = { categoryName ->
                changeFeedCategoryViewModel.addNewCategory(categoryName)
            },
            onDeleteCategory = { categoryId ->
                changeFeedCategoryViewModel.deleteCategory(categoryId.value)
            },
            onEditCategory = { categoryId, newName ->
                changeFeedCategoryViewModel.editCategory(categoryId, newName)
            },
            validateCategoryName = changeFeedCategoryViewModel::validateCategoryName,
            onDismiss = {
                changeFeedCategoryViewModel.saveCategory()
            },
        )
    }
}
