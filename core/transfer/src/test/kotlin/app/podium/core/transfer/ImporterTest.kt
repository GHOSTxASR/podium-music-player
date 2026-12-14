package app.podium.core.transfer

import app.podium.core.common.Outcome
import app.podium.core.common.PodiumError
import app.podium.core.model.AlbumId
import app.podium.core.model.ArtistId
import app.podium.core.model.SourceId
import app.podium.core.model.SourceRef
import app.podium.core.model.Track
import app.podium.sources.api.AlbumDetail
import app.podium.sources.api.ArtistDetail
import app.podium.sources.api.CatalogFacet
import app.podium.sources.api.SearchQuery
import app.podium.sources.api.SearchResults
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.nio.file.Files as NioFiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Podium's import (D-114): each playlist written once, songs found in the right world, never doubled. */
class ImporterTest {
    private class Shelf : PlaylistShelf {
        val lists = LinkedHashMap<String, Pair<String, MutableList<Track>>>()
        override suspend fun playlists() = lists.map { (id, v) -> ShelfPlaylist(id, v.first) }
        override suspend fun songs(id: String) = lists[id]?.second.orEmpty()
        override suspend fun create(name: String, tracks: List<Track>): String {
            val id = "p${lists.size + 1}"
            lists[id] = name to tracks.toMutableList()
            return id
        }
        override suspend fun add(id: String, tracks: List<Track>) { lists.getValue(id).second += tracks }
    }

    private class Book : OriginBook {
        val map = HashMap<String, String>()
        override suspend fun owner(origin: String) = map[origin]
        override suspend fun remember(origin: String, playlistId: String) { map[origin] = playlistId }
        override suspend fun of(playlistId: String) = map.filterValues { it == playlistId }.keys.toList()
        override suspend fun prune(alive: Set<String>) { map.values.removeAll { it !in alive } }
    }

    private val phone = listOf(
        song("local:1", "Karma Police", listOf("Radiohead"), durationMs = 264_000),
        song("local:2", "Teardrop", listOf("Massive Attack"), durationMs = 330_000),
        song("local:3", "Jóga", listOf("Björk"), durationMs = 305_000),
    )

    private val m3u = "#EXTM3U\n#PLAYLIST:Evening\n" +
        "#EXTINF:264,Radiohead - Karma Police (Remastered)\n/sdcard/Music/karma.mp3\n" +
        "#EXTINF:330,Massive Attack - Teardrop\n/sdcard/Music/teardrop.mp3\n" +
        "#EXTINF:200,Nobody - Not Here\n/sdcard/Music/nothere.mp3\n"

    @Test fun `a file becomes a playlist of the phone's songs, and the missing are named`() = runTest {
        val shelf = Shelf()
        val importer = Importer(this, { shelf }, { Book() }, { PhoneFinder(phone) }, StandardTestDispatcher(testScheduler))
        importer.start(ImportTarget.LOCAL, "Reading") { M3u.read(m3u, "Evening.m3u8") }
        advanceUntilIdle()
        val done = assertIs<ImportState.Done>(importer.state.value)
        val brought = done.summary.playlists.single()
        assertTrue(brought.created)
        assertEquals(2, brought.added)
        assertEquals(listOf("Nobody – Not Here"), brought.missing)
        assertEquals(listOf("local|1", "local|2"), shelf.lists.getValue(brought.playlistId!!).second.map { it.id.value })
        assertEquals("A new playlist brought in", done.summary.headline)
    }

    @Test fun `the same file again adds nothing and makes no second playlist, even renamed`() = runTest {
        val shelf = Shelf()
        val book = Book()
        val importer = Importer(this, { shelf }, { book }, { PhoneFinder(phone) }, StandardTestDispatcher(testScheduler))
        importer.start(ImportTarget.LOCAL, "Reading") { M3u.read(m3u, "Evening.m3u8") }
        advanceUntilIdle()
        val id = shelf.lists.keys.single()
        shelf.lists[id] = "Renamed" to shelf.lists.getValue(id).second
        importer.start(ImportTarget.LOCAL, "Reading") { M3u.read(m3u, "Evening.m3u8") }
        advanceUntilIdle()
        val again = assertIs<ImportState.Done>(importer.state.value).summary.playlists.single()
        assertEquals(1, shelf.lists.size)
        assertEquals(0, again.added)
        assertEquals(2, again.already)
        assertEquals("Nothing new to bring in", assertIs<ImportState.Done>(importer.state.value).summary.headline)
    }

