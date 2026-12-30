package com.prof18.feedflow.shared.domain.opml

import android.util.Xml
import com.prof18.feedflow.core.model.FeedSource
import com.prof18.feedflow.core.model.FeedSourceCategory
import com.prof18.feedflow.core.model.ParsedFeedSource
import com.prof18.feedflow.core.utils.DispatcherProvider
import com.prof18.feedflow.shared.attributeValue
import com.prof18.feedflow.shared.contains
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory
import org.xmlpull.v1.XmlSerializer
import java.io.Reader

internal class OpmlFeedHandlerAndroid(
    private val dispatcherProvider: DispatcherProvider,
) : OpmlFeedHandler {
    override suspend fun generateFeedSources(opmlInput: OpmlInput): List<ParsedFeedSource> =
        withContext(dispatcherProvider.default) {
            try {
                val feedSources = mutableListOf<ParsedFeedSource>()

                val factory = XmlPullParserFactory.newInstance()
                factory.isNamespaceAware = false

                val xmlPullParser = factory.newPullParser()

                // Read the full content first to sanitize
                val content = opmlInput.inputStreamProvider()?.bufferedReader()?.use { it.readText() }
                val cleanContent = content?.replace("\uFEFF", "")
                    ?.replace("&(?!(?:amp|lt|gt|apos|quot|#[0-9]+);)".toRegex(), "&amp;")
                    ?.trimStart()

                val reader: Reader = java.io.StringReader(cleanContent ?: "")

                xmlPullParser.setInput(reader)

                var eventType = xmlPullParser.eventType
                // One entry per open outline: the category its children belong to.
                val openCategories = ArrayDeque<String?>()

                while (eventType != XmlPullParser.END_DOCUMENT) {
                    when (eventType) {
                        XmlPullParser.START_TAG -> when {
                            xmlPullParser.contains(OpmlConstants.OUTLINE) -> {
                                val xmlUrl = xmlPullParser.attributeValue(OpmlConstants.XML_URL)
                                if (xmlUrl != null) {
                                    val categoryName = openCategories.lastOrNull()
                                    val builder = ParsedFeedSource.Builder().apply {
                                        title(xmlPullParser.attributeValue(OpmlConstants.TITLE))
                                        titleIfNull(xmlPullParser.attributeValue(OpmlConstants.TEXT))
                                        url(xmlPullParser.attributeValue(OpmlConstants.XML_URL))
                                        category(categoryName)
                                    }
                                    builder.build()?.let {
                                        feedSources.add(it)
                                    }
                                    openCategories.addLast(categoryName)
                                } else {
                                    openCategories.addLast(
                                        xmlPullParser.attributeValue(OpmlConstants.TITLE)
                                            ?: xmlPullParser.attributeValue(OpmlConstants.TEXT),
                                    )
                                }
                            }
                        }

                        XmlPullParser.END_TAG -> if (xmlPullParser.contains(OpmlConstants.OUTLINE)) {
                            openCategories.removeLastOrNull()
                        }
                    }
                    eventType = xmlPullParser.next()
                }

                return@withContext feedSources
            } catch (e: XmlPullParserException) {
                throw InvalidOpmlImportException("Failed to parse OPML file: ${e.message}", e)
            }
        }

    override suspend fun exportFeed(
        opmlOutput: OpmlOutput,
        feedSourcesByCategory: Map<FeedSourceCategory?, List<FeedSource>>,
    ): Unit =
        withContext(dispatcherProvider.default) {
            val outputStream = opmlOutput.outputStreamProvider()
            val serializer: XmlSerializer = Xml.newSerializer()

            serializer.setOutput(outputStream, "UTF-8")
            serializer.startDocument("UTF-8", true)
            serializer.setFeature("http://xmlpull.org/v1/doc/features.html#indent-output", true)

            serializer.startTag(null, "opml")
            serializer.attribute(null, "version", "1.0")

            serializer.startTag(null, "head")
            serializer.startTag(null, "title")
            serializer.text("Subscriptions from FeedFlow")
            serializer.endTag(null, "title")
            serializer.endTag(null, "head")

            serializer.startTag(null, "body")

            for ((category, feedSources) in feedSourcesByCategory) {
                if (category != null) {
                    serializer.startTag(null, OpmlConstants.OUTLINE)
                    serializer.attribute(null, OpmlConstants.TEXT, category.title)
                    serializer.attribute(null, OpmlConstants.TITLE, category.title)
                }

                for (feedSource in feedSources) {
                    serializer.startTag(null, OpmlConstants.OUTLINE)
                    serializer.attribute(null, OpmlConstants.TYPE, "rss")
                    serializer.attribute(null, "text", feedSource.title)
                    serializer.attribute(null, OpmlConstants.TITLE, feedSource.title)
                    serializer.attribute(null, OpmlConstants.XML_URL, feedSource.url)
                    serializer.endTag(null, "outline")
                }

                if (category != null) {
                    serializer.endTag(null, OpmlConstants.OUTLINE)
                }
            }

            serializer.endTag(null, "body")
            serializer.endTag(null, "opml")
            serializer.endDocument()

            serializer.flush()
            outputStream?.close()
        }
}
