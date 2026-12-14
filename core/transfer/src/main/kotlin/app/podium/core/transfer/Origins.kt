// Ported from AETHER (app/src/main/kotlin/app/aether/transfer/Origins.kt, GPL-3.0) for Podium's playlist import
// (D-114): Podium's playlist ids are strings, and AETHER's own file ids are left out with its file format.
package app.podium.core.transfer

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Where each of the listener's playlists came from: the Spotify playlist, the file by its name. An
 * import that finds its origin here adds to that playlist rather than making another, even after it's
 * been renamed. A playlist can have several origins (made from a Spotify link, met again in Spotify's
 * data download).
 *
 * Kept in a file of its own, a line an origin (`origin<TAB>playlist id`), so no database needs a change
 * for it; written whole to a new file and moved into place, so a write cut short leaves the last good one.
 */
class Origins(private val file: File) : OriginBook {
    private val lock = Mutex()
    private var map: MutableMap<String, String>? = null

    /** The playlist [origin] made, if it's on record. */
    override suspend fun owner(origin: String): String? = locked { it[origin] }

    override suspend fun remember(origin: String, playlistId: String) = locked { m ->
        if (m[origin] != playlistId) {
            m[origin] = playlistId
            save(m)
        }
    }

    /** Every origin on record for [playlistId]. */
    override suspend fun of(playlistId: String): List<String> = locked { m -> m.filterValues { it == playlistId }.keys.toList() }

    /** Forgets the origins of playlists that are gone, so a new playlist can take their place. */
    override suspend fun prune(alive: Set<String>) = locked { m -> if (m.values.removeAll { it !in alive }) save(m) }

    private suspend fun <T> locked(block: (MutableMap<String, String>) -> T): T = lock.withLock {
        withContext(Dispatchers.IO) { block(map ?: load().also { map = it }) }
    }

    private fun load(): MutableMap<String, String> {
        val out = LinkedHashMap<String, String>()
        runCatching {
            if (file.exists()) file.readLines().forEach { line ->
                val origin = line.substringBeforeLast('\t', "")
                val id = line.substringAfterLast('\t', "")
                if (origin.isNotEmpty() && id.isNotEmpty()) out[origin] = id
            }
        }
        return out
    }

    private fun save(m: Map<String, String>) {
        runCatching {
            file.parentFile?.mkdirs()
            val next = File(file.parentFile, file.name + ".new")
            next.writeText(m.entries.joinToString("") { (origin, id) -> "${origin.oneLine()}\t${id.oneLine()}\n" })
            if (!next.renameTo(file)) {
                file.delete()
                next.renameTo(file)
            }
        }
    }

    private fun String.oneLine() = replace('\t', ' ').replace('\n', ' ').replace('\r', ' ')
}