    @Test fun `Spotify's liked songs come in as a playlist of their own`() = runTest {
        val shelf = Shelf()
        val lib = ImportedLibrary(ImportFormat.SPOTIFY_DATA, emptyList(), liked = listOf(ImportItem("Teardrop", listOf("Massive Attack"))))
        val importer = Importer(this, { shelf }, { Book() }, { PhoneFinder(phone) }, StandardTestDispatcher(testScheduler))
        importer.start(ImportTarget.LOCAL, "Reading") { ImportRead.Ok(lib) }
        advanceUntilIdle()
        assertEquals(listOf(Importer.LIKED_NAME), shelf.lists.values.map { it.first })
    }

    @Test fun `without a world to search, it says how to get one`() = runTest {
        val importer = Importer(this, { Shelf() }, { Book() }, { null }, StandardTestDispatcher(testScheduler))
        importer.start(ImportTarget.ONLINE, "Reading") { M3u.read(m3u, "Evening.m3u8") }
        advanceUntilIdle()
        assertTrue(assertIs<ImportState.Failed>(importer.state.value).reason.contains("Settings"))
    }

    @Test fun `no songs found makes no playlist`() = runTest {
        val shelf = Shelf()
        val importer = Importer(this, { shelf }, { Book() }, { PhoneFinder(emptyList()) }, StandardTestDispatcher(testScheduler))
        importer.start(ImportTarget.LOCAL, "Reading") { M3u.read(m3u, "Evening.m3u8") }
        advanceUntilIdle()
        val summary = assertIs<ImportState.Done>(importer.state.value).summary
        assertTrue(shelf.lists.isEmpty())
        assertNull(summary.playlists.single().playlistId)
        assertEquals("None of the songs were found", summary.headline)
    }

    // --- The catalogue -------------------------------------------------------------------------------

    private class Catalogue(val songs: List<Track>, val fail: ArrayDeque<PodiumError> = ArrayDeque()) : CatalogFacet {
        val asked = ArrayList<String>()
        override suspend fun search(query: SearchQuery): Outcome<SearchResults> {
            asked += query.text
            fail.removeFirstOrNull()?.let { return Outcome.Failure(it) }
            val words = query.text.lowercase()
            return Outcome.Success(SearchResults(tracks = songs.filter { s -> s.title.lowercase().split(' ').any { it in words } }))
        }
        override suspend fun track(ref: SourceRef): Outcome<Track> =
            songs.firstOrNull { it.id.providerKey == ref.providerKey }?.let { Outcome.Success(it) } ?: Outcome.Failure(PodiumError.NotFound("song"))
        override suspend fun album(id: AlbumId): Outcome<AlbumDetail> = Outcome.Failure(PodiumError.NotFound("album"))
        override suspend fun artist(id: ArtistId): Outcome<ArtistDetail> = Outcome.Failure(PodiumError.NotFound("artist"))
    }

    private val online = listOf(
        song("ytm:dQw4w9WgXcQ", "Never Gonna Give You Up", listOf("Rick Astley"), durationMs = 213_000),
        song("ytm:fJ9rUzIMcZQ", "Bohemian Rhapsody", listOf("Queen"), durationMs = 355_000),
    )

