package app.podium.sources.youtubemusic

import app.podium.core.model.MediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

class YouTubeMusicParserTest {

    private fun json(text: String) = Json.parseToJsonElement(text) as JsonObject

    @Test
    fun `search reads every kind, keeps videos apart from songs and skips profiles`() {
        val page = YouTubeMusicParser.search(json(Fixtures.searchAll))
        val songs = page.items.filterIsInstance<YtmSong>()
        val song = songs.single { it.videoId == "aaaaaaaaaa1" }
        assertEquals("First Light", song.title)
        assertEquals(listOf(YtmRef("Night Owls", "UCnightowls00000000000")), song.artists)
        assertEquals(YtmRef("Dawn", "MPREb_dawn000"), song.album)
        assertEquals(225_000L, song.durationMs)
        assertEquals(MediaKind.SONG, song.kind)
        assertTrue(song.explicit)
        assertEquals(MediaKind.VIDEO, songs.single { it.videoId == "vvvvvvvvvv1" }.kind)
        assertEquals(MediaKind.EPISODE, songs.single { it.videoId == "eeeeeeeeee1" }.kind)
        // The top card is the artist.
        assertEquals("Night Owls", page.items.filterIsInstance<YtmArtist>().single().name)
        val album = page.items.filterIsInstance<YtmAlbum>().single()
        assertEquals(2021, album.year)
        assertEquals("Album", album.type)
        val playlist = page.items.filterIsInstance<YtmPlaylist>().single()
        assertEquals("PLowls0001", playlist.playlistId)
        assertEquals(42, playlist.trackCount)
        assertEquals("Someone", playlist.author)
        // A user's profile is not music to browse.
        assertTrue(page.items.none { it is YtmArtist && it.name == "owlfan" })
        assertEquals("SONGS-PARAMS", page.filters["songs"])
        assertEquals("CP-PARAMS", page.filters["community playlists"])
    }

    @Test
    fun `typed song search reads the shelf and its continuation`() {
        val page = YouTubeMusicParser.search(json(Fixtures.searchSongs))
        assertEquals(listOf("aaaaaaaaaa1", "aaaaaaaaaa2"), page.items.map { (it as YtmSong).videoId })
        assertEquals(YouTubeMusicClient.Continuation("SONGS-TOKEN-1", inBody = false), page.continuation)
        val more = YouTubeMusicParser.searchContinuation(json(Fixtures.searchSongsMore), YouTubeMusicParser.Hint.SONG)
        assertEquals("aaaaaaaaaa3", (more.items.single() as YtmSong).videoId)
        assertNull(more.continuation)
    }

    @Test
    fun `an empty search says so`() {
        val page = YouTubeMusicParser.search(json(Fixtures.searchNothing))
        assertTrue(page.noResults)
        assertTrue(page.items.isEmpty())
    }

    @Test
    fun `home shelves keep their titles and skip shelves that hold nothing`() {
        val page = YouTubeMusicParser.shelves(json(Fixtures.home))
        assertEquals(listOf("Quick picks", "Albums for you"), page.items.map { it.title })
        assertTrue(page.items[0].items.single() is YtmSong)
        assertTrue(page.items[1].items.single() is YtmAlbum)
        assertEquals("HOME-TOKEN", page.continuation?.token)
        val more = YouTubeMusicParser.shelves(json(Fixtures.homeMore))
        assertEquals("Recommended artists", more.items.single().title)
        assertTrue(more.items.single().items.single() is YtmArtist)
    }

    @Test
    fun `an album page reads its header, its songs and their playlist`() {
        val album = assertNotNull(YouTubeMusicParser.collection(json(Fixtures.album), albumPage = true))
        assertEquals("Dawn", album.title)
        assertEquals(2021, album.year)
        assertEquals(listOf(YtmRef("Night Owls", "UCnightowls00000000000")), album.artists)
        assertEquals(2, album.trackCount)
        assertEquals("OLAK5uy_dawn", album.playlistId)
        assertEquals(listOf(1, 2), album.tracks.map { it.trackNumber })
        assertEquals(241_000L, album.tracks[1].durationMs)
        assertFalse(album.tracks[1].playable)
        assertTrue(album.tracks[0].playable)
    }

