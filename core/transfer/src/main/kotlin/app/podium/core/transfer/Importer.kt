// After AETHER's Transfer (app/src/main/kotlin/app/aether/transfer/Transfer.kt, GPL-3.0), for Podium's playlist
// import (D-114): its state, its writing of each playlist whole, and its never doubling a song or a playlist,
// with the shelf a playlist goes to (the library's playlists, or ONLINE's) given by the app. AETHER's folders
// and liking are left out: liked songs from Spotify's data download come in as a playlist of their own.
package app.podium.core.transfer

import app.podium.core.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

/**
 * Where an import puts its playlists (D-34): the library's playlists, whose songs are the phone's, or
 * ONLINE's, whose songs are the online catalogue's. Never both: each finds its songs in its own world.
 */
enum class ImportTarget { LOCAL, ONLINE }

/** A playlist on a shelf, as an import sees it. */
data class ShelfPlaylist(val id: String, val name: String)

/** The playlists of one world, as an import reads and writes them. */
interface PlaylistShelf {
    suspend fun playlists(): List<ShelfPlaylist>
    suspend fun songs(id: String): List<Track>

    /** A new playlist named [name] holding [tracks], in order; returns its id. */
    suspend fun create(name: String, tracks: List<Track>): String

    /** Adds [tracks] at the end of playlist [id], in order. */
    suspend fun add(id: String, tracks: List<Track>)
}

/** Where each playlist came from, so reading it again adds to the playlist it made ([Origins]). */
interface OriginBook {
    suspend fun owner(origin: String): String?
    suspend fun remember(origin: String, playlistId: String)
    suspend fun of(playlistId: String): List<String>
    suspend fun prune(alive: Set<String>)
}

sealed interface ImportState {
    data object Idle : ImportState

    data class Reading(val target: ImportTarget, val what: String) : ImportState

    /** Finding [playlist]'s songs, the [index]th of [of]: [done] of [total] songs in all looked for. */
    data class Finding(val target: ImportTarget, val playlist: String, val index: Int, val of: Int, val done: Int, val total: Int) : ImportState

    data class Done(val target: ImportTarget, val summary: ImportSummary) : ImportState

    data class Failed(val target: ImportTarget, val reason: String) : ImportState
}

/** One playlist brought in: where it went, what it gained, what couldn't be found. */
data class Brought(
    val name: String,
    /** The playlist it's in; null when none of its songs could be found and nothing was made. */
    val playlistId: String?,
    val added: Int,
    /** Its songs that playlist had already. */
    val already: Int,
    val missing: List<String>,
    val created: Boolean,
    val partial: Boolean,
)

data class ImportSummary(
    val format: ImportFormat,
    val playlists: List<Brought>,
    /** Why it stopped before the end, when it did. */
    val stopped: String? = null,
) {
    val songsAdded: Int get() = playlists.sumOf { it.added }

    /** In a few words: what came in. */
    val headline: String
        get() {
            val made = playlists.count { it.created }
            val what = when {
                made > 0 -> if (made == 1) "A new playlist brought in" else "$made new playlists brought in"
                songsAdded > 0 -> if (songsAdded == 1) "1 song added" else "$songsAdded songs added"
                playlists.isNotEmpty() && playlists.all { it.playlistId == null } -> "None of the songs were found"
                else -> "Nothing new to bring in"
            }
            return if (stopped != null) "Import stopped. $what" else what
        }
}

/**
 * Playlists into Podium: a file or a public playlist's link read, every song found in the [ImportTarget]'s
 * own world, and written to its shelf so that nothing is ever doubled ([Plan], [Songs], [OriginBook]).
 *
 * One import at a time, in the app's own scope: leaving the screen doesn't stop it, and asking again
 * while one runs does nothing. Each playlist is written whole once its songs are found, so one stopped
 * halfway leaves the playlists before it, and importing again finishes the rest without doubling them.
 */
