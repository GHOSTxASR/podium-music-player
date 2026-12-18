package app.podium.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

class LibrarySortTest {

    private val local = SourceId("local")

    private fun track(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String? = null,
        year: Int? = null,
        addedAtMs: Long? = null,
        trackNumber: Int? = null,
    ) = Track(
        id = TrackId.of(local, id),
        source = SourceRef(local, id),
        title = title,
        artists = listOf(ArtistCredit(artist)),
        artistDisplay = artist,
        album = album?.let { AlbumRef(it) },
        releaseDate = year?.let { PartialDate(it) },
        trackNumber = trackNumber,
        addedAtMs = addedAtMs,
    )

    @Test
    fun `sorts by title A-Z and Z-A ignoring accents and leading articles`() {
        val tracks = listOf(
            track("1", "The Zebra"),
            track("2", "Éclair"),
            track("3", "Apple"),
        )
        assertEquals(listOf("Apple", "Éclair", "The Zebra"), LibrarySort.sortTracks(tracks, SongSortOrder.TITLE_ASC).map { it.title })
        assertEquals(listOf("The Zebra", "Éclair", "Apple"), LibrarySort.sortTracks(tracks, SongSortOrder.TITLE_DESC).map { it.title })
    }

    @Test
    fun `sorts by recently added and oldest added with unknown dates last`() {
        val tracks = listOf(
            track("1", "Older", addedAtMs = 1_000L),
            track("2", "Unknown", addedAtMs = null),
            track("3", "Newest", addedAtMs = 3_000L),
            track("4", "Middle", addedAtMs = 2_000L),
        )
        assertEquals(
            listOf("Newest", "Middle", "Older", "Unknown"),
            LibrarySort.sortTracks(tracks, SongSortOrder.RECENTLY_ADDED).map { it.title },
        )
        assertEquals(
            listOf("Older", "Middle", "Newest", "Unknown"),
            LibrarySort.sortTracks(tracks, SongSortOrder.OLDEST_ADDED).map { it.title },
        )
    }

    @Test
    fun `sorts by artist, album, and year`() {
        val tracks = listOf(
            track("1", "Song B", artist = "The Beatles", album = "Revolver", year = 1966, trackNumber = 2),
            track("2", "Song A", artist = "The Beatles", album = "Revolver", year = 1966, trackNumber = 1),
            track("3", "Alpha", artist = "Adele", album = "30", year = 2021),
            track("4", "No Year", artist = "Zara", album = null, year = null),
        )
        assertEquals(
            listOf("Alpha", "Song A", "Song B", "No Year"),
            LibrarySort.sortTracks(tracks, SongSortOrder.ARTIST_ASC).map { it.title },
        )
        assertEquals(
            listOf("Alpha", "Song A", "Song B", "No Year"),
            LibrarySort.sortTracks(tracks, SongSortOrder.ALBUM_ASC).map { it.title },
        )
        assertEquals(
            listOf("Alpha", "Song A", "Song B", "No Year"),
            LibrarySort.sortTracks(tracks, SongSortOrder.YEAR_DESC).map { it.title },
        )
    }

    @Test
    fun `searchTokens strips accents and punctuation`() {
        assertEquals(listOf("cancion", "de", "otono"), LibrarySort.searchTokens("  Canción de Otoño! "))
    }
}
