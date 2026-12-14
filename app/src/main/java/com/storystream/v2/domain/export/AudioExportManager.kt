package com.storystream.v2.domain.export

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.storystream.v2.data.db.ChapterAudioStatus
import com.storystream.v2.data.db.ChapterSummary
import com.storystream.v2.data.library.BookRepository
import com.storystream.v2.data.storage.BookAudioStorage
import com.storystream.v2.data.tts.AudioFormat
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ExportSummary(val format: AudioFormat, val chapterCount: Int, val bytesWritten: Long)

/** Writes offline audio as one file to a document the user chose. */
class AudioExportManager(
    context: Context,
    private val bookRepository: BookRepository,
    private val audioStorage: BookAudioStorage,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val appContext = context.applicationContext
    private val merger = AudioMerger()

    suspend fun exportChapter(bookId: String, chapterId: String, destinationUri: Uri): Result<ExportSummary> =
        export(destinationUri) {
            bookRepository.getChapterSummaries(bookId)
                .filter { it.id == chapterId && it.audioStatus == ChapterAudioStatus.READY }
        }

    /** The chapters without offline audio are left out. */
    suspend fun exportBook(bookId: String, destinationUri: Uri): Result<ExportSummary> =
        export(destinationUri) {
            bookRepository.getChapterSummaries(bookId)
                .filter { it.audioStatus == ChapterAudioStatus.READY }
                .sortedBy { it.orderIndex }
        }

    fun suggestedFileName(title: String, format: AudioFormat = AudioFormat.MP3): String =
        ExportFileNames.suggest(title, format)

    private suspend fun export(
        destination: Uri,
        chapters: suspend () -> List<ChapterSummary>,
    ): Result<ExportSummary> = withContext(ioDispatcher) {
        var truncated = false
        try {
            val selected = chapters()
            val files = selected.flatMap(::sentenceFiles)
            if (files.isEmpty()) throw AudioExportException("There is no offline audio to export")
            val output = appContext.contentResolver.openOutputStream(destination, "wt")
                ?: throw AudioExportException("Could not open the chosen file")
            truncated = true
            val merged = output.use { merger.mergeFiles(files, it) }
            Result.success(ExportSummary(merged.format, selected.size, merged.bytesWritten))
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            discard(destination, truncated)
            Result.failure(error)
        }
    }

    private fun sentenceFiles(chapter: ChapterSummary): List<File> =
        (0 until chapter.audioSentenceCount).map { index ->
            audioStorage.findSentenceFile(chapter.bookId, chapter.id, index)
                ?: throw AudioExportException("Some audio of \"${chapter.title}\" is missing; regenerate it")
        }

    /** Removes a failed export, but never a file that existed before and was not written to. */
    private fun discard(destination: Uri, truncated: Boolean) {
        runCatching {
            val resolver = appContext.contentResolver
            val empty = truncated ||
                resolver.openFileDescriptor(destination, "r")?.use { it.statSize == 0L } == true
            if (empty) DocumentsContract.deleteDocument(resolver, destination)
        }
    }
}

/** File names offered when exporting. */
object ExportFileNames {
    private const val MAX_LENGTH = 80
    private val UNSAFE = Regex("""[\\/:*?"<>|\p{Cntrl}]""")
    private val WHITESPACE = Regex("""\s+""")

    fun suggest(title: String, format: AudioFormat = AudioFormat.MP3): String {
        var name = title.replace(UNSAFE, " ").replace(WHITESPACE, " ").trim(' ', '.')
        if (name.length > MAX_LENGTH) {
            // Not between the two halves of a surrogate pair.
            val end = if (name[MAX_LENGTH - 1].isHighSurrogate()) MAX_LENGTH - 1 else MAX_LENGTH
            name = name.substring(0, end).trim(' ', '.')
        }
        return "${name.ifEmpty { "StoryStream audio" }}.${format.extension}"
    }
}
