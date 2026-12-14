package com.storystream.v2.data.storage

import com.storystream.v2.data.tts.AudioFormat
import com.storystream.v2.data.tts.SynthesizedAudio
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookAudioStorageTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { File(folder.root, "projects") }
    private val storage by lazy { BookAudioStorage(root) }

    private fun audio(size: Int, format: AudioFormat = AudioFormat.MP3) =
        SynthesizedAudio(ByteArray(size) { it.toByte() }, format, "http://server")

    @Test
    fun savesUnderBookAndChapterIds() {
        val file = storage.saveSentenceAudio("book", "chapter", 0, audio(4))

        assertEquals(File(root, "book/chapters/chapter/sentence_0.mp3"), file)
        assertArrayEquals(byteArrayOf(0, 1, 2, 3), file.readBytes())
        assertEquals(listOf("sentence_0.mp3"), file.parentFile!!.list()!!.toList())
    }

    @Test
    fun savingAgainReplacesTheFileWhateverItsExtension() {
        val mp3 = storage.saveSentenceAudio("book", "chapter", 0, audio(4))
        storage.saveSentenceAudio("book", "chapter", 0, audio(6))
        assertEquals(6L, mp3.length())

        val wav = storage.saveSentenceAudio("book", "chapter", 0, audio(8, AudioFormat.WAV))

        assertFalse(mp3.exists())
        assertEquals(wav, storage.findSentenceFile("book", "chapter", 0))
    }

    @Test
    fun findsEveryFormat() {
        AudioFormat.entries.forEachIndexed { index, format ->
            val saved = storage.saveSentenceAudio("book", "chapter", index, audio(2, format))

            assertEquals(saved, storage.findSentenceFile("book", "chapter", index))
        }
        assertNull(storage.findSentenceFile("book", "chapter", 99))
    }

    @Test
    fun addsUpSizesAndDeletesOnlyWhatWasAsked() {
        storage.saveSentenceAudio("book", "first", 0, audio(10))
        storage.saveSentenceAudio("book", "first", 1, audio(20))
        storage.saveSentenceAudio("book", "second", 0, audio(5))
        storage.saveSentenceAudio("other", "third", 0, audio(7))

        assertEquals(30L, storage.chapterAudioSizeBytes("book", "first"))
        assertEquals(42L, storage.totalAudioSizeBytes())

        storage.deleteChapterAudio("book", "first")

        assertEquals(0L, storage.chapterAudioSizeBytes("book", "first"))
        assertEquals(5L, storage.chapterAudioSizeBytes("book", "second"))

        storage.deleteBookAudio("book")

        assertFalse(File(root, "book").exists())
        assertTrue(File(root, "other").exists())
        assertEquals(7L, storage.totalAudioSizeBytes())
    }
}
