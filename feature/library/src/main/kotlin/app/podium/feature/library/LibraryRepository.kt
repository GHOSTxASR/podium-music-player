package app.podium.feature.library

import app.podium.core.model.AlbumId
import app.podium.core.model.ArtistId
import app.podium.core.model.LibrarySort
import app.podium.core.model.Track
import app.podium.sources.api.CapabilityAction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull

/** The library as screens see it: merged across sources, provider-neutral. */
sealed interface LibraryState {
    data object Loading : LibraryState
    data class Ready(val tracks: List<Track>) : LibraryState
}

/** A source that needs the user before it can contribute (e.g. a permission). Rendered generically. */
data class SourceAction(val sourceName: String, val note: String, val action: CapabilityAction)

/** Local library search results: songs, albums and artists matching what the listener typed. */
data class LocalSearchResults(
    val tracks: List<Track> = emptyList(),
    val albums: List<LibraryAlbum> = emptyList(),
    val artists: List<LibraryArtist> = emptyList(),
) {
    val isEmpty: Boolean get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty()
}

/**
 * The library for screens. Albums and artists default to being derived from [songs] in memory
 * ([LibraryIndex]); the app's repository answers them from the library database (D-31).
 * Album and artist streams emit nothing until the library has loaded.
 */
interface LibraryRepository {
    val songs: StateFlow<LibraryState>
    val pendingActions: StateFlow<List<SourceAction>>

    /** Pictures of artists, from sources that have them (never album covers standing in). */
    val artistArtwork: StateFlow<Map<ArtistId, String>> get() = NoArtistArtwork

    fun albums(): Flow<List<LibraryAlbum>> = loaded().map { LibraryIndex.albums(it) }

    fun album(id: AlbumId): Flow<AlbumDetail?> = loaded().map { LibraryIndex.album(it, id) }

    fun artists(): Flow<List<LibraryArtist>> = combine(loaded(), artistArtwork) { tracks, images -> LibraryIndex.artists(tracks, images) }

    fun artist(id: ArtistId): Flow<ArtistDetail?> = combine(loaded(), artistArtwork) { tracks, images -> LibraryIndex.artist(tracks, id, images) }

    /**
     * Instant search over the local library: songs, albums and artists matching [query].
     * Accent- and case-insensitive; the app's repository backs songs with SQLite FTS5.
     */
    suspend fun search(query: String): LocalSearchResults {
        val tokens = LibrarySort.searchTokens(query)
        if (tokens.isEmpty()) return LocalSearchResults()
        val tracks = (songs.value as? LibraryState.Ready)?.tracks.orEmpty()
        if (tracks.isEmpty()) return LocalSearchResults()
        return LocalLibrarySearch.matchInMemory(
            tokens = tokens,
            tracks = tracks,
            albums = albums().first(),
            artists = artists().first(),
        )
    }

    private fun loaded(): Flow<List<Track>> = songs.mapNotNull { (it as? LibraryState.Ready)?.tracks }
}

/** Shared local matching & ranking for in-memory fallback and album/artist matching alongside FTS5. */
object LocalLibrarySearch {
    const val MAX_TRACKS = 100
    const val MAX_ALBUMS = 25
    const val MAX_ARTISTS = 25

    fun matchInMemory(
        tokens: List<String>,
        tracks: List<Track>,
        albums: List<LibraryAlbum>,
        artists: List<LibraryArtist>,
        prioritizedTracks: List<Track> = emptyList(),
    ): LocalSearchResults {
        if (tokens.isEmpty()) return LocalSearchResults()
        val seen = prioritizedTracks.mapTo(HashSet()) { it.id }
        val extraTracks = if (prioritizedTracks.size >= MAX_TRACKS) {
            emptyList()
        } else {
            tracks.asSequence()
                .filter { it.id !in seen }
                .mapNotNull { track ->
                    val hay = LibrarySort.foldForSearch("${track.title} ${track.artistDisplay} ${track.album?.title.orEmpty()}")
                    if (tokens.all { it in hay }) scoreText(LibrarySort.foldForSearch(track.title), tokens) to track else null
                }
                .sortedBy { it.first }
                .map { it.second }
                .take(MAX_TRACKS - prioritizedTracks.size)
                .toList()
        }
        val matchedAlbums = albums.asSequence()
            .mapNotNull { album ->
                val titleFold = LibrarySort.foldForSearch(album.title)
                val hay = "$titleFold ${LibrarySort.foldForSearch(album.artist)}"
                if (tokens.all { it in hay }) scoreText(titleFold, tokens) to album else null
            }
            .sortedBy { it.first }
            .map { it.second }
            .take(MAX_ALBUMS)
            .toList()
        val matchedArtists = artists.asSequence()
            .mapNotNull { artist ->
                val nameFold = LibrarySort.foldForSearch(artist.name)
                if (tokens.all { it in nameFold }) scoreText(nameFold, tokens) to artist else null
            }
            .sortedBy { it.first }
            .map { it.second }
            .take(MAX_ARTISTS)
            .toList()
        return LocalSearchResults(
            tracks = (prioritizedTracks + extraTracks).take(MAX_TRACKS),
            albums = matchedAlbums,
            artists = matchedArtists,
        )
    }

    /** Lower score = stronger match: starts with first token (0), word starts with it (1), substring (2). */
    private fun scoreText(folded: String, tokens: List<String>): Int {
        val first = tokens.first()
        return when {
            folded.startsWith(first) -> 0
            folded.contains(" $first") -> 1
            else -> 2
        }
    }
}

private val NoArtistArtwork: StateFlow<Map<ArtistId, String>> = MutableStateFlow(emptyMap())