    @Test
    fun `a playlist page continues with the newer continuation style`() {
        val playlist = assertNotNull(YouTubeMusicParser.collection(json(Fixtures.playlist), albumPage = false))
        assertEquals("Owl songs", playlist.title)
        assertEquals("PLowls0001", playlist.playlistId)
        assertEquals(3, playlist.trackCount)
        assertEquals(2, playlist.tracks.size)
        assertEquals(YouTubeMusicClient.Continuation("PL-TOKEN", inBody = true), playlist.continuation)
        val more = YouTubeMusicParser.songsContinuation(json(Fixtures.playlistMore))
        assertEquals("aaaaaaaaaa3", more.items.single().videoId)
    }

    @Test
    fun `an artist page sorts albums, singles and related artists and finds the radio`() {
        val artist = assertNotNull(YouTubeMusicParser.artist(json(Fixtures.artist)))
        assertEquals("Night Owls", artist.name)
        assertEquals("aaaaaaaaaa1", artist.songs.single().videoId)
        assertEquals("OLAK5uy_allowls", artist.songsPlaylistId)
        assertEquals(listOf("Dawn"), artist.albums.map { it.title })
        assertEquals(listOf("Dusk"), artist.singles.map { it.title })
        assertEquals(listOf("Morning Birds"), artist.related.map { it.name })
        assertEquals("RDEMowls", artist.radioPlaylistId)
        assertEquals("RDAOowls", artist.shufflePlaylistId)
    }

    @Test
    fun `an artist page's mix button that starts from a song is read too`() {
        // Since 2026 the buttons carry a watchEndpoint (a song within the mix) instead of a playlist endpoint.
        val page = Fixtures.artist
            .replace("""{"watchPlaylistEndpoint":{"playlistId":"RDEMowls"}}""", """{"watchEndpoint":{"videoId":"aaaaaaaaaa1","playlistId":"RDEMowls","params":"wAEB"}}""")
            .replace("""{"watchPlaylistEndpoint":{"playlistId":"RDAOowls"}}""", """{"watchEndpoint":{"videoId":"aaaaaaaaaa1","playlistId":"RDAOowls","params":"wAEB8gECGAE%3D"}}""")
        assertTrue("watchPlaylistEndpoint" !in page)
        val artist = assertNotNull(YouTubeMusicParser.artist(json(page)))
        assertEquals("RDEMowls", artist.radioPlaylistId)
        assertEquals("RDAOowls", artist.shufflePlaylistId)
        assertEquals("aaaaaaaaaa1", artist.radioVideoId)
        assertEquals("wAEB", artist.radioParams)
    }

    @Test
    fun `the radio list reads plain and wrapped rows and continues`() {
        val page = YouTubeMusicParser.next(json(Fixtures.radio))
        assertEquals(listOf("aaaaaaaaaa1", "bbbbbbbbbb1"), page.items.map { it.videoId })
        assertEquals(2021, page.items[0].year)
        assertEquals(YtmRef("Dawn", "MPREb_dawn000"), page.items[0].album)
        assertEquals(MediaKind.MUSIC_VIDEO, page.items[1].kind)
        assertEquals(YouTubeMusicClient.Continuation("RADIO-TOKEN", inBody = false), page.continuation)
        val more = YouTubeMusicParser.nextContinuation(json(Fixtures.radioMore))
        assertEquals("Evening Choir", more.items.single().artists.single().name)
    }

    @Test
    fun `library grids skip the create button`() {
        val page = YouTubeMusicParser.library(json(Fixtures.libraryPlaylists))
        assertEquals(listOf("LM", "PLmine0001"), page.items.map { (it as YtmPlaylist).playlistId })
    }

    @Test
    fun `history keeps the service's own grouping`() {
        val history = YouTubeMusicParser.history(json(Fixtures.history))
        assertEquals(listOf("Today", "Yesterday"), history.map { it.period })
    }

    @Test
    fun `the account menu names the signed-in account`() {
        val account = assertNotNull(YouTubeMusicParser.account(json(Fixtures.accountMenu)))
        assertEquals("Listener Name", account.name)
        assertEquals("@listener", account.handle)
    }

    // --- D-80: a song's album and artist pages, however the row links them ---------------------------

