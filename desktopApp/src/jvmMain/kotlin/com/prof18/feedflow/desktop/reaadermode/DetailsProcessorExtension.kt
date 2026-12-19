@file:OptIn(org.jetbrains.jewel.foundation.ExperimentalJewelApi::class)

package com.prof18.feedflow.desktop.reaadermode

import org.commonmark.node.Block
import org.commonmark.node.CustomBlock
import org.commonmark.parser.Parser
import org.commonmark.parser.block.AbstractBlockParser
import org.commonmark.parser.block.BlockContinue
import org.commonmark.parser.block.BlockParserFactory
import org.commonmark.parser.block.BlockStart
import org.commonmark.parser.block.MatchedBlockParser
import org.commonmark.parser.block.ParserState
import org.jetbrains.jewel.markdown.MarkdownBlock
import org.jetbrains.jewel.markdown.extensions.MarkdownBlockProcessorExtension
import org.jetbrains.jewel.markdown.extensions.MarkdownProcessorExtension
import org.jetbrains.jewel.markdown.processing.MarkdownProcessor

/**
 * Reads the `<details>` blocks Klead writes: the opening, `<summary>` and closing tags each on a line of their
 * own, around a Markdown body. CommonMark alone treats the tags as loose HTML and always shows the body.
 */
internal object DetailsProcessorExtension : MarkdownProcessorExtension {
    override val parserExtension: Parser.ParserExtension =
        Parser.ParserExtension { it.customBlockParserFactory(DetailsBlockParserFactory) }

    override val blockProcessorExtension: MarkdownBlockProcessorExtension =
        object : MarkdownBlockProcessorExtension {
            override fun canProcess(block: CustomBlock): Boolean = block is DetailsNode

            override fun processMarkdownBlock(
                block: CustomBlock,
                processor: MarkdownProcessor,
            ): MarkdownBlock.CustomBlock {
                val node = block as DetailsNode
                return DetailsBlock(
                    summary = node.summary,
                    initiallyOpen = node.open,
                    content = processor.processChildren(node),
                )
            }
        }
}

private object DetailsBlockParserFactory : BlockParserFactory {
    override fun tryStart(state: ParserState, matchedBlockParser: MatchedBlockParser): BlockStart? {
        val open = when (state.remainingLine()) {
            DETAILS_OPENER -> false
            DETAILS_OPENER_EXPANDED -> true
            else -> return BlockStart.none()
        }
        return BlockStart.of(DetailsBlockParser(DetailsNode(open))).atIndex(state.line.content.length)
    }
}

private class DetailsBlockParser(private val node: DetailsNode) : AbstractBlockParser() {
    private var isFirstLine = true
    private var nestedDetails = 0

    // The parent block sees every line first, so it has to skip closing tags that a code sample only quotes.
    private var fenceLength = 0

    override fun getBlock(): Block = node

    override fun isContainer(): Boolean = true

    override fun canContain(childBlock: Block): Boolean = true

    override fun tryContinue(parserState: ParserState): BlockContinue {
        val line = parserState.remainingLine()
        val hasSummary = isFirstLine && line.startsWith(SUMMARY_OPENER) && line.endsWith(SUMMARY_CLOSER)
        isFirstLine = false
        if (hasSummary) {
            node.summary = line.removeSurrounding(SUMMARY_OPENER, SUMMARY_CLOSER).unescapeHtml()
            return BlockContinue.atIndex(parserState.line.content.length)
        }
        val wasInFence = fenceLength > 0
        updateFence(line)
        if (wasInFence || fenceLength > 0) return BlockContinue.atIndex(parserState.index)
        when (line) {
            DETAILS_OPENER, DETAILS_OPENER_EXPANDED -> nestedDetails++
            DETAILS_CLOSER -> if (nestedDetails == 0) return BlockContinue.finished() else nestedDetails--
        }
        return BlockContinue.atIndex(parserState.index)
    }

    private fun updateFence(line: String) {
        val backticks = line.takeWhile { it == '`' }.length
        if (fenceLength == 0) {
            if (backticks >= MIN_FENCE_LENGTH && '`' !in line.drop(backticks)) fenceLength = backticks
        } else if (backticks >= fenceLength && line.drop(backticks).isBlank()) {
            fenceLength = 0
        }
    }
}

private class DetailsNode(val open: Boolean) : CustomBlock() {
    var summary: String? = null
}

internal data class DetailsBlock(
    val summary: String?,
    val initiallyOpen: Boolean,
    val content: List<MarkdownBlock>,
) : MarkdownBlock.CustomBlock

private fun ParserState.remainingLine(): String = line.content.substring(index)

private fun String.unescapeHtml(): String = replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")

private const val DETAILS_OPENER = "<details>"
private const val DETAILS_OPENER_EXPANDED = "<details open>"
private const val DETAILS_CLOSER = "</details>"
private const val MIN_FENCE_LENGTH = 3
private const val SUMMARY_OPENER = "<summary>"
private const val SUMMARY_CLOSER = "</summary>"
