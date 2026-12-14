package com.storystream.v2.domain.export

import com.storystream.v2.data.tts.AudioFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioMergerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val merger = AudioMerger()

    private fun file(bytes: ByteArray): File = folder.newFile().apply { writeBytes(bytes) }

    private fun merge(vararg files: File): Pair<MergeResult, ByteArray> {
        val output = ByteArrayOutputStream()
        val result = merger.mergeFiles(files.toList(), output)
        return result to output.toByteArray()
    }

    // ---- MP3 ----

    /** An MPEG 2 Layer III frame, 64 kbit/s, 24 kHz, mono: 192 bytes. */
    private fun frame(fill: Int): ByteArray = ByteArray(192) { fill.toByte() }.also {
        byteArrayOf(0xFF.toByte(), 0xF3.toByte(), 0x84.toByte(), 0xC4.toByte()).copyInto(it)
    }

    private fun infoFrame(): ByteArray = frame(0).also { "Info".toByteArray().copyInto(it, 4 + 9) }

    private fun id3v2(payload: Int, footer: Boolean = false): ByteArray {
        val header = byteArrayOf(
            'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4, 0, if (footer) 0x10 else 0,
            0, 0, (payload shr 7).toByte(), (payload and 0x7F).toByte(),
        )
        return header + ByteArray(payload) { 1 } + ByteArray(if (footer) 10 else 0) { 2 }
    }

    private fun id3v1(): ByteArray = "TAG".toByteArray() + ByteArray(125)

    @Test
    fun `mp3 files are joined without their tags and info frames`() {
        val first = file(id3v2(200) + infoFrame() + frame(1) + id3v1())
        val second = file(id3v2(20, footer = true) + infoFrame() + frame(2) + frame(3) + id3v1())
        val bare = file(frame(4))

        val (result, bytes) = merge(first, second, bare)

        assertArrayEquals(frame(1) + frame(2) + frame(3) + frame(4), bytes)
        assertEquals(MergeResult(AudioFormat.MP3, 3, 4 * 192L), result)
    }

    // ---- WAV ----

    private fun wav(data: ByteArray, sampleRate: Int = 24_000, declaredSize: Int = data.size): ByteArray {
        val padded = data.size + data.size % 2
        return ByteBuffer.allocate(44 + padded).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()).putInt(36 + padded).put("WAVE".toByteArray())
            put("fmt ".toByteArray()).putInt(16)
            putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
            put("data".toByteArray()).putInt(declaredSize).put(data)
        }.array()
    }

    private fun ByteArray.intAt(offset: Int): Int =
        ByteBuffer.wrap(this, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int

    @Test
    fun `wav files are joined under one header`() {
        val one = byteArrayOf(1, 2, 3, 4)
        val two = byteArrayOf(5, 6, 7, 8, 9, 10)

        val (result, bytes) = merge(file(wav(one)), file(wav(two)))

        assertArrayEquals(wav(one + two), bytes)
        assertEquals(36 + 10, bytes.intAt(4))
        assertEquals(10, bytes.intAt(40))
        assertEquals(MergeResult(AudioFormat.WAV, 2, 54L), result)
    }

    @Test
    fun `a streamed wav with an unknown data size is read to its end`() {
        val (_, bytes) = merge(file(wav(byteArrayOf(1, 2), declaredSize = -1)), file(wav(byteArrayOf(3, 4))))

        assertArrayEquals(wav(byteArrayOf(1, 2, 3, 4)), bytes)
    }

    @Test
    fun `wav files with different sample rates are rejected before writing`() {
        val output = ByteArrayOutputStream()
        val files = listOf(file(wav(byteArrayOf(1, 2))), file(wav(byteArrayOf(3, 4), sampleRate = 22_050)))

        assertThrows(AudioExportException::class.java) { merger.mergeFiles(files, output) }
        assertEquals(0, output.size())
    }

    // ---- Rejections ----

    @Test
    fun `an empty list is rejected`() {
        assertThrows(AudioExportException::class.java) { merge() }
    }

    @Test
    fun `ogg is not supported`() {
        val error = assertThrows(AudioExportException::class.java) { merge(file("OggS1234".toByteArray())) }

        assertEquals("Export is currently supported for MP3 and WAV chapters", error.message)
    }

    @Test
    fun `mixed formats and missing files are rejected`() {
        assertThrows(AudioExportException::class.java) { merge(file(frame(1)), file(wav(byteArrayOf(1, 2)))) }
        assertThrows(AudioExportException::class.java) { merge(File(folder.root, "gone.mp3")) }
    }

    @Test
    fun `file names are made safe`() {
        assertEquals("A B C.mp3", ExportFileNames.suggest("  A/B:  C?. "))
        assertEquals("StoryStream audio.wav", ExportFileNames.suggest("***", AudioFormat.WAV))
        assertEquals("x".repeat(80) + ".mp3", ExportFileNames.suggest("x".repeat(200)))
    }
}
