package app.podium.feature.library

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.KeyboardAction
import app.podium.core.designsystem.component.KeyboardAwayOnLeave
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LocalMiniature
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.PaperTextField
import app.podium.core.designsystem.component.SectionHeader
import app.podium.core.designsystem.component.TrackRow
import app.podium.core.designsystem.component.formatDuration
import app.podium.core.designsystem.symbol.PodiumSymbol
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.model.AlbumId
import app.podium.core.model.ArtistId
import app.podium.core.model.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private sealed interface LocalSearchRow {
    data object Field : LocalSearchRow
    data class Section(val title: String) : LocalSearchRow
    data class Song(val track: Track, val index: Int) : LocalSearchRow
    data object MoreSongs : LocalSearchRow
    data class Album(val album: LibraryAlbum) : LocalSearchRow
    data class Artist(val artist: LibraryArtist) : LocalSearchRow
    data class Message(val text: String) : LocalSearchRow
}

/**
 * Music ▸ Search: instant search across the local library (songs via SQLite FTS5, plus matching
 * albums and artists). Follows Online ▸ Search's exact layout and Wheel behaviour: the field sits
 * at the top of the paper, results arrive as you type, and turning the Wheel tucks the keyboard away.
 */
@Composable
fun LocalSearchScreen(
    repository: LibraryRepository,
    onPlay: PlayTracks,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onOpenAlbum: (AlbumId) -> Unit,
    onOpenArtist: (ArtistId) -> Unit,
) {
    val libraryState by repository.songs.collectAsStateWithLifecycle()
    val hasSongs = (libraryState as? LibraryState.Ready)?.tracks?.isNotEmpty() == true
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<LocalSearchResults?>(null) }
    var songsExpanded by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    val fieldFocus = remember { FocusRequester() }
    val menu = songMenu(onPlayNext, onAddToQueue)

    LaunchedEffect(repository, libraryState) {
        snapshotFlow { query.trim() }.distinctUntilChanged().collectLatest { text ->
            songsExpanded = false
            if (text.isEmpty()) {
                results = null
                return@collectLatest
            }
            delay(LOCAL_DEBOUNCE_MS)
            results = repository.search(text)
        }
    }

    // A miniature copy (the previous-column tile) must never take focus or call the keyboard.
    val miniature = LocalMiniature.current
    if (!miniature) {
        // Only a fresh search calls the keyboard; coming back to results leaves the Wheel free.
        LaunchedEffect(Unit) { if (query.isEmpty()) fieldFocus.requestFocus() }
        KeyboardAwayOnLeave()
    }

    val current = results
    val rows = remember(current, songsExpanded, hasSongs, libraryState) {
        buildList {
            add(LocalSearchRow.Field)
            when {
                libraryState is LibraryState.Ready && !hasSongs -> add(LocalSearchRow.Message("No songs in your library yet."))
                current == null -> Unit
                current.isEmpty -> add(LocalSearchRow.Message("Nothing found. Try other words."))
                else -> {
                    if (current.tracks.isNotEmpty()) {
                        add(LocalSearchRow.Section("Songs"))
                        val shown = if (songsExpanded) current.tracks else current.tracks.take(SONGS_PREVIEW)
                        shown.forEachIndexed { index, track -> add(LocalSearchRow.Song(track, index)) }
                        if (current.tracks.size > shown.size) add(LocalSearchRow.MoreSongs)
                    }
                    if (current.albums.isNotEmpty()) {
                        add(LocalSearchRow.Section("Albums"))
                        current.albums.forEach { add(LocalSearchRow.Album(it)) }
                    }
                    if (current.artists.isNotEmpty()) {
                        add(LocalSearchRow.Section("Artists"))
                        current.artists.forEach { add(LocalSearchRow.Artist(it)) }
                    }
                }
            }
        }
    }

    val focus = rememberFocusListState("local-search")
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            LocalSearchRow.Field -> fieldFocus.requestFocus()
            is LocalSearchRow.Song -> current?.let { onPlay(it.tracks, row.index, "Search") }
            LocalSearchRow.MoreSongs -> songsExpanded = true
            is LocalSearchRow.Album -> onOpenAlbum(row.album.id)
            is LocalSearchRow.Artist -> onOpenArtist(row.artist.id)
            else -> Unit
        }
    }
    val longPress: (Int) -> Unit = { i ->
        (rows.getOrNull(i) as? LocalSearchRow.Song)?.let { menu(it.track) }
    }
    ListInputEffect(focus, onActivate = activate, onLongPress = longPress)
    LaunchedEffect(focus) {
        // The Wheel takes over from the keyboard.
        snapshotFlow { focus.focusMoves }.collect { if (it > 0) focusManager.clearFocus() }
    }

    val previewArt = remember(current) { current?.let { LibraryIndex.artwork(it.tracks, limit = 10) }.orEmpty() }
    FocusList(
        items = rows,
        state = focus,
        key = {
            when (it) {
                LocalSearchRow.Field -> "field"
                is LocalSearchRow.Section -> "section:${it.title}"
                is LocalSearchRow.Song -> "song:${it.track.id.value}"
                LocalSearchRow.MoreSongs -> "more"
                is LocalSearchRow.Album -> "album:${it.album.id.value}"
                is LocalSearchRow.Artist -> "artist:${it.artist.id.value}"
                is LocalSearchRow.Message -> "message"
            }
        },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        onLongPress = longPress,
        focusable = { it !is LocalSearchRow.Section && it !is LocalSearchRow.Message },
        preview = { row ->
            when (row) {
                is LocalSearchRow.Song -> MenuPreview.Artwork(listOfNotNull(row.track.artwork?.uri))
                is LocalSearchRow.Album -> MenuPreview.Artwork(listOfNotNull(row.album.artworkUri))
                is LocalSearchRow.Artist -> row.artist.artworkUri?.let { MenuPreview.Artwork(listOf(it), round = true) }
                    ?: MenuPreview.Artwork(row.artist.covers)
                else -> if (previewArt.isNotEmpty()) MenuPreview.Carousel(previewArt) else MenuPreview.Instrument
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            LocalSearchRow.Field -> PaperTextField(
                value = query,
                onChange = { query = it },
                focus = fieldFocus,
                onDone = { focusManager.clearFocus() },
                placeholder = "Songs, artists, albums",
                description = "Search your music",
                action = KeyboardAction.SEARCH,
            )
            is LocalSearchRow.Section -> SectionHeader(row.title)
            is LocalSearchRow.Song -> TrackRow(
                title = row.track.title,
                subtitle = row.track.artistDisplay,
                focused = focused,
                artworkUri = row.track.artwork?.uri,
                trailing = formatDuration(row.track.durationMs),
            )
            LocalSearchRow.MoreSongs -> MenuRow("More songs", focused, leading = PodiumSymbol.More, showChevron = false)
            is LocalSearchRow.Album -> TrackRow(
                title = row.album.title,
                subtitle = row.album.artist,
                focused = focused,
                artworkUri = row.album.artworkUri,
                trailing = row.album.year?.toString(),
            )
            is LocalSearchRow.Artist -> TrackRow(
                title = row.artist.name,
                subtitle = albumCount(row.artist.albumCount),
                focused = focused,
                artworkUri = row.artist.artworkUri,
                trailing = row.artist.trackCount.toString(),
                roundArtwork = true,
            )
            is LocalSearchRow.Message -> SectionHeader(row.text)
        }
    }
}

private const val LOCAL_DEBOUNCE_MS = 40L
private const val SONGS_PREVIEW = 8
