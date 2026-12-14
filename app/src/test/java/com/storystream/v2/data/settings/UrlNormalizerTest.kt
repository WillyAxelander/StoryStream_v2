package com.storystream.v2.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlNormalizerTest {
    private fun assertNormalizes(expected: String, input: String) =
        assertEquals(expected, UrlNormalizer.normalize(input))

    @Test
    fun `blank input stays empty`() {
        assertNormalizes("", "")
        assertNormalizes("", "   \t ")
    }

    @Test
    fun `missing scheme gets http`() {
        assertNormalizes("http://192.168.1.50:7860", "  192.168.1.50:7860 ")
        assertNormalizes("http://kokoro.local", "kokoro.local")
    }

    @Test
    fun `trailing slashes are removed`() {
        assertNormalizes("http://host:7860", "http://host:7860///")
        assertNormalizes("https://host/tts", "https://host/tts/")
    }

    @Test
    fun `scheme is recognised in any case and lowercased`() {
        assertNormalizes("http://host", "HTTP://host")
        assertNormalizes("https://Host", "HttpS://Host/")
    }

    @Test
    fun `valid http and https urls pass`() {
        assertTrue(UrlNormalizer.isValidHttpUrl("http://192.168.1.50:7860"))
        assertTrue(UrlNormalizer.isValidHttpUrl("https://kokoro.tail1234.ts.net"))
    }

    @Test
    fun `invalid urls fail even after normalization`() {
        listOf("http://", "ftp://host", "my server", "host:99999").forEach { input ->
            assertFalse(input, UrlNormalizer.isValidHttpUrl(UrlNormalizer.normalize(input)))
        }
    }
}
