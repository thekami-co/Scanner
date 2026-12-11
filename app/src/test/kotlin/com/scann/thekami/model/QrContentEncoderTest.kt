package com.scann.thekami.model

import org.junit.Assert.assertEquals
import org.junit.Test

class QrContentEncoderTest {
    @Test
    fun encodeUrlPreservesUppercaseHttpScheme() {
        assertEquals("HTTPS://example.com/path", QrContentEncoder.encodeUrl("HTTPS://example.com/path"))
    }

    @Test
    fun encodeUrlAddsHttpsWhenSchemeIsMissing() {
        assertEquals("https://example.com/path", QrContentEncoder.encodeUrl("example.com/path"))
    }

    @Test
    fun encodeContactEscapesVCardSpecialCharactersAndNewlines() {
        assertEquals(
            "BEGIN:VCARD\nVERSION:3.0\nN:Doe\\, Jane\\; Jr.\\nSecond\\\\Name\\n" +
                "FN:Doe\\, Jane\\; Jr.\\nSecond\\\\Name\\n" +
                "ORG:Sales\\, East\\; R&D\\nHQ\\\\Office\nEND:VCARD",
            QrContentEncoder.encodeContact(
                "Doe, Jane; Jr.\nSecond\\Name",
                "",
                "",
                "Sales, East; R&D\nHQ\\Office"
            )
        )
    }

    @Test
    fun encodeSmsEscapesPunctuationAndNewlinesForSmsto() {
        assertEquals(
            "smsto:+12345:Hi%2C%20there%3A%20yes%3B%20no%20%5C%22quote%22%0Aline%2F100%25",
            QrContentEncoder.encodeSms("+12345", "Hi, there: yes; no \\\"quote\"\nline/100%")
        )
    }

    @Test
    fun encodeWifiEscapesSpecialCharactersInSsidAndPassword() {
        assertEquals(
            """WIFI:T:WPA;S:Net\;\, \:\\\";P:pa\;\, \:\\\";H:false;;""",
            QrContentEncoder.encodeWifi("Net;, :\\\"", "pa;, :\\\"", "WPA/WPA2", false)
        )
    }
}
