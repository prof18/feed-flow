package com.prof18.feedflow.desktop.home.drawer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.core.model.CategoryId
import com.prof18.feedflow.core.model.CategoryName
import com.prof18.feedflow.core.model.CategoryNameValidationResult
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.canonical
import com.prof18.feedflow.core.model.canonicalCategoryName
import com.prof18.feedflow.desktop.feedforms.CategoryNameDialog
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.DesktopChoiceList
import com.prof18.feedflow.desktop.ui.components.DesktopDesignTokens
import com.prof18.feedflow.desktop.ui.components.Dialog
import com.prof18.feedflow.desktop.ui.components.DialogActionButtons
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.OutlinedButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun DesktopFeedMoveDialog(
    categories: ImmutableList<FeedSourceCategory>,
    feedSources: ImmutableList<FeedSource>,
    onMove: (List<FeedSource>, FeedSourceCategory?) -> Unit,
    onCreateCategory: (CategoryName) -> Unit,
    validateCategoryName: (CategoryId?, CategoryName) -> CategoryNameValidationResult,
    onDismiss: () -> Unit,
) {
    val strings = LocalFeedFlowStrings.current
    var selectedId by remember { mutableStateOf(currentDestination(feedSources, categories)) }
    var showNewCategory by remember { mutableStateOf(false) }
    var pendingCategoryName by remember { mutableStateOf<CategoryName?>(null) }

    // A category created from this dialog becomes the destination as soon as the drawer reports it.
    val createdCategory = pendingCategoryName?.let { name ->
        categories.firstOrNull { it.title.canonicalCategoryName() == name.canonical() }
    }
    SideEffect(createdCategory?.id) {
        createdCategory?.let { selectedId = it.id }
    }

    val selectedCategory = categories.firstOrNull { it.id == selectedId }
    val sourcesToMove = if (selectedId == null) {
        emptyList()
    } else {
        feedSources.filter { it.category?.id != selectedCategory?.id }
    }
    val title = feedSources.singleOrNull()?.let { strings.moveFeedNamedTitle(it.title) }
        ?: strings.moveFeedsCountTitle(feedSources.size)
    val choices = (
        listOf(DesktopDrawerUncategorizedSectionKey to strings.noCategory) +
            categories.map { it.id to it.title }
        ).toPersistentList()

    Dialog(
        title = title,
        onCloseRequest = onDismiss,
        size = MoveDialogSize,
        resizable = false,
    ) {
        val destinationFocus = remember { FocusRequester() }
        val actionHeight = with(LocalDensity.current) { JewelTheme.defaultTextStyle.lineHeight.toDp() } + 16.dp
        // Focusing the list selects its first row, so a mixed selection opens unfocused rather than on Uncategorized.
        val opensOnDestination = remember { selectedId != null }
        LaunchedEffect(Unit) { if (opensOnDestination) destinationFocus.requestFocus() }
        Column(
            Modifier.fillMaxSize().padding(DesktopDesignTokens.spacePanel),
            verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceSection),
        ) {
            Column(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceMedium),
            ) {
                DesktopChoiceList(
                    title = title,
                    choices = choices,
                    selected = selectedId,
                    onSelected = { id ->
                        pendingCategoryName = null
                        selectedId = id
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth().focusRequester(destinationFocus),
                )
                OutlinedButton(
                    onClick = { showNewCategory = true },
                    modifier = Modifier.heightIn(min = actionHeight),
                ) { Text(strings.desktopNewCategoryMenu) }
            }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceMedium, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(DesktopDesignTokens.spaceMedium),
            ) {
                DialogActionButtons(
                    cancel = {
                        OutlinedButton(onClick = onDismiss, modifier = Modifier.heightIn(min = actionHeight)) {
                            Text(strings.cancelButton)
                        }
                    },
                    primary = {
                        DefaultButton(
                            onClick = { onMove(sourcesToMove, selectedCategory) },
                            enabled = sourcesToMove.isNotEmpty(),
                            modifier = Modifier.heightIn(min = actionHeight),
                        ) { Text(strings.moveButton) }
                    },
                )
            }
        }
    }

    CategoryNameDialog(
        visible = showNewCategory,
        title = strings.desktopNewCategoryMenu.trimEnd('…', '.'),
        initialName = "",
        categoryId = null,
        validateCategoryName = validateCategoryName,
        onDismiss = { showNewCategory = false },
        onSave = { name ->
            onCreateCategory(name)
            pendingCategoryName = name
            showNewCategory = false
        },
    )
}

/**
 * The dialog opens on the category the whole selection already sits in, so confirming without a change moves
 * nothing. Feeds spread over different categories open with nothing picked, so Move waits for a choice.
 */
private fun currentDestination(
    feedSources: List<FeedSource>,
    categories: List<FeedSourceCategory>,
): String? {
    val shared = feedSources.map { it.category?.id }.distinct()
    if (shared.size != 1) return null
    val id = shared.single() ?: return DesktopDrawerUncategorizedSectionKey
    return id.takeIf { categoryId -> categories.any { it.id == categoryId } } ?: DesktopDrawerUncategorizedSectionKey
}

private val MoveDialogSize = DpSize(width = 400.dp, height = 420.dp)
