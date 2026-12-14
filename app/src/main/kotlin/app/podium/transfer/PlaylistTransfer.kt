// After AETHER's Transfer (app/src/main/kotlin/app/aether/transfer/Transfer.kt, GPL-3.0): the Android half of
// Podium's playlist import and export (D-114). The reading, finding and writing are in :core:transfer.
package app.podium.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.MediaStore
import android.provider.OpenableColumns
import app.podium.core.model.SourceId
import app.podium.core.model.Track
import app.podium.core.transfer.CatalogFinder
import app.podium.core.transfer.Csv
import app.podium.core.transfer.ImportRead
import app.podium.core.transfer.ImportState
import app.podium.core.transfer.ImportTarget
import app.podium.core.transfer.Importer
import app.podium.core.transfer.Imports
import app.podium.core.transfer.Links
import app.podium.core.transfer.M3u
import app.podium.core.transfer.Origins
import app.podium.core.transfer.Page
import app.podium.core.transfer.PhoneFinder
import app.podium.core.transfer.PlaylistShelf
import app.podium.core.transfer.ShelfPlaylist
import app.podium.core.transfer.SongFinder
import app.podium.feature.library.LibraryRepository
import app.podium.feature.library.LibraryState
import app.podium.feature.library.PlaylistRepository
import app.podium.feature.online.OnlineRepository
import app.podium.sources.api.CatalogFacet
import app.podium.sources.local.LocalTrackMapper
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** How a playlist is written out. */
enum class ExportFormat(val label: String, val mime: String, val extension: String) {
    M3U("As an M3U playlist", "application/vnd.apple.mpegurl", "m3u8"),
    CSV("As a spreadsheet", "text/csv", "csv"),
}

/**
 * Playlists in and out of Podium (D-114). In: a file the listener chooses, or a public Spotify
 * playlist's link, each song found in the world it's going into (D-34): the phone's music for Music ▸
 * Playlists, the online catalogue for ONLINE's playlists. Out: one playlist as an M3U8 or a CSV, to a
 * file the listener chooses.
 *
 * Spotify's pages are asked for as Podium, over https, from Spotify's own hosts only; nothing about
 * the listener goes with the request, and nothing of the answer is logged.
 */
