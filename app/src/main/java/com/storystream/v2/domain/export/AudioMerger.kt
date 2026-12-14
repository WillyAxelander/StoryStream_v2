package com.storystream.v2.domain.export

import com.storystream.v2.data.tts.AudioFormat
import com.storystream.v2.data.tts.AudioFormatDetector
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.io.RandomAccessFile

/** The files cannot be merged; the message says why. */
class AudioExportException(message: String) : IOException(message)

data class MergeResult(val format: AudioFormat, val fileCount: Int, val bytesWritten: Long)

/**
 * Joins sentence audio files into one. Every file is checked before anything is written, so a
 * rejected list leaves the output untouched.
 */
class AudioMerger {

    fun mergeFiles(files: List<File>, outputStream: OutputStream): MergeResult {
        if (files.isEmpty()) throw AudioExportException("There is no audio to export")
        val format = detectFormat(files.first())
        if (format != AudioFormat.MP3 && format != AudioFormat.WAV) {
            throw AudioExportException("Export is currently supported for MP3 and WAV chapters")
        }
        if (files.any { detectFormat(it) != format }) {
            throw AudioExportException("The audio files are not all in the same format; regenerate the audio")
        }
        val written = if (format == AudioFormat.MP3) {
            mergeMp3(files, outputStream)
        } else {
            mergeWav(files, outputStream)
        }
        outputStream.flush()
        return MergeResult(format, files.size, written)
    }

    private fun detectFormat(file: File): AudioFormat? {
        if (!file.isFile) throw AudioExportException("An audio file is missing; regenerate the audio")
        val header = file.inputStream().use { input ->
            val buffer = ByteArray(HEADER_BYTES)
            var count = 0
            while (count < buffer.size) {
                val read = input.read(buffer, count, buffer.size - count)
                if (read < 0) break
                count += read
            }
            buffer.copyOf(count)
        }
        return AudioFormatDetector.detect(header, null)
    }

    // ---- MP3 ----

    /**
     * MP3 frames can simply follow one another. The tags and the Xing/Info frame of each file are
     * left out: the latter states that file's length, which players would take for the whole.
     */
    private fun mergeMp3(files: List<File>, output: OutputStream): Long =
        files.sumOf { file ->
            RandomAccessFile(file, "r").use { input ->
                var start = 0L
                var end = input.length()
                while (true) {
                    val tag = id3v2Length(input, start)
                    if (tag == 0L) break
                    start += tag
                }
                if (end - start >= ID3V1_BYTES && input.matches(end - ID3V1_BYTES, "TAG")) end -= ID3V1_BYTES
                start += infoFrameLength(input, start)
                copy(input, start, (end - start).coerceAtLeast(0L), output)
            }
        }

    /** 0 if there is no ID3v2 tag at [offset]. */
    private fun id3v2Length(input: RandomAccessFile, offset: Long): Long {
        if (input.length() - offset < ID3V2_HEADER_BYTES || !input.matches(offset, "ID3")) return 0L
        val header = input.bytesAt(offset, ID3V2_HEADER_BYTES)
        val size = (6..9).fold(0L) { total, i -> (total shl 7) or (header[i].toLong() and 0x7F) }
        val footer = if (header[5].toInt() and 0x10 != 0) ID3V2_HEADER_BYTES else 0
        return ID3V2_HEADER_BYTES + size + footer
    }

    /** The length of the Layer III metadata frame at [offset], or 0 if that is ordinary audio. */
    private fun infoFrameLength(input: RandomAccessFile, offset: Long): Long {
        if (input.length() - offset < 4) return 0L
        val header = input.bytesAt(offset, 4).map { it.toInt() and 0xFF }
        if (header[0] != 0xFF || header[1] and 0xE0 != 0xE0) return 0L
        val version = (header[1] shr 3) and 0x3 // 3 is MPEG 1, 2 is MPEG 2, 0 is MPEG 2.5
        val layer = (header[1] shr 1) and 0x3 // 1 is Layer III
        val bitrateIndex = header[2] shr 4
        val rateIndex = (header[2] shr 2) and 0x3
        if (version == 1 || layer != 1 || bitrateIndex == 0 || bitrateIndex == 15 || rateIndex == 3) return 0L

        val isMpeg1 = version == 3
        val bitrate = (if (isMpeg1) MPEG1_BITRATES else MPEG2_BITRATES)[bitrateIndex] * 1000
        val sampleRate = MPEG1_SAMPLE_RATES[rateIndex] / if (isMpeg1) 1 else if (version == 2) 2 else 4
        val padding = (header[2] shr 1) and 0x1
        val length = (if (isMpeg1) 144 else 72) * bitrate / sampleRate + padding
        if (input.length() - offset < length) return 0L

        val isMono = header[3] shr 6 == 3
        val sideInfo = if (isMpeg1) (if (isMono) 17 else 32) else (if (isMono) 9 else 17)
        val crc = if (header[1] and 0x1 == 0) 2 else 0
        val xing = offset + 4 + crc + sideInfo
        val isInfo = (xing + 4 <= offset + length && (input.matches(xing, "Xing") || input.matches(xing, "Info"))) ||
            (VBRI_OFFSET + 4 <= length && input.matches(offset + VBRI_OFFSET, "VBRI"))
        return if (isInfo) length.toLong() else 0L
    }

