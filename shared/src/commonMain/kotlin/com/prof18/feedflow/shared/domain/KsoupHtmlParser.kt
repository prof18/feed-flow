package com.prof18.feedflow.shared.domain

import co.touchlab.kermit.Logger
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.prof18.feedflow.core.domain.HtmlParser
import com.prof18.feedflow.core.domain.ParsedFeedContent

internal class KsoupHtmlParser(
    private val logger: Logger,
) : HtmlParser {
    override fun getTextFromHTML(html: String): String? {
        return try {
            parseDocumentForText(html = html, baseUrl = "").text()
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
        // Some feeds (e.g. Corriere della Sera) double-escape their whole markup (`&lt;b&gt;`,
        // `&amp;nbsp;`), so the first pass turns it into literal tags. Re-parse only input with no real
        // markup whose decoded text holds closing tags, line breaks or entities, so `<T>`, `2 < 3` and
        // tag names mentioned as text (`the <img> tag`, or inside real markup) stay intact.
        if (doc.body().children().isEmpty() && html.containsEscapedHtmlIndicator()) {
            val firstPass = doc.text()
            if (firstPass.containsDecodedMarkup()) {
                return Ksoup.parse(firstPass, baseUrl)
            }
        }
        return doc
    }

    private fun String.containsEscapedHtmlIndicator(): Boolean =
        contains("&lt;", ignoreCase = true) ||
            contains("&amp;", ignoreCase = true) ||
            contains("&#")

    private fun String.containsDecodedMarkup(): Boolean =
        MARKUP_TAG_REGEX.containsMatchIn(this) || HTML_ENTITY_REGEX.containsMatchIn(this)

    private companion object {
        val FEED_LINK_QUERIES = listOf(
            "link[type='application/rss+xml']",
            "link[type='application/atom+xml']",
            "link[type='application/json']",
            "link[type='application/feed+json']",
        )
        val MARKUP_TAG_REGEX = Regex(
            pattern = "<br\\s*/?>|</(?:a|b|i|u|p|em|strong|span|div|ul|ol|li|h[1-6]|" +
                "blockquote|table|tr|td|th|pre|code)\\s*>",
            option = RegexOption.IGNORE_CASE,
        )
        val HTML_ENTITY_REGEX = Regex(
            pattern = "&(?:nbsp|amp|lt|gt|quot|apos|hellip|mdash|ndash|laquo|raquo|#[0-9]+|#x[0-9a-fA-F]+);",
            option = RegexOption.IGNORE_CASE,
        )
    }
}
