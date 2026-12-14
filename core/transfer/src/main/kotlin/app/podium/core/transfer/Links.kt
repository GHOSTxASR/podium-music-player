// After AETHER's readLink (app/src/main/kotlin/app/aether/transfer/Transfer.kt, GPL-3.0), for Podium's playlist
// import (D-114): Spotify's links only (AETHER read Apple Music's too), and the asking left to the app.
package app.podium.core.transfer

/** A public page as it was fetched. */
sealed interface Page {
    /** The page, and the address it came from once redirects were followed. */
    data class Ok(val html: String, val at: String) : Page

    /** Nothing at that address (a 404 or a 410). */
    data object Missing : Page

    /** No answer, or one that couldn't be read. */
    data object Unreachable : Page
}

/** A playlist by its link: a public Spotify playlist, read from the page Spotify serves anyone. */
object Links {
    /** Reads the playlist [text] links to, asking [fetch] for pages. */
    suspend fun read(text: String, fetch: suspend (String) -> Page): ImportRead {
        var input = text.trim()
        if (input.isEmpty()) return ImportRead.Failed(PASTE)
        if (SpotifyLink.isShortLink(input)) {
            val page = fetch(input) as? Page.Ok ?: return ImportRead.Failed(UNREACHABLE)
            // Followed to the playlist, or to a page that names it inside.
            input = if (SpotifyLink.playlistId(page.at) != null) page.at
            else NAMED_PLAYLIST.find(page.html)?.value?.let { "https://$it" } ?: page.at
        }
        SpotifyLink.playlistId(input)?.let { id ->
            return when (val page = fetch(SpotifyLink.embedUrl(id))) {
                is Page.Ok -> SpotifyLink.read(page.html, id)
                Page.Missing -> ImportRead.Failed("Spotify has no public playlist at that link. A private one can come in Spotify's data download: choose it from a file.")
                Page.Unreachable -> ImportRead.Failed(UNREACHABLE)
            }
        }
        return ImportRead.Failed(
            if (SpotifyLink.isSpotify(input)) "That's a Spotify link, but not to a playlist. Paste a playlist's link." else PASTE,
        )
    }

    private const val PASTE = "Paste the link to a public Spotify playlist."
    private const val UNREACHABLE = "Podium couldn't reach Spotify. Check the connection, then try again."
    private val NAMED_PLAYLIST = Regex("""open\.spotify\.com/playlist/[A-Za-z0-9]{22}""")
}
