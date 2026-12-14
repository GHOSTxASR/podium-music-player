// Ported from AETHER (app/src/main/kotlin/app/aether/transfer/Finder.kt, GPL-3.0) for Podium's playlist import
// (D-114): Podium's catalogue facet and errors in place of AETHER's, the phone's songs read from the library
// in memory, and AETHER's own file format left out. Notes below that say "AETHER" are AETHER's own, kept.
package app.podium.core.transfer

import app.podium.core.common.Outcome
import app.podium.core.common.PodiumError
import app.podium.core.model.SourceId
import app.podium.core.model.SourceRef
import app.podium.core.model.Track
import app.podium.sources.api.CatalogFacet
import app.podium.sources.api.SearchKind
import app.podium.sources.api.SearchQuery
import app.podium.sources.api.matching.TrackNormalizer
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentHashMap

/**
 * The connection went mid-import, or the service stopped answering ([unanswered]): the import stops,
 * keeping what's done, rather than finding nothing for every song.
 */
class NoConnection(val unanswered: Boolean = false) : Exception("No connection")

/** Finds, for a song a file or link describes, the song that plays here, or nothing. */
fun interface SongFinder {
    suspend fun find(item: ImportItem): Track?
}

/**
 * The phone's own songs (D-34: an import into the library's playlists finds songs here and nowhere
 * else). Only songs whose words are the same once packaging is set aside are weighed, so a long
 * playlist against a large library stays quick; the [Matcher] decides among them.
 */
class PhoneFinder(songs: List<Track>) : SongFinder {
    private val byWords: Map<String, List<Track>> = songs.groupBy { words(it.title, it.artistDisplay) }

    override suspend fun find(item: ImportItem): Track? {
        for (reading in Matcher.readings(item)) {
            if (reading.title.isBlank()) continue
            val candidates = byWords[words(reading.title, reading.artists.joinToString(", "))] ?: continue
            Matcher.pick(reading, candidates)?.let { return it }
        }
        return null
    }

    /** The key [Matcher] holds two songs' words to: the same key is the first thing it asks. */
    private fun words(title: String, artist: String): String = TrackNormalizer.analyze(title, artist).version.identityKey
}

/**
 * Finds songs in the online catalogue (D-34: an import into ONLINE's playlists finds them there), by
 * LastWave's road (CsvPlaylistImporter.matchRow, GPL-3.0) and the [Matcher]'s rules:
 *
 * 1. A YouTube link the file gives, looked up and checked against the words beside it (a link is a
 *    claim: a stale one leads to another video), else found by those words.
 * 2. The catalogue's songs, the most precise question first, the first song that's truly it.
 *
 * Asking is patient: a refusal for asking too fast pauses every search, not just one; a dropped answer
 * is asked again, longer each time; no connection at all stops the import ([NoConnection]). What's
 * been found, or found to be missing, is remembered for the import, so a song in several playlists is
 * looked for once.
 */
class CatalogFinder(
    private val source: SourceId,
    private val catalogue: CatalogFacet,
    private val online: () -> Boolean,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val now: () -> Long = System::currentTimeMillis,
) : SongFinder {
    private val known = ConcurrentHashMap<String, Known>()

    @Volatile private var resumeAt = 0L

    private class Known(val track: Track?)

    override suspend fun find(item: ImportItem): Track? {
        for ((i, reading) in Matcher.readings(item).withIndex()) {
            val key = key(reading)
            val before = known[key]
            if (before != null) {
                // Found before: that song. Looked for before and missing: on to the next reading.
                if (before.track != null) return before.track
                continue
            }
            // A guessed reading other than the first is asked about briefly.
            val found = linked(reading) ?: catalogued(reading, if (i == 0) Int.MAX_VALUE else 2)
            known[key] = Known(found)
            if (found != null) return found
        }
        return null
    }

    /** The song a YouTube link leads to, if it's the song the file names beside it. */
    private suspend fun linked(reading: ImportItem): Track? {
        val id = reading.youtubeId ?: return null
        val track = patiently { catalogue.track(SourceRef(source, id)) } ?: return null
        // The catalogue's own song for that video, and the one the file names: never another.
        if (YouTubeLinks.idOf(track) != id) return null
        return track.takeIf { Matcher.confirms(reading, it) }
    }

    /** The catalogue's songs, asked [questions] at most of [Matcher.queries]. */
    private suspend fun catalogued(reading: ImportItem, questions: Int): Track? {
        for (query in Matcher.queries(reading).take(questions)) {
            val songs = patiently { catalogue.search(SearchQuery(query, limit = RESULTS, kinds = setOf(SearchKind.TRACKS))) }?.tracks ?: continue
            Matcher.pick(reading, songs)?.let { return it }
        }
        return null
    }

    /**
     * [call], asked again when its answer was lost: a wait between, doubling. Refused for asking too
     * fast, everyone waits as long as the service says. No connection, or a service that answers none
     * of [ATTEMPTS] tries, stops the import, keeping what's done: going on, every song would wait out
     * its own tries and come back missing. A request the service refuses as such (a 4xx), or a song it
     * doesn't have, is just this question unanswered.
     */
    private suspend fun <T> patiently(call: suspend () -> Outcome<T>): T? {
        var wait = FIRST_WAIT_MS
        for (attempt in 1..ATTEMPTS) {
            val paused = resumeAt - now()
            if (paused > 0) sleep(paused)
            when (val r = call()) {
                is Outcome.Success -> return r.value
                is Outcome.Failure -> when (val e = r.error) {
                    is PodiumError.RateLimited -> resumeAt = maxOf(resumeAt, now() + (e.retryAfterMillis ?: wait))
                    PodiumError.Offline -> throw NoConnection()
                    is PodiumError.Network -> {
                        if (!online()) throw NoConnection()
                        if (attempt == ATTEMPTS) throw NoConnection(unanswered = true)
                        sleep(wait)
                    }
                    is PodiumError.Server -> {
                        if (e.httpStatus in 400..499 || attempt == ATTEMPTS) return null
                        sleep(wait)
                    }
                    is PodiumError.Unexpected -> {
                        if (attempt == ATTEMPTS) return null
                        sleep(wait)
                    }
                    else -> return null
                }
            }
            wait *= 2
        }
        return null
    }

    /**
     * One reading's question, the same however a file spaced or cased it. A link is part of it, not all
     * of it (Podium's change): the same link beside other words may be stale, and is asked about again.
     */
    private fun key(r: ImportItem): String =
        "yt:${r.youtubeId.orEmpty()}|" +
            listOf(r.title, r.artists.joinToString(","), r.album.orEmpty(), (r.durationMs?.div(5_000)).toString(), r.explicit.toString())
                .joinToString("|") { it.trim().lowercase().replace(SPACES, " ") }

    private companion object {
        const val ATTEMPTS = 4
        const val FIRST_WAIT_MS = 800L
        const val RESULTS = 10
        val SPACES = Regex("""\s+""")
    }
}
