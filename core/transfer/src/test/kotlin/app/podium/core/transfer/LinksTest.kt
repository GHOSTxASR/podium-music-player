// AETHER's LinksTest (core/transfer/src/test/kotlin/app/aether/core/transfer/LinksTest.kt, GPL-3.0), without
// its Apple Music tests (Podium reads Spotify's links only).
package app.podium.core.transfer

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Public playlists by their links, read from the pages Spotify serves to anyone (the
 * shapes as fetched by AETHER, as itself, on 2026-11-16).
 */
class LinksTest {
    private fun ok(r: ImportRead): ImportedPlaylist = assertIs<ImportRead.Ok>(r, (r as? ImportRead.Failed)?.reason).library.playlists.single()
    private val nbsp = Char(0x00A0)

    @Test fun `a Spotify playlist is found in every shape of link people paste`() {
        val id = "37i9dQZF1DXcBWIGoYBM5M"
        for (link in listOf(
            "https://open.spotify.com/playlist/$id?si=abc123",
            "https://open.spotify.com/intl-de/playlist/$id",
            "https://open.spotify.com/embed/playlist/$id",
            "spotify:playlist:$id",
            id,
            "  https://open.spotify.com/playlist/$id  ",
        )) assertEquals(id, SpotifyLink.playlistId(link), link)
        assertNull(SpotifyLink.playlistId("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"))
        assertNull(SpotifyLink.playlistId("https://evil.example/playlist/$id"))
        assertTrue(SpotifyLink.isShortLink("https://spotify.link/AbCdEf"))
    }

    private fun embed(rows: List<String>, escaped: Boolean = false): String {
        val data = """{"props":{"pageProps":{"state":{"data":{"entity":{"type":"playlist","uri":"spotify:playlist:37i9dQZF1DXcBWIGoYBM5M","name":"Today’s Top Hits","title":"Today’s Top Hits","subtitle":"Spotify","trackList":[${rows.joinToString(",")}]}}}}}}"""
        val body = if (escaped) data.replace("\"", "&quot;") else data
        return """<html><head><script id="__NEXT_DATA__" type="application/json" nonce="x">$body</script></head></html>"""
    }

    private fun row(id: Int, title: String, subtitle: String, explicit: Boolean = false, ms: Long = 200_000) =
        """{"uri":"spotify:track:${id.toString().padStart(22, 'a')}","title":"$title","subtitle":"$subtitle","isExplicit":$explicit,"duration":$ms,"entityType":"track"}"""

    @Test fun `a Spotify playlist's songs, in the playlist's order, each once`() {
        val p = ok(SpotifyLink.read(embed(listOf(
            row(1, "BbY WOW", "KAROL G,${nbsp}Judeline,${nbsp}rusowsky", ms = 225_834),
            row(2, "Housewife", "Tate McRae", explicit = true),
            row(3, "Tyler's", "Tyler, The Creator"),
            row(1, "BbY WOW", "KAROL G"),
        )), "37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals("Today’s Top Hits", p.name)
        // LastWave's walk turned a playlist round; this one keeps its order.
        assertEquals(listOf("BbY WOW", "Housewife", "Tyler's"), p.items.map { it.title })
        assertEquals(listOf("KAROL G", "Judeline", "rusowsky"), p.items[0].artists)
        assertEquals(listOf("Tyler, The Creator"), p.items[2].artists, "a name with a plain comma in it stays whole")
        assertEquals(225_834L, p.items[0].durationMs)
        assertEquals(true, p.items[1].explicit)
        assertEquals("spotify:37i9dQZF1DXcBWIGoYBM5M", p.origin)
        assertFalse(p.partial)
    }

    @Test fun `a page whose data is HTML-escaped still reads, and the first hundred are said to be part`() {
        val p = ok(SpotifyLink.read(embed((1..100).map { row(it, "Song $it", "Artist") }, escaped = true), "37i9dQZF1DXcBWIGoYBM5M"))
        assertEquals(100, p.items.size)
        assertTrue(p.partial, "the embed page stops at a hundred")
    }

    @Test fun `a private or missing playlist says so`() {
        assertIs<ImportRead.Failed>(SpotifyLink.read("<html>nothing</html>", "x"))
        assertIs<ImportRead.Failed>(SpotifyLink.read(embed(emptyList()), "x"))
    }
}