    // ---- WAV ----

    private class Wav(val file: File, val format: ByteArray, val dataOffset: Long, val dataSize: Long)

    private fun mergeWav(files: List<File>, output: OutputStream): Long {
        val parts = files.map(::parseWav)
        val first = parts.first()
        // Format tag, channels, sample rate, byte rate, block align and bits per sample.
        if (parts.any { !it.format.copyOf(PCM_FORMAT_BYTES).contentEquals(first.format.copyOf(PCM_FORMAT_BYTES)) }) {
            throw AudioExportException("The WAV files differ in sample rate, channels or bit depth")
        }
        val dataSize = parts.sumOf { it.dataSize }
        val formatPadding = first.format.size % 2
        val dataPadding = (dataSize % 2).toInt()
        val riffSize = 4 + 8 + first.format.size + formatPadding + 8 + dataSize + dataPadding
        if (riffSize > MAX_UNSIGNED_INT) throw AudioExportException("The audio is too long for one WAV file")

        output.writeAscii("RIFF")
        output.writeIntLe(riffSize)
        output.writeAscii("WAVE")
        output.writeAscii("fmt ")
        output.writeIntLe(first.format.size.toLong())
        output.write(first.format)
        if (formatPadding == 1) output.write(0)
        output.writeAscii("data")
        output.writeIntLe(dataSize)
        for (part in parts) {
            RandomAccessFile(part.file, "r").use { copy(it, part.dataOffset, part.dataSize, output) }
        }
        if (dataPadding == 1) output.write(0)
        return 8 + riffSize
    }

    private fun parseWav(file: File): Wav = RandomAccessFile(file, "r").use { input ->
        val invalid = AudioExportException("A WAV file is damaged; regenerate the audio")
        val length = input.length()
        if (length < 12 || !input.matches(0, "RIFF") || !input.matches(8, "WAVE")) throw invalid

        var format: ByteArray? = null
        var offset = 12L
        while (offset + 8 <= length) {
            val header = input.bytesAt(offset, 8)
            val id = String(header, 0, 4, Charsets.US_ASCII)
            val declared = (7 downTo 4).fold(0L) { total, i -> (total shl 8) or (header[i].toLong() and 0xFF) }
            val start = offset + 8
            val remaining = length - start
            if (id == "data") {
                // A streamed WAV does not know its length yet and states 0 or the maximum.
                val size = if (declared == 0L || declared > remaining) remaining else declared
                return@use Wav(file, format ?: throw invalid, start, size)
            }
            if (declared > remaining) throw invalid
            if (id == "fmt ") {
                if (declared < PCM_FORMAT_BYTES || declared > MAX_FORMAT_BYTES) throw invalid
                format = input.bytesAt(start, declared.toInt())
            }
            offset = start + declared + declared % 2
        }
        throw invalid
    }

    // ---- Bytes ----

    private fun copy(input: RandomAccessFile, offset: Long, length: Long, output: OutputStream): Long {
        input.seek(offset)
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        var remaining = length
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(remaining, buffer.size.toLong()).toInt())
            if (read < 0) throw AudioExportException("An audio file changed while it was being exported")
            output.write(buffer, 0, read)
            remaining -= read
        }
        return length
    }

    private fun RandomAccessFile.bytesAt(offset: Long, count: Int): ByteArray {
        seek(offset)
        return ByteArray(count).also { readFully(it) }
    }

    private fun RandomAccessFile.matches(offset: Long, magic: String): Boolean =
        offset + magic.length <= length() && String(bytesAt(offset, magic.length), Charsets.US_ASCII) == magic

    private fun OutputStream.writeAscii(text: String) = write(text.toByteArray(Charsets.US_ASCII))

    private fun OutputStream.writeIntLe(value: Long) {
        for (shift in 0..24 step 8) write((value shr shift).toInt() and 0xFF)
    }

    private companion object {
        const val HEADER_BYTES = 12
        const val ID3V1_BYTES = 128
        const val ID3V2_HEADER_BYTES = 10
        const val VBRI_OFFSET = 36
        const val PCM_FORMAT_BYTES = 16
        const val MAX_FORMAT_BYTES = 1024
        const val MAX_UNSIGNED_INT = 0xFFFF_FFFFL
        const val COPY_BUFFER_BYTES = 64 * 1024

        val MPEG1_BITRATES = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
        val MPEG2_BITRATES = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
        val MPEG1_SAMPLE_RATES = intArrayOf(44100, 48000, 32000)
    }
}
