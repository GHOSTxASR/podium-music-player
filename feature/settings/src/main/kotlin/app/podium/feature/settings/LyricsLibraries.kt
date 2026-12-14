package app.podium.feature.settings

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.interaction.rememberFocusListState
import app.podium.core.interaction.rememberPodiumHaptics

/** A lyrics library the listener can turn on or off (D-116): its id, and its name as Settings shows it. */
data class LyricsLibraryChoice(val id: String, val name: String)

/** "All on", "5 of 7 on", "All off": the Settings row's summary of [libraries]. */
fun lyricsLibrariesSummary(libraries: List<LyricsLibraryChoice>, off: Set<String>): String {
    val on = libraries.count { it.id !in off }
    return when (on) {
        libraries.size -> "All on"
        0 -> "All off"
        else -> "$on of ${libraries.size} on"
    }
}

/**
 * Settings ▸ Lyrics libraries (D-116): each library online lyrics ask, in the order its answer is
 * preferred, on or off. All are asked at once and the best answer kept; the words are written by each
 * library's community.
 */
@Composable
fun LyricsLibrariesScreen(repository: DeviceSettingsRepository, libraries: List<LyricsLibraryChoice>) {
    val off by repository.lyricsLibrariesOff.collectAsStateWithLifecycle()
    val haptics = rememberPodiumHaptics()
    val focus = rememberFocusListState("lyrics-libraries")
    // The last row is the libraries' credit, not a choice.
    val rows: List<LyricsLibraryChoice?> = libraries + null
    val activate: (Int) -> Unit = { i ->
        val library = rows[i]
        if (library == null) {
            haptics.reject()
        } else {
            val on = library.id in off
            haptics.toggle(on = on)
            repository.setLyricsLibrary(library.id, on)
        }
    }
    ListInputEffect(focus, onActivate = activate)
    FocusList(
        items = rows,
        state = focus,
        key = { it?.id ?: "credit" },
        contentPadding = LocalScreenInsets.current.listPadding(),
        onActivate = activate,
        preview = { MenuPreview.Instrument },
        modifier = Modifier.fillMaxSize(),
    ) { library, _, focused ->
        if (library == null) {
            MenuRow("Lyrics are written by each library's community", focused, enabled = false, showChevron = false)
        } else {
            MenuRow(library.name, focused, value = if (library.id in off) "Off" else "On", showChevron = false)
        }
    }
}
