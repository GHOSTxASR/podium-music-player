package app.podium.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Android half of playlist import and export (D-114): what it asks, and what it names files. */
class PlaylistTransferTest {
    @Test fun `a link import asks Spotify's own hosts, over https, and nothing else`() {
        assertTrue(PlaylistTransfer.spotifyHost("https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M"))
        assertTrue(PlaylistTransfer.spotifyHost("https://spotify.link/abc"))
        assertTrue(PlaylistTransfer.spotifyHost("https://spotify.app.link/abc?_p=x"))
        assertTrue(PlaylistTransfer.spotifyHost("https://spoti.fi/abc"))
        assertFalse(PlaylistTransfer.spotifyHost("http://open.spotify.com/playlist/x"))
        assertFalse(PlaylistTransfer.spotifyHost("https://open.spotify.com.example.net/playlist/x"))
        assertFalse(PlaylistTransfer.spotifyHost("https://notspotify.com/playlist/x"))
        assertFalse(PlaylistTransfer.spotifyHost("https://example.app.link/x"))
    }

    @Test fun `an exported file is named for its playlist, with nothing a file system refuses`() {
        assertEquals("Road  Trip.m3u8", PlaylistTransfer.exportName("Road/ Trip", ExportFormat.M3U))
        assertEquals("Playlist.csv", PlaylistTransfer.exportName("  :*? ", ExportFormat.CSV))
        assertEquals("Chill.csv", PlaylistTransfer.exportName("Chill", ExportFormat.CSV))
    }
}