    private fun panel(videoId: String, byline: String, menu: String = "[]") = """
        {"playlistPanelVideoRenderer":{"videoId":"$videoId","title":{"runs":[{"text":"Song $videoId"}]},
          "longBylineText":{"runs":$byline},"menu":{"menuRenderer":{"items":$menu}}}}"""

    private fun goTo(text: String, id: String, page: String? = null) =
        """{"menuNavigationItemRenderer":{"text":{"runs":[{"text":"$text"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"$id"""" +
            (page?.let { ""","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"$it"}}""" } ?: "") + "}}}}"

    private fun watchNext(vararg rows: String) =
        json("""{"contents":{"playlistPanelRenderer":{"contents":[${rows.joinToString(",")}]}}}""")

    @Test
    fun `links that don't say which page they open are known by their ids`() {
        val byline = """[{"text":"Night Owls","navigationEndpoint":{"browseEndpoint":{"browseId":"UCnightowls00000000000"}}},${Fixtures.SEP},
            {"text":"Dawn","navigationEndpoint":{"browseEndpoint":{"browseId":"MPREb_dawn000"}}},${Fixtures.SEP},{"text":"2021"}]"""
        val song = YouTubeMusicParser.next(watchNext(panel("aaaaaaaaaa1", byline))).items.single()
        assertEquals(listOf(YtmRef("Night Owls", "UCnightowls00000000000")), song.artists)
        assertEquals(YtmRef("Dawn", "MPREb_dawn000"), song.album)
    }

    @Test
    fun `a line that only names the album and artist takes their pages from the row's menu`() {
        val byline = """[{"text":"Night Owls"},${Fixtures.SEP},{"text":"Dawn"},${Fixtures.SEP},{"text":"2021"}]"""
        val menu = """[${goTo("Go to album", "MPREb_dawn000", "MUSIC_PAGE_TYPE_ALBUM")},${goTo("Go to artist", "UCnightowls00000000000")}]"""
        val song = YouTubeMusicParser.next(watchNext(panel("aaaaaaaaaa1", byline, menu))).items.single()
        assertEquals(listOf(YtmRef("Night Owls", "UCnightowls00000000000")), song.artists)
        assertEquals(YtmRef("Dawn", "MPREb_dawn000"), song.album)
    }

    @Test
    fun `the menu's one artist is never put on a line naming two`() {
        val byline = """[{"text":"Night Owls & Morning Birds"},${Fixtures.SEP},{"text":"3:10"}]"""
        val menu = """[${goTo("Go to album", "MPREb_dawn000")},${goTo("Go to artist", "UCnightowls00000000000")}]"""
        val song = YouTubeMusicParser.next(watchNext(panel("aaaaaaaaaa1", byline, menu))).items.single()
        assertEquals(listOf(YtmRef("Night Owls & Morning Birds")), song.artists)
        assertNull(song.album, "a duration is not an album's name")
    }

    @Test
    fun `a song's own details are found in either version of a paired row`() {
        val linked = """[{"text":"Night Owls","navigationEndpoint":{"browseEndpoint":{"browseId":"UCnightowls00000000000"}}}]"""
        val pair = """{"playlistPanelVideoWrapperRenderer":{"primaryRenderer":${panel("vvvvvvvvvv1", linked)},
            "counterpart":[{"counterpartRenderer":${panel("aaaaaaaaaa1", linked)}}]}}"""
        val answer = watchNext(pair)
        assertEquals("aaaaaaaaaa1", YouTubeMusicParser.watchSong(answer, "aaaaaaaaaa1")?.videoId)
        assertEquals("vvvvvvvvvv1", YouTubeMusicParser.watchSong(answer, "vvvvvvvvvv1")?.videoId)
        assertNull(YouTubeMusicParser.watchSong(answer, "zzzzzzzzzz1"))
    }

    @Test
    fun `unrecognisable answers parse to nothing instead of failing`() {
        assertTrue(YouTubeMusicParser.search(json("{}")).items.isEmpty())
        assertTrue(YouTubeMusicParser.shelves(json("""{"contents":[1,2,"x"]}""")).items.isEmpty())
        assertNull(YouTubeMusicParser.collection(json("""{"contents":{}}"""), albumPage = true))
        assertNull(YouTubeMusicParser.artist(json("{}")))
        assertTrue(YouTubeMusicParser.next(json("""{"contents":"weird"}""")).items.isEmpty())
        assertNull(YouTubeMusicParser.account(json("{}")))
    }

