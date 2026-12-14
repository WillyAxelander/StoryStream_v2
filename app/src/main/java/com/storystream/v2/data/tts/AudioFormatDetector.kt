package com.storystream.v2.data.tts

/**
 * Works out what the server actually sent, which is not always what was requested.
 * The bytes are trusted over the Content-Type header.
 */
internal object AudioFormatDetector {

    fun detect(bytes: ByteArray, contentType: String?): AudioFormat? {
        if (bytes.isEmpty()) return null
        return fromMagicBytes(bytes)
            // An HTML or JSON error page is not audio, whatever its header claims.
            ?: if (looksLikeMarkup(bytes)) null else fromContentType(contentType)
    }

    private fun fromMagicBytes(bytes: ByteArray): AudioFormat? = when {
        bytes.startsWith("RIFF") -> AudioFormat.WAV
        bytes.startsWith("OggS") -> AudioFormat.OGG
        bytes.startsWith("ID3") || isMp3FrameSync(bytes) -> AudioFormat.MP3
        else -> null
    }

    private fun fromContentType(contentType: String?): AudioFormat? =
        when (contentType?.substringBefore(';')?.trim()?.lowercase()) {
            "audio/mpeg", "audio/mp3" -> AudioFormat.MP3
            "audio/wav", "audio/x-wav", "audio/wave" -> AudioFormat.WAV
            "audio/ogg", "audio/opus" -> AudioFormat.OGG
            else -> null
        }

    private fun ByteArray.startsWith(magic: String): Boolean =
        size >= magic.length && magic.indices.all { this[it] == magic[it].code.toByte() }

    private fun isMp3FrameSync(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0

    private fun looksLikeMarkup(bytes: ByteArray): Boolean {
        val first = bytes.firstOrNull { !it.toInt().toChar().isWhitespace() }?.toInt()?.toChar()
        return first == null || first == '<' || first == '{' || first == '['
    }
}
