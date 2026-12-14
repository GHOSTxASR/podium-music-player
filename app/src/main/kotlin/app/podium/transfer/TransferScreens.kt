package app.podium.transfer

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalClipboard
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.KeyboardAwayOnLeave
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LocalMiniature
import app.podium.core.designsystem.component.LocalOverlayHost
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuAction
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MenuSpec
import app.podium.core.designsystem.component.PaperTextField
import app.podium.core.designsystem.component.SectionHeader
import app.podium.core.designsystem.component.TrackRow
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.interaction.rememberPodiumHaptics
import app.podium.core.transfer.Brought
import app.podium.core.transfer.ImportState
import app.podium.core.transfer.ImportTarget
import kotlinx.coroutines.launch

private sealed interface ImportRow {
    val key: String
    val focusable: Boolean get() = true

    data class Note(val text: String, override val key: String) : ImportRow { override val focusable get() = false }
    data object FromFile : ImportRow { override val key = "file" }
    data object FromLink : ImportRow { override val key = "link" }
    data class Progress(val title: String, val detail: String) : ImportRow { override val key = "progress" }
    data object Stop : ImportRow { override val key = "stop" }
    data class Playlist(val brought: Brought, val index: Int) : ImportRow { override val key = "brought:$index" }
    data class Missing(val label: String, override val key: String) : ImportRow
    data object Finish : ImportRow { override val key = "finish" }
    data object Again : ImportRow { override val key = "again" }
}

/**
 * Import a playlist (D-114), for Music ▸ Playlists ([ImportTarget.LOCAL]) or ONLINE's playlists: from a
 * file or a Spotify link; then, while it runs, how far it has got (Stop keeps what's done); then what
 * came in, each playlist to open, and the songs that weren't found. One import at a time: this screen
 * shows the one that's running, whichever list it was started from.
 */
@Composable
fun ImportPlaylistScreen(
    transfer: PlaylistTransfer,
    target: ImportTarget,
    onLink: () -> Unit,
    onOpen: (target: ImportTarget, id: String, name: String) -> Unit,
    onClose: () -> Unit,
) {
    val state by transfer.state.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) transfer.importFile(target, uri)
    }
    val shown = state
    val doneTarget = (shown as? ImportState.Done)?.target ?: target
    val rows = remember(shown, target) { importRows(shown, target) }
    val focus = rememberFocusListState("import:${target.name}")
    // A new stage of the import starts at its first row that can be chosen.
    LaunchedEffect(shown::class) {
        val first = rows.indexOfFirst { it.focusable }
        if (first >= 0) focus.focus(first)
    }
    val activate: (Int) -> Unit = { i ->
        when (val row = rows.getOrNull(i)) {
            ImportRow.FromFile -> pick.launch(arrayOf("*/*"))
            ImportRow.FromLink -> onLink()
            ImportRow.Stop -> transfer.stop()
            is ImportRow.Playlist -> row.brought.playlistId?.let { onOpen(doneTarget, it, row.brought.name) }
            ImportRow.Finish -> {
                transfer.dismiss()
                onClose()
            }
            ImportRow.Again -> transfer.dismiss()
            else -> Unit
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { it.key },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        focusable = { it.focusable },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            is ImportRow.Note -> SectionHeader(row.text)
            ImportRow.FromFile -> TrackRow("From a file", "M3U, CSV, a list of songs, or Spotify's data download", focused, null)
            ImportRow.FromLink -> TrackRow("From a Spotify link", "A public playlist, up to its first 100 songs", focused, null)
            is ImportRow.Progress -> TrackRow(row.title, row.detail, focused, null)
            ImportRow.Stop -> MenuRow("Stop", focused, showChevron = false)
            is ImportRow.Playlist -> TrackRow(row.brought.name, broughtLine(row.brought), focused, null)
            is ImportRow.Missing -> MenuRow(row.label, focused, showChevron = false)
            ImportRow.Finish -> MenuRow("Done", focused, showChevron = false)
            ImportRow.Again -> MenuRow("Try again", focused, showChevron = false)
        }
    }
}

private fun importRows(state: ImportState, target: ImportTarget): List<ImportRow> = buildList {
    when (state) {
        ImportState.Idle -> {
            add(ImportRow.FromFile)
            add(ImportRow.FromLink)
            add(
                ImportRow.Note(
                    if (target == ImportTarget.LOCAL) "Each song is found among the music on this phone. Songs already in a playlist aren't added twice."
                    else "Each song is found online. Songs already in a playlist aren't added twice.",
                    "about",
                ),
            )
        }
        is ImportState.Reading -> {
            add(ImportRow.Progress(state.what, "Just a moment"))
            add(ImportRow.Stop)
        }
        is ImportState.Finding -> {
            add(
                ImportRow.Progress(
                    if (state.of > 1) "Finding songs for “${state.playlist}”, ${state.index} of ${state.of}" else "Finding songs for “${state.playlist}”",
                    "${state.done} of ${state.total} songs looked for",
                ),
            )
            add(ImportRow.Stop)
            add(ImportRow.Note("Leave this screen if you like: the import carries on, and Stop keeps what's done.", "about"))
        }
        is ImportState.Done -> {
            add(ImportRow.Note(state.summary.headline + ".", "headline"))
            state.summary.stopped?.let { add(ImportRow.Note(it, "stopped")) }
            state.summary.playlists.forEachIndexed { i, b -> add(ImportRow.Playlist(b, i)) }
            add(ImportRow.Finish)
            state.summary.playlists.forEachIndexed { i, b ->
                if (b.missing.isNotEmpty()) {
                    add(ImportRow.Note("Not found for “${b.name}”", "missing-head:$i"))
                    b.missing.take(MAX_MISSING_SHOWN).forEachIndexed { j, label -> add(ImportRow.Missing(label, "missing:$i:$j")) }
                    if (b.missing.size > MAX_MISSING_SHOWN) add(ImportRow.Note("And ${b.missing.size - MAX_MISSING_SHOWN} more", "missing-more:$i"))
                }
            }
        }
        is ImportState.Failed -> {
            add(ImportRow.Note(state.reason, "reason"))
            add(ImportRow.Again)
        }
    }
}