    @Test
    fun `durations parse minutes and hours`() {
        assertEquals(225_000L, YouTubeMusicParser.parseDuration("3:45"))
        assertEquals(3_723_000L, YouTubeMusicParser.parseDuration("1:02:03"))
        assertNull(YouTubeMusicParser.parseDuration("12K views"))
        assertNull(YouTubeMusicParser.parseDuration("3"))
    }

    @Test
    fun `video types map to kinds and never make a video a song`() {
        assertEquals(MediaKind.SONG, YouTubeMusicParser.kindOf("MUSIC_VIDEO_TYPE_ATV", null, YouTubeMusicParser.Hint.NONE))
        assertEquals(MediaKind.MUSIC_VIDEO, YouTubeMusicParser.kindOf("MUSIC_VIDEO_TYPE_OMV", null, YouTubeMusicParser.Hint.SONG))
        assertEquals(MediaKind.VIDEO, YouTubeMusicParser.kindOf("MUSIC_VIDEO_TYPE_UGC", "Song", YouTubeMusicParser.Hint.SONG))
        assertEquals(MediaKind.EPISODE, YouTubeMusicParser.kindOf("MUSIC_VIDEO_TYPE_PODCAST_EPISODE", null, YouTubeMusicParser.Hint.NONE))
        assertEquals(MediaKind.VIDEO, YouTubeMusicParser.kindOf(null, "Video", YouTubeMusicParser.Hint.NONE))
    }

    @Test
    fun `the page configuration gives the client version and visitor id`() {
        assertEquals("1.20261005.01.00" to "CgtWaXNpdG9yMTIz", PageConfigParser.parse(Fixtures.PAGE_HTML))
        assertNull(PageConfigParser.parse("<html>nothing</html>"))
    }

    @Test
    fun `the channel switcher lists the account's channels with the page id to act as each`() {
        val channels = YouTubeMusicParser.channels(json(Fixtures.accountsList))
        assertEquals(listOf("Listener Name", "ishmaboy", "Side Project"), channels.map { it.name })
        // The account's own channel has no page id; a brand channel's comes from its token, or else
        // from the channel half of its data-sync id. A disabled channel can't be chosen.
        assertEquals(listOf(null, "112233445566778899001", "998877665544332211000"), channels.map { it.pageId })
        assertEquals(listOf("@listener", "@ishmaboy", null), channels.map { it.handle })
        assertEquals(listOf(true, false, false), channels.map { it.selected })
        assertEquals("https://yt3.ggpht.com/ishmaboy=s108", channels[1].photo.maxBy { it.width }.url)
        assertTrue(YouTubeMusicParser.channels(json("{}")).isEmpty())
    }

    @Test
    fun `a Google account without a channel of its own can still be chosen (issue #4)`() {
        val channels = YouTubeMusicParser.channels(json(Fixtures.accountsListNoOwnChannel))
        assertEquals(listOf("Listener Name", "ishmaboy"), channels.map { it.name })
        assertEquals(listOf(null, "112233445566778899001"), channels.map { it.pageId })
    }

    @Test
    fun `a playlist made in the account answers with its id, and a change with whether it was taken (D-115)`() {
        assertEquals("PLabc123", YouTubeMusicParser.createdPlaylist(json("""{"playlistId":"PLabc123"}""")))
        assertNull(YouTubeMusicParser.createdPlaylist(json("""{"error":{"code":400}}""")))
        assertTrue(YouTubeMusicParser.edited(json("""{"status":"STATUS_SUCCEEDED","playlistEditResults":[]}""")))
        assertFalse(YouTubeMusicParser.edited(json("""{"status":"STATUS_FAILED"}""")))
        assertFalse(YouTubeMusicParser.edited(json("""{}""")))
    }

    @Test
    fun `only the account's own playlist reads as one it may change (D-115)`() {
        val own = json("""{"header":{"musicEditablePlaylistDetailHeaderRenderer":{"header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Mine"}]}}}}}}""")
        val theirs = json("""{"header":{"musicResponsiveHeaderRenderer":{"title":{"runs":[{"text":"Charts"}]}}}}""")
        assertTrue(YouTubeMusicParser.editable(own))
        assertFalse(YouTubeMusicParser.editable(theirs))
    }
}
