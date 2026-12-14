// Ported from AETHER (core/transfer/src/main/kotlin/app/aether/core/transfer/Imports.kt, GPL-3.0) for Podium's playlist
// import and export (D-114): without AETHER's own file format. Notes below that say "AETHER" are AETHER's own, kept.
package app.podium.core.transfer

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * Any file a listener hands Podium, read for its playlists: M3U and M3U8, CSV and TSV
 * (Exportify's, Soundiiz's, TuneMyMusic's, a spreadsheet's), a list of songs in a .txt, Spotify's data
 * download as its zip or one of its files. What it is is told from what it holds, not its name alone.
 * Never throws; whatever goes wrong is said in words.
 */
object Imports {
    /** A text file larger than this is no playlist. */
    const val MAX_TEXT_BYTES = 32 * 1024 * 1024

    /** What's said of a file that isn't a playlist of any kind Podium reads. */
    private const val UNKNOWN_KIND = "Podium can't read this kind of file. Choose an M3U or CSV playlist, a list of songs, or Spotify's data download."

    /** A zip larger than this is no data download of Spotify's. */
    const val MAX_ZIP_BYTES = 512L * 1024 * 1024

    /**
     * Reads [input], which the caller closes. A zip is copied to [scratch] first, to be opened by its
     * directory; [scratch] is the caller's to delete.
     */
    fun read(input: InputStream, fileName: String?, scratch: File): ImportRead = runCatching {
        val stream = BufferedInputStream(input)
        stream.mark(8)
        val head = ByteArray(4)
        // Not readNBytes: Android has it only from 13 (AETHER's note; Podium runs from earlier too).
        var got = 0
        while (got < head.size) {
            val n = stream.read(head, got, head.size - got)
            if (n < 0) break
            got += n
        }
        stream.reset()
        if (got == 4 && SpotifyData.isZip(head)) {
            if (!copyCapped(stream, scratch, MAX_ZIP_BYTES)) return ImportRead.Failed("This zip is larger than Spotify's data download. Choose the download itself, or one of its playlist files.")
            return SpotifyData.readZip(scratch)
        }
        val bytes = readCapped(stream, MAX_TEXT_BYTES) ?: return ImportRead.Failed("This file is larger than any playlist. Choose a playlist file.")
        if (bytes.isEmpty()) return ImportRead.Failed("This file is empty. Choose another playlist file.")
        if (looksBinary(bytes)) return ImportRead.Failed(UNKNOWN_KIND)
        readText(Text.decode(bytes), fileName)
    }.getOrElse { ImportRead.Failed("This file couldn't be read. Try saving it again, then choose it.") }

    /** A file's text, told by what it holds. */
    fun readText(text: String, fileName: String?): ImportRead {
        val start = text.trimStart()
        return when {
            SpotifyData.looksLike(text) -> SpotifyData.readJson(text)
            M3u.looksLike(text, fileName) -> M3u.read(text, fileName)
            start.startsWith("{") || start.startsWith("[") || start.startsWith("<") ->
                ImportRead.Failed(UNKNOWN_KIND)
            else -> Csv.read(text, fileName)
        }
    }

    /** A picture, an audio file or anything else that isn't text: a NUL early on, as text never has. */
    private fun looksBinary(bytes: ByteArray): Boolean {
        val sample = bytes.copyOf(minOf(bytes.size, 4096))
        // UTF-16 has NULs, and says so with its mark.
        if (sample.size >= 2 && ((sample[0] == 0xFF.toByte() && sample[1] == 0xFE.toByte()) || (sample[0] == 0xFE.toByte() && sample[1] == 0xFF.toByte()))) return false
        return sample.any { it == 0.toByte() }
    }

    private fun readCapped(input: InputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun copyCapped(input: InputStream, to: File, max: Long): Boolean {
        var total = 0L
        to.outputStream().use { out ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                total += n
                if (total > max) return false
                out.write(buffer, 0, n)
            }
        }
        return true
    }
}