private fun broughtLine(b: Brought): String {
    val parts = buildList {
        when {
            b.playlistId == null -> add("None of its songs were found")
            b.created -> add(songs(b.added) + " brought in")
            b.added > 0 -> add(songs(b.added) + " added")
            else -> add("Already had all " + songs(b.already))
        }
        if (b.playlistId != null && b.missing.isNotEmpty()) add("${b.missing.size} not found")
        if (b.partial) add("Spotify shared only the first 100")
    }
    return parts.joinToString(". ")
}

private fun songs(n: Int) = if (n == 1) "1 song" else "$n songs"

/**
 * A Spotify link, pasted or typed (D-114). Center on Import, or the keyboard's Done, starts the import
 * and goes back to its progress.
 */
@Composable
fun ImportLinkScreen(transfer: PlaylistTransfer, target: ImportTarget, onStarted: () -> Unit) {
    var link by rememberSaveable { mutableStateOf("") }
    val fieldFocus = remember { FocusRequester() }
    val haptics = rememberPodiumHaptics()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val start: () -> Unit = {
        if (link.isBlank()) {
            haptics.reject()
        } else {
            haptics.confirm()
            transfer.importLink(target, link)
            onStarted()
        }
    }
    val paste: () -> Unit = {
        scope.launch {
            val pasted = runCatching { clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() }.getOrNull()
            if (pasted.isNullOrBlank()) haptics.reject() else {
                link = pasted.trim().take(MAX_LINK)
                haptics.confirm()
            }
        }
    }
    val rows = listOf("field", "paste", "import", "about")
    val focus = rememberFocusListState("import-link")
    if (!LocalMiniature.current) {
        LaunchedEffect(Unit) {
            runCatching { fieldFocus.requestFocus() }
            focus.focus(1)
        }
        KeyboardAwayOnLeave()
    }
    val activate: (Int) -> Unit = { i ->
        when (rows.getOrNull(i)) {
            "field" -> fieldFocus.requestFocus()
            "paste" -> paste()
            "import" -> start()
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { it },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        focusable = { it == "paste" || it == "import" },
        modifier = Modifier.fillMaxSize(),
    ) { row, _, focused ->
        when (row) {
            "field" -> PaperTextField(link, { link = it.take(MAX_LINK) }, fieldFocus, start, placeholder = "https://open.spotify.com/playlist/…", description = "Playlist link")
            "paste" -> MenuRow("Paste", focused, showChevron = false)
            "import" -> MenuRow("Import", focused, enabled = link.isNotBlank(), showChevron = false)
            else -> SectionHeader("In Spotify, open the playlist, choose Share, then Copy link. The playlist must be public.")
        }
    }
}

/**
 * Export playlist (D-114): a menu of the ways to write it, then the system's own picker for where.
 * Returns what a playlist screen calls with the playlist's world, id and name.
 */
@Composable
fun rememberPlaylistExport(transfer: PlaylistTransfer): (ImportTarget, String, String) -> Unit {
    val overlay = LocalOverlayHost.current
    val haptics = rememberPodiumHaptics()
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Triple<ImportTarget, String, String>?>(null) }
    val latest by rememberUpdatedState(pending)
    fun written(format: ExportFormat, uri: Uri?) {
        val (target, id, name) = latest ?: return
        pending = null
        if (uri == null) return
        scope.launch {
            if (transfer.export(target, id, format, uri)) {
                haptics.confirm()
            } else {
                haptics.reject()
                overlay.show(MenuSpec("“$name” couldn't be written there. Export it again and choose another place.", listOf(MenuAction("OK") {})))
            }
        }
    }
    val m3u = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.M3U.mime)) { written(ExportFormat.M3U, it) }
    val csv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.CSV.mime)) { written(ExportFormat.CSV, it) }
    return remember(transfer, overlay) {
        { target, id, name ->
            overlay.show(
                MenuSpec(
                    "Export “$name”",
                    listOf(
                        MenuAction(ExportFormat.M3U.label, note = "For other players") {
                            pending = Triple(target, id, name)
                            m3u.launch(transfer.fileName(name, ExportFormat.M3U))
                        },
                        MenuAction(ExportFormat.CSV.label, note = "CSV") {
                            pending = Triple(target, id, name)
                            csv.launch(transfer.fileName(name, ExportFormat.CSV))
                        },
                    ),
                ),
            )
        }
    }
}

private const val MAX_MISSING_SHOWN = 200
private const val MAX_LINK = 2_000