class PlaylistTransfer(
    private val context: Context,
    scope: CoroutineScope,
    private val library: LibraryRepository,
    private val local: PlaylistRepository,
    private val online: OnlineRepository,
    /** The online catalogue to search, and its source; null while there's none. */
    private val catalogue: () -> Pair<SourceId, CatalogFacet>?,
    private val userAgent: String,
) {
    private val localShelf = object : PlaylistShelf {
        override suspend fun playlists() = local.playlists.filterNotNull().first().map { ShelfPlaylist(it.id, it.name) }
        override suspend fun songs(id: String) = local.playlist(id).first()?.entries?.map { it.track }.orEmpty()
        override suspend fun create(name: String, tracks: List<Track>) = local.create(name, tracks.map { it.id })
        override suspend fun add(id: String, tracks: List<Track>) {
            val done = CompletableDeferred<Unit>()
            local.add(id, tracks.map { it.id }) { done.complete(Unit) }
            withTimeoutOrNull(WRITE_WAIT_MS) { done.await() }
        }
    }

    private val onlineShelf = object : PlaylistShelf {
        override suspend fun playlists() = online.playlists.first().map { ShelfPlaylist(it.id, it.name) }
        override suspend fun songs(id: String) = online.playlist(id).first()?.entries?.map { it.track }.orEmpty()
        override suspend fun create(name: String, tracks: List<Track>) = online.createPlaylist(name, tracks)
        override suspend fun add(id: String, tracks: List<Track>) {
            val done = CompletableDeferred<Unit>()
            online.addToPlaylist(id, tracks) { done.complete(Unit) }
            withTimeoutOrNull(WRITE_WAIT_MS) { done.await() }
        }
    }

    private val localOrigins = Origins(File(context.filesDir, "playlist-origins-local.txt"))
    private val onlineOrigins = Origins(File(context.filesDir, "playlist-origins-online.txt"))

    private val importer = Importer(
        scope = scope,
        shelf = { if (it == ImportTarget.LOCAL) localShelf else onlineShelf },
        origins = { if (it == ImportTarget.LOCAL) localOrigins else onlineOrigins },
        finder = ::finder,
    )

    val state: StateFlow<ImportState> = importer.state
    val busy: Boolean get() = importer.busy

    fun importFile(target: ImportTarget, uri: Uri) = importer.start(target, "Reading the file") { readFile(uri) }

    fun importLink(target: ImportTarget, text: String) = importer.start(target, "Asking Spotify for the playlist") { Links.read(text, ::fetch) }

    /** Stops an import: the playlists already written stay; importing again finishes, never doubling. */
    fun stop() = importer.stop()

    /** Puts a finished import's account away. */
    fun dismiss() = importer.dismiss()

    private suspend fun finder(target: ImportTarget): SongFinder? = when (target) {
        ImportTarget.LOCAL -> {
            val songs = withTimeoutOrNull(LIBRARY_WAIT_MS) { library.songs.first { it is LibraryState.Ready } } as? LibraryState.Ready
            // A library that can't be read yet (no leave to read the music) has nothing to find in.
            if (songs == null || (songs.tracks.isEmpty() && library.pendingActions.value.isNotEmpty())) null else PhoneFinder(songs.tracks)
        }
        ImportTarget.ONLINE -> catalogue()?.let { (source, facet) -> CatalogFinder(source, facet, online = ::connected) }
    }

    // --- Reading ---------------------------------------------------------------------------------

    private fun readFile(uri: Uri): ImportRead {
        val name = displayName(uri)
        val scratch = File(context.cacheDir, "import-${System.nanoTime()}.zip")
        return try {
            context.contentResolver.openInputStream(uri)?.use { Imports.read(it, name, scratch) } ?: ImportRead.Failed(CANT_OPEN)
        } catch (e: Exception) {
            ImportRead.Failed(CANT_OPEN)
        } finally {
            scratch.delete()
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment

    /** A public page of Spotify's, asked for as Podium, read to at most [MAX_PAGE_BYTES]; redirects followed by hand, each checked. */
    private suspend fun fetch(url: String): Page = withContext(Dispatchers.IO) {
        // A pasted http address is asked over https: Spotify serves its pages on both.
        var at = if (url.startsWith("http://", ignoreCase = true)) "https://" + url.substring(7) else url
        repeat(MAX_REDIRECTS + 1) {
            if (!spotifyHost(at)) return@withContext Page.Unreachable
            val c = try {
                (URL(at).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    setRequestProperty("User-Agent", userAgent)
                    setRequestProperty("Accept", "text/html,application/xhtml+xml")
                }
            } catch (e: IOException) {
                return@withContext Page.Unreachable
            } catch (e: IllegalArgumentException) {
                return@withContext Page.Unreachable
            }
            try {
                val code = c.responseCode
                when {
                    code in 300..399 -> {
                        val next = c.getHeaderField("Location") ?: return@withContext Page.Unreachable
                        at = URL(URL(at), next).toString()
                    }
                    code == 404 || code == 410 -> return@withContext Page.Missing
                    code !in 200..299 -> return@withContext Page.Unreachable
                    else -> {
                        val bytes = c.inputStream.use { capped(it, MAX_PAGE_BYTES) } ?: return@withContext Page.Unreachable
                        return@withContext Page.Ok(String(bytes, Charsets.UTF_8), at)
                    }
                }
            } catch (e: IOException) {
                return@withContext Page.Unreachable
            } finally {
                c.disconnect()
            }
        }
        Page.Unreachable
    }

    private fun capped(input: InputStream, max: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > max) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun connected(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    // --- Writing out -----------------------------------------------------------------------------

    /** What a playlist's file is called when it's written: its name. */
    fun fileName(name: String, format: ExportFormat): String = exportName(name, format)

    /** Playlist [id] of [target]'s world written to [uri] as [format]; false when it couldn't be. */
    suspend fun export(target: ImportTarget, id: String, format: ExportFormat, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val (name, tracks) = when (target) {
                ImportTarget.LOCAL -> local.playlist(id).first()?.let { it.playlist.name to it.entries.map { e -> e.track } }
                ImportTarget.ONLINE -> online.playlist(id).first()?.let { it.playlist.name to it.entries.map { e -> e.track } }
            } ?: return@runCatching false
            val text = when (format) {
                ExportFormat.M3U -> {
                    val paths = if (target == ImportTarget.LOCAL) filePaths(tracks) else emptyMap()
                    M3u.write(name, tracks) { paths[it.id.value] }
                }
                ExportFormat.CSV -> Csv.write(tracks)
            }
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) } != null
        }.getOrDefault(false)
    }

    /** Where the phone's songs among [tracks] are kept, by their id, so other players can open the M3U. */
    @Suppress("DEPRECATION") // DATA is the path other players open; it's still filled in for reading.
    private fun filePaths(tracks: List<Track>): Map<String, String> {
        val byKey = tracks.filter { it.source.sourceId == LocalTrackMapper.SOURCE_ID }.associateBy { it.source.providerKey }
        val out = HashMap<String, String>()
        for (chunk in byKey.keys.filter { key -> key.all(Char::isDigit) }.chunked(QUERY_CHUNK)) {
            runCatching {
                context.contentResolver.query(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA),
                    "${MediaStore.Audio.Media._ID} IN (${chunk.joinToString(",")})",
                    null,
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val key = c.getLong(0).toString()
                        val path = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                        byKey[key]?.let { out[it.id.value] = path }
                    }
                }
            }
        }
        return out
    }

    internal companion object {
        const val CANT_OPEN = "Podium couldn't open that file. Choose it again, or another one."
        const val MAX_PAGE_BYTES = 4 * 1024 * 1024
        const val MAX_REDIRECTS = 5
        const val TIMEOUT_MS = 15_000
        const val LIBRARY_WAIT_MS = 15_000L
        const val WRITE_WAIT_MS = 10_000L
        const val QUERY_CHUNK = 500
        val UNSAFE = Regex("""[\\/:*?"<>|\u0000-\u001F]""")

        /** [name] as a file name: no characters a file system refuses. */
        fun exportName(name: String, format: ExportFormat): String = "${name.replace(UNSAFE, " ").trim().ifEmpty { "Playlist" }}.${format.extension}"

        /** Spotify's own hosts, and its short links' (the only addresses a link import asks). */
        fun spotifyHost(url: String): Boolean {
            val uri = runCatching { URI(url) }.getOrNull() ?: return false
            if (uri.scheme?.lowercase() != "https") return false
            val host = uri.host?.lowercase() ?: return false
            return host == "spotify.com" || host.endsWith(".spotify.com") || host == "spotify.link" || host.endsWith(".spotify.link") ||
                host == "spoti.fi" || host == "spotify.app.link"
        }
    }
}
