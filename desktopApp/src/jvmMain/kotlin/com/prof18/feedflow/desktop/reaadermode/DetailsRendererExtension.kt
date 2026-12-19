@file:OptIn(org.jetbrains.jewel.foundation.ExperimentalJewelApi::class)

package com.prof18.feedflow.desktop.reaadermode

import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.prof18.feedflow.desktop.ui.ConditionalAnimatedVisibility
import com.prof18.feedflow.desktop.ui.LocalFeedFlowStrings
import com.prof18.feedflow.desktop.ui.components.DesktopDesignTokens
import com.prof18.feedflow.desktop.ui.components.onPointerPress
import com.prof18.feedflow.desktop.ui.conditionalAnimateFloatAsState
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.markdown.MarkdownBlock
import org.jetbrains.jewel.markdown.extensions.MarkdownBlockRendererExtension
import org.jetbrains.jewel.markdown.extensions.MarkdownRendererExtension
import org.jetbrains.jewel.markdown.rendering.InlineMarkdownRenderer
import org.jetbrains.jewel.markdown.rendering.MarkdownBlockRenderer
import org.jetbrains.jewel.ui.component.Icon
import org.jetbrains.jewel.ui.component.Text

internal object DetailsRendererExtension : MarkdownRendererExtension {
    override val blockRenderer: MarkdownBlockRendererExtension =
        object : MarkdownBlockRendererExtension {
            override fun canRender(block: MarkdownBlock.CustomBlock): Boolean = block is DetailsBlock

            @Composable
            override fun RenderCustomBlock(
                block: MarkdownBlock.CustomBlock,
                blockRenderer: MarkdownBlockRenderer,
                inlineRenderer: InlineMarkdownRenderer,
                enabled: Boolean,
                modifier: Modifier,
                onUrlClick: (String) -> Unit,
            ) {
                Details(block as DetailsBlock, blockRenderer, enabled, onUrlClick, modifier)
            }
        }
}

@Composable
private fun Details(
    block: DetailsBlock,
    blockRenderer: MarkdownBlockRenderer,
    enabled: Boolean,
    onUrlClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(block.initiallyOpen) }
    Column(modifier.fillMaxWidth()) {
        DetailsSummary(
            text = block.summary ?: LocalFeedFlowStrings.current.readerModeDetailsDefaultSummary,
            textStyle = blockRenderer.rootStyling.paragraph.inlinesStyling.textStyle,
            open = open,
            onToggle = { open = !open },
        )
        ConditionalAnimatedVisibility(
            visible = open,
            enter = fadeIn() + expandVertically(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            blockRenderer.RenderBlocks(
                block.content,
                enabled,
                onUrlClick,
                Modifier.padding(start = chevronSize + chevronGap, top = DesktopDesignTokens.spaceMedium),
            )
        }
    }
}

@Composable
private fun DetailsSummary(
    text: String,
    textStyle: TextStyle,
    open: Boolean,
    onToggle: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    // A click also focuses the summary; the focus ring is for keyboard navigation, so a pointer focus hides it.
    var focusedByPointer by remember { mutableStateOf(false) }
    val openRotation = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -90f else 90f
    val rotation by conditionalAnimateFloatAsState(targetValue = if (open) openRotation else 0f)
    val shape = RoundedCornerShape(DesktopDesignTokens.buttonCornerSize)
    val highlight = JewelTheme.globalColors.text.normal.copy(alpha = 0.05f)
    // Dragging over the summary would otherwise start a text selection instead of a click.
    DisableSelection {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(if (hovered) highlight else Color.Transparent)
                .border(
                    width = 2.dp,
                    color = if (focused && !focusedByPointer) {
                        JewelTheme.globalColors.outlines.focused
                    } else {
                        Color.Transparent
                    },
                    shape = shape,
                )
                .hoverable(interactionSource)
                .onPointerPress { focusedByPointer = true }
                .onFocusChanged { focusedByPointer = focusedByPointer && it.hasFocus }
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onToggle,
                )
                .semantics {
                    if (open) {
                        collapse {
                            onToggle()
                            true
                        }
                    } else {
                        expand {
                            onToggle()
                            true
                        }
                    }
                }
                .padding(vertical = DesktopDesignTokens.spaceSmall),
        ) {
            // Centred on the first line, so it stays next to the start of a summary that wraps.
            Box(
                modifier = Modifier.height(with(LocalDensity.current) { textStyle.lineHeight.toDp() }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = textStyle.color,
                    modifier = Modifier.size(chevronSize).rotate(rotation),
                )
            }
            Text(
                text = text,
                style = textStyle.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(start = chevronGap).weight(1f),
            )
        }
    }
}

private val chevronSize = 20.dp
private val chevronGap = 4.dp