class Importer(
    private val scope: CoroutineScope,
    private val shelf: (ImportTarget) -> PlaylistShelf,
    private val origins: (ImportTarget) -> OriginBook,
    /** A finder for one import into [ImportTarget]'s world; null when that world can't be searched now. */
    private val finder: suspend (ImportTarget) -> SongFinder?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = _state.asStateFlow()

    @Volatile private var job: Job? = null
    val busy: Boolean get() = job?.isActive == true

    /** Reads with [read] (a file, a link), then brings what it read into [target]. */
    fun start(target: ImportTarget, first: String, read: suspend () -> ImportRead) {
        if (busy) return
        _state.value = ImportState.Reading(target, first)
        job = scope.launch(io) {
            var format = ImportFormat.CSV
            val brought = ArrayList<Brought>()
            fun summary(stopped: String?) = ImportState.Done(target, ImportSummary(format, brought.toList(), stopped))
            try {
                when (val r = read()) {
                    is ImportRead.Failed -> _state.value = ImportState.Failed(target, r.reason)
                    is ImportRead.Ok -> {
                        format = r.library.format
                        val find = finder(target)
                        if (find == null) {
                            _state.value = ImportState.Failed(target, NO_FINDER.getValue(target))
                        } else {
                            bring(target, withLiked(r.library), find, brought)
                            _state.value = summary(null)
                        }
                    }
                }
            } catch (e: NoConnection) {
                _state.value = summary(
                    if (e.unanswered) "The music service stopped answering. Import again in a while to finish: nothing will be doubled."
                    else "The connection went. Import again when it's back to finish: nothing will be doubled.",
                )
            } catch (e: CancellationException) {
                _state.value = if (brought.isEmpty()) ImportState.Idle else summary("Stopped. Import again to finish: nothing will be doubled.")
                throw e
            } catch (e: Exception) {
                _state.value = if (brought.isEmpty()) ImportState.Failed(target, "Something went wrong bringing it in. Try again; if it happens again, try another file.")
                else summary("Something went wrong partway. Import again to finish: nothing will be doubled.")
            }
        }
    }

    /** Stops an import: the playlists already written stay; importing again finishes, never doubling. */
    fun stop() {
        job?.cancel()
    }

    /** Puts a finished import's account away. */
    fun dismiss() {
        if (!busy) _state.value = ImportState.Idle
    }

    /** Spotify's liked songs, as a playlist of their own (Podium doesn't like songs for the listener). */
    private fun withLiked(lib: ImportedLibrary): List<ImportedPlaylist> =
        if (lib.liked.isEmpty()) lib.playlists
        else lib.playlists + ImportedPlaylist(LIKED_NAME, lib.liked, origin = LIKED_ORIGIN)

    private suspend fun bring(target: ImportTarget, playlists: List<ImportedPlaylist>, finder: SongFinder, brought: MutableList<Brought>) {
        val total = playlists.sumOf { it.items.size }
        val done = AtomicInteger(0)
        // A few songs are looked for at once, so a count can arrive after a larger one: progress only goes forward.
        fun progress(name: String, index: Int, n: Int) = _state.update { now ->
            if (now is ImportState.Finding && now.index == index && now.done >= n) now
            else ImportState.Finding(target, name, index, playlists.size, n, total)
        }
        for ((i, p) in playlists.withIndex()) {
            progress(p.name, i + 1, done.get())
            val found = findAll(finder, p.items) { progress(p.name, i + 1, done.incrementAndGet()) }
            // Once begun, a playlist is written whole, its origin with it: a stop lands between playlists.
            brought += withContext(NonCancellable) { write(target, p, found) }
        }
    }

    /** Every song of [items] looked for, a few at once (the service turns away a crowd), in [items]' order. */
    private suspend fun findAll(finder: SongFinder, items: List<ImportItem>, step: () -> Unit): List<Track?> = coroutineScope {
        val gate = Semaphore(AT_ONCE)
        items.map { item -> async { gate.withPermit { finder.find(item).also { step() } } } }.awaitAll()
    }

    /** [p] onto its shelf with its [found] songs: into the playlist it made before, or the same one made another way, or a new one. */
    private suspend fun write(target: ImportTarget, p: ImportedPlaylist, found: List<Track?>): Brought {
        val shelf = shelf(target)
        val origins = origins(target)
        val tracks = Songs.distinct(found.filterNotNull())
        val missing = p.items.zip(found).filter { it.second == null }.map { it.first.label }
        val all = shelf.playlists()
        origins.prune(all.mapTo(HashSet()) { it.id })
        val owner = origins.owner(p.origin) ?: kin(origins, p, all)
        // Only the playlists it could go into are read whole.
        val near = all.filter { it.id == owner || it.name.trim().equals(p.name.trim(), ignoreCase = true) }.mapTo(HashSet()) { it.id }
        val existing = all.map { sp -> Existing(sp.id, sp.name, if (sp.id in near) shelf.songs(sp.id) else emptyList()) }
        return when (val to = Plan.destination(p, owner, existing, tracks)) {
            is Destination.Into -> {
                val there = existing.first { it.id == to.playlistId }
                val add = Songs.missing(there.tracks, tracks)
                if (add.isNotEmpty()) shelf.add(to.playlistId, add)
                origins.remember(p.origin, to.playlistId)
                Brought(there.title, to.playlistId, add.size, tracks.size - add.size, missing, created = false, partial = p.partial)
            }
            is Destination.New -> {
                if (tracks.isEmpty()) {
                    Brought(to.name, null, 0, 0, missing, created = false, partial = p.partial)
                } else {
                    val id = shelf.create(to.name, tracks)
                    origins.remember(p.origin, id)
                    Brought(to.name, id, tracks.size, 0, missing, created = true, partial = p.partial)
                }
            }
        }
    }

    /**
     * A Spotify playlist met again another way: one read from its link before and now in the data
     * download (which names playlists but gives them no id), or the other way round. The same name, made
     * from Spotify before, is the same playlist.
     */
    private suspend fun kin(origins: OriginBook, p: ImportedPlaylist, all: List<ShelfPlaylist>): String? {
        if (!p.origin.startsWith(SPOTIFY)) return null
        return all.filter { it.name.trim().equals(p.name.trim(), ignoreCase = true) }
            .firstOrNull { sp -> origins.of(sp.id).any { it.startsWith(SPOTIFY) } }?.id
    }

    companion object {
        /** Songs looked for at once. */
        const val AT_ONCE = 4

        /** What Spotify's liked songs are called once they're a playlist. */
        const val LIKED_NAME = "Liked on Spotify"

        private const val SPOTIFY = "spotify"
        private const val LIKED_ORIGIN = "spotify:liked"

        private val NO_FINDER = mapOf(
            ImportTarget.LOCAL to "Podium can't read the music on this phone yet. Allow it to, in the Music menu, then import again.",
            ImportTarget.ONLINE to "The online music service isn't connected. Connect it in Settings, then import again.",
        )
    }
}
