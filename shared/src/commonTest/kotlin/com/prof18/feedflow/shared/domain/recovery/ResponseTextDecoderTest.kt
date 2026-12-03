package com.prof18.feedflow.shared.domain.recovery

import kotlin.test.Test
import kotlin.test.assertEquals

class ResponseTextDecoderTest {

    @Test
    fun `utf8 bom body decodes as utf8`() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "<rss>✓</rss>".encodeToByteArray()

        val text = ResponseTextDecoder.decode(bytes, contentType = null)

        assertEquals(true, text.contains("✓"))
    }

    @Test
    fun `content type charset is honoured`() {
        val bytes = "<rss>".encodeToByteArray() + byteArrayOf(0xE9.toByte()) + "</rss>".encodeToByteArray()

        val text = ResponseTextDecoder.decode(bytes, contentType = "text/xml; charset=ISO-8859-1")

        assertEquals("<rss>é</rss>", text)
    }

    @Test
    fun `xml declaration encoding is honoured without header charset`() {
        val bytes = "<?xml version=\"1.0\" encoding=\"windows-1252\"?><rss>".encodeToByteArray() +
            byteArrayOf(0xE9.toByte()) +
            "</rss>".encodeToByteArray()

        val text = ResponseTextDecoder.decode(bytes, contentType = "text/xml")

        assertEquals(true, text.contains("<rss>é</rss>"))
    }

    @Test
    fun `gb2312 meta charset decodes chinese text`() {
        val bytes = "<html><head><meta http-equiv='Content-Type' content='text/html; charset=gb2312'></head><h1>"
            .encodeToByteArray() +
            bytesOf(176, 178, 205, 223, 182, 251, 161, 164, 208, 187, 191, 203) +
            "</h1></html>".encodeToByteArray()

        val text = ResponseTextDecoder.decode(bytes, contentType = "text/html")

        assertEquals(true, text.contains("<h1>安瓦尔·谢克</h1>"), text)
    }

    @Test
    fun `big5 content type charset decodes chinese text`() {
        val bytes = "<p>".encodeToByteArray() + bytesOf(193, 194, 167, 74) + "</p>".encodeToByteArray()

        val text = ResponseTextDecoder.decode(bytes, contentType = "text/html; charset=big5")

        assertEquals("<p>謝克</p>", text)
    }

    private fun bytesOf(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
}
