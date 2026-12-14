package com.storystream.v2.data.storage

import com.storystream.v2.data.tts.AudioFormat
import com.storystream.v2.data.tts.SynthesizedAudio
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Offline book audio, stored as `<projectsRoot>/<bookId>/chapters/<chapterId>/sentence_<index>.<ext>`.
 * The file operations block, so call them off the main thread.
 */
class BookAudioStorage(private val projectsRoot: File) {

    /** The directory is not created here. */
    fun chapterDir(bookId: String, chapterId: String): File =
        File(bookDir(bookId), "chapters/$chapterId")

    /** Writes through a temp file, so a sentence file is never left half written. */
    fun saveSentenceAudio(bookId: String, chapterId: String, sentenceIndex: Int, audio: SynthesizedAudio): File {
        val directory = chapterDir(bookId, chapterId)
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Could not create $directory")
        }
        val target = sentenceFile(directory, sentenceIndex, audio.format)
        val temp = File.createTempFile("sentence_${sentenceIndex}_", ".tmp", directory)
        try {
            temp.writeBytes(audio.bytes)
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
        AudioFormat.entries
            .filter { it != audio.format }
            .forEach { sentenceFile(directory, sentenceIndex, it).delete() }
        return target
    }

    fun findSentenceFile(bookId: String, chapterId: String, sentenceIndex: Int): File? {
        val directory = chapterDir(bookId, chapterId)
        return AudioFormat.entries
            .map { sentenceFile(directory, sentenceIndex, it) }
            .firstOrNull { it.isFile }
    }

    fun chapterAudioSizeBytes(bookId: String, chapterId: String): Long =
        sizeOf(chapterDir(bookId, chapterId))

    fun deleteChapterAudio(bookId: String, chapterId: String) {
        chapterDir(bookId, chapterId).deleteRecursively()
    }

    fun deleteBookAudio(bookId: String) {
        bookDir(bookId).deleteRecursively()
    }

    fun totalAudioSizeBytes(): Long = sizeOf(projectsRoot)

    private fun bookDir(bookId: String): File = File(projectsRoot, bookId)

    private fun sentenceFile(directory: File, sentenceIndex: Int, format: AudioFormat): File =
        File(directory, "sentence_$sentenceIndex.${format.extension}")

    private fun sizeOf(directory: File): Long =
        directory.walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    companion object {
        const val DIRECTORY_NAME = "projects"
    }
}
