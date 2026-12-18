package app.podium.feature.library

import app.podium.core.model.AlbumId
import app.podium.core.model.AlbumRef
import app.podium.core.model.ArtistCredit
import app.podium.core.model.ArtistId
import app.podium.core.model.LibrarySort
import app.podium.core.model.SourceId
import app.podium.core.model.SourceRef
import app.podium.core.model.Track
import app.podium.core.model.TrackId
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalSearchTest {

    private val local = SourceId("local")

    private fun song(id: String, title: String, artist: String, album: String) = Track(
        id = TrackId.of(local, id),
        source = SourceRef(local, id),
        title = title,
        artists = listOf(ArtistCredit(artist, id = ArtistId.of(local, artist))),
        artistDisplay = artist,
        album = AlbumRef(album, AlbumId.of(local, album)),
    )

    @Test
    fun `matches songs, albums, and artists across accents and preserves prioritized FTS order`() {
        val tracks = listOf(
            song("1", "Café del Mar", "Energy 52", "Ibiza Classics"),
            song("2", "Night Remix", "DJ Café", "Club Mixes"),
            song("3", "Beloved", "Sade", "Lovers Rock"),
        )
        val albums = LibraryIndex.albums(tracks)
        val artists = LibraryIndex.artists(tracks)

        val cafe = LocalLibrarySearch.matchInMemory(
            tokens = LibrarySort.searchTokens("cafe"),
            tracks = tracks,
            albums = albums,
            artists = artists,
            prioritizedTracks = listOf(tracks[0]),
        )
        assertEquals(listOf("Café del Mar", "Night Remix"), cafe.tracks.map { it.title })
        assertEquals(listOf("DJ Café"), cafe.artists.map { it.name })

        // Substring fallback finds mid-word matches ("mix" in "Remix" and "Club Mixes").
        val mix = LocalLibrarySearch.matchInMemory(
            tokens = LibrarySort.searchTokens("mix"),
            tracks = tracks,
            albums = albums,
            artists = artists,
        )
        assertEquals(listOf("Night Remix"), mix.tracks.map { it.title })
        assertEquals(listOf("Club Mixes"), mix.albums.map { it.title })
    }
}