    @Test fun `a link is taken when the words beside it agree, and searched for when they don't`() = runTest {
        val catalogue = Catalogue(online)
        val finder = CatalogFinder(SourceId("ytmusic"), catalogue, online = { true }, sleep = {})
        val linked = finder.find(ImportItem("Never Gonna Give You Up", listOf("Rick Astley"), youtubeId = "dQw4w9WgXcQ"))
        assertEquals("ytmusic|dQw4w9WgXcQ", linked?.id?.value)
        assertTrue(catalogue.asked.isEmpty(), "a link that agrees needs no search")
        val stale = finder.find(ImportItem("Bohemian Rhapsody", listOf("Queen"), youtubeId = "dQw4w9WgXcQ"))
        assertEquals("ytmusic|fJ9rUzIMcZQ", stale?.id?.value, "a stale link leads to some other video: the words win")
    }

    @Test fun `asked too fast, every search waits as long as the service says`() = runTest {
        val catalogue = Catalogue(online, ArrayDeque(listOf(PodiumError.RateLimited(5_000))))
        var clock = 0L
        val waits = ArrayList<Long>()
        val finder = CatalogFinder(SourceId("ytmusic"), catalogue, online = { true }, sleep = { waits += it; clock += it }, now = { clock })
        assertEquals("ytmusic|fJ9rUzIMcZQ", finder.find(ImportItem("Bohemian Rhapsody", listOf("Queen")))?.id?.value)
        assertEquals(listOf(5_000L), waits)
    }

    @Test fun `with no connection the import stops, keeping what's done`() = runTest {
        val catalogue = Catalogue(online, ArrayDeque(List(20) { PodiumError.Offline }))
        val shelf = Shelf()
        val finder = CatalogFinder(SourceId("ytmusic"), catalogue, online = { false }, sleep = {})
        val importer = Importer(this, { shelf }, { Book() }, { finder }, StandardTestDispatcher(testScheduler))
        importer.start(ImportTarget.ONLINE, "Reading") { M3u.read(m3u, "Evening.m3u8") }
        advanceUntilIdle()
        val done = assertIs<ImportState.Done>(importer.state.value)
        assertTrue(done.summary.stopped!!.contains("connection"))
        assertTrue(shelf.lists.isEmpty())
    }

    @Test fun `the phone finds its own songs by their words, packaging set aside, and nothing else`() = runTest {
        val finder = PhoneFinder(phone)
        assertEquals("local|1", finder.find(ImportItem("Karma Police - Remastered 2017", listOf("Radiohead")))?.id?.value)
        assertNull(finder.find(ImportItem("Karma Police (Live)", listOf("Radiohead"))), "a live recording is another song")
        assertNull(finder.find(ImportItem("Teardrop", listOf("José González"))), "the same title by someone else is another song")
    }

    // --- Links ---------------------------------------------------------------------------------------

    @Test fun `a short link is followed to its playlist, and a missing one says how else to bring it`() = runTest {
        val asked = ArrayList<String>()
        val missing = Links.read("https://spotify.link/abc") { url ->
            asked += url
            if (url.contains("spotify.link")) Page.Ok("", "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=x") else Page.Missing
        }
        assertEquals(listOf("https://spotify.link/abc", "https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M"), asked)
        assertTrue(assertIs<ImportRead.Failed>(missing).reason.contains("data download"))
        val notPlaylist = Links.read("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC") { Page.Unreachable }
        assertTrue(assertIs<ImportRead.Failed>(notPlaylist).reason.contains("not to a playlist"))
        assertTrue(assertIs<ImportRead.Failed>(Links.read("hello") { Page.Unreachable }).reason.startsWith("Paste"))
    }

    // --- Origins -------------------------------------------------------------------------------------

    @Test fun `origins outlive the app, and forget playlists that are gone`() = runTest {
        val file = NioFiles.createTempFile("origins", ".txt").toFile().also { it.deleteOnExit() }
        Origins(file).remember("spotify:abc", "p1")
        Origins(file).remember("file:chill", "p2")
        val again = Origins(file)
        assertEquals("p1", again.owner("spotify:abc"))
        again.prune(setOf("p2"))
        assertNull(Origins(file).owner("spotify:abc"))
        assertEquals(listOf("file:chill"), Origins(file).of("p2"))
    }
}
