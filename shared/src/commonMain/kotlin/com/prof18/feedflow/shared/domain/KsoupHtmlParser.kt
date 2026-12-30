package com.prof18.feedflow.shared.domain

import co.touchlab.kermit.Logger
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.prof18.feedflow.core.domain.HtmlParser
import com.prof18.feedflow.core.domain.ParsedFeedContent

internal class KsoupHtmlParser(
    private val logger: Logger,
) : HtmlParser {
    override fun getTextFromHTML(html: String): String? {
        return try {
            val doc = parseDocumentForText(html = html, baseUrl = "")
            doc.removeUrlOnlyLinks()
            doc.text()
        } catch (e: Throwable) {
            logger.d(e) { "Unable to get text from HTML, skipping" }
            null
        }
    }

    override fun getFaviconUrl(html: String): String? {
        val doc = Ksoup.parse(html, "")

        val faviconLink = doc.select("link[rel~=(?i)^(shortcut|icon)$][href]").firstOrNull()

        return faviconLink?.attr("href")
    }

    override fun getRssUrl(html: String): String? {
        val doc = Ksoup.parse(html, "")
        return FEED_LINK_QUERIES.firstNotNullOfOrNull { query -> doc.select(query).firstOrNull()?.attr("href") }
    }

    override fun getRssUrls(html: String, pageUrl: String): List<String> {
        val doc = Ksoup.parse(html, pageUrl)
        // An empty href resolves to the page itself, so drop it before resolving
        return FEED_LINK_QUERIES.flatMap { query -> doc.select(query).filter { it.attr("href").isNotBlank() } }
            .map { it.absUrl("href") }
            .filter { it.isNotBlank() }
            .distinct()
    }

    override fun getCanonicalUrl(html: String): String? {
        return Ksoup.parse(html, "")
            .select("link[rel=canonical][href]")
            .firstOrNull()
            ?.attr("href")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    override fun parseFeedContent(html: String, baseUrl: String?): ParsedFeedContent {
        return try {
            val doc = parseDocumentForText(html = html, baseUrl = baseUrl.orEmpty())
            val commentsUrl = doc.select("a")
                .firstOrNull { it.text().trim().equals("comments", ignoreCase = true) }
                ?.absUrl("href")
                ?.takeIf { it.startsWith("http") }
            doc.removeUrlOnlyLinks()
            ParsedFeedContent(
                text = doc.text(),
                commentsUrl = commentsUrl,
            )
        } catch (e: Throwable) {
            logger.d(e) { "Unable to parse feed content, skipping" }
            ParsedFeedContent(text = null, commentsUrl = null)
        }
    }

    private fun parseDocumentForText(html: String, baseUrl: String): Document {
        val doc = Ksoup.parse(html, baseUrl)
        // Some feeds (e.g. Corriere della Sera) double-escape HTML inside CDATA/content
        // (`&lt;b&gt;`, `&amp;nbsp;`). The first pass decodes those entities into literal markup;
        // re-parse only when that text contains recognizable HTML so `<T>` or `2 < 3` stay intact.
        if (html.containsEscapedHtmlIndicator()) {
            val firstPass = doc.text()
            if (firstPass.containsRecognizableHtml()) {
                return Ksoup.parse(firstPass, baseUrl)
            }
        }
        return doc
    }

    private fun String.containsEscapedHtmlIndicator(): Boolean =
        contains("&lt;", ignoreCase = true) ||
            contains("&amp;", ignoreCase = true) ||
            contains("&#")

    private fun String.containsRecognizableHtml(): Boolean =
        HTML_TAG_REGEX.containsMatchIn(this) || HTML_ENTITY_REGEX.containsMatchIn(this)

    private fun Element.removeUrlOnlyLinks() {
        select("a").forEach { link ->
            val linkText = link.text().trim()
            if (linkText.isNotEmpty() && BARE_URL_REGEX.matches(linkText)) {
                link.remove()
            }
        }
    }

    private companion object {
        val FEED_LINK_QUERIES = listOf(
            "link[type='application/rss+xml']",
            "link[type='application/atom+xml']",
            "link[type='application/json']",
            "link[type='application/feed+json']",
        )
        val HTML_TAG_REGEX = Regex(
            pattern = "</?(?:a|b|br|i|u|p|em|strong|span|div|img|ul|ol|li|h[1-6]|" +
                "blockquote|table|tr|td|th|pre|code)\\b[^>]*>",
            option = RegexOption.IGNORE_CASE,
        )
        val HTML_ENTITY_REGEX = Regex(
            pattern = "&(?:nbsp|amp|lt|gt|quot|apos|hellip|mdash|ndash|laquo|raquo|#[0-9]+|#x[0-9a-fA-F]+);",
            option = RegexOption.IGNORE_CASE,
        )
        val BARE_URL_REGEX = Regex(
            pattern = "^(?:https?://|www\\.)\\S+$",
            option = RegexOption.IGNORE_CASE,
        )
    }
}
