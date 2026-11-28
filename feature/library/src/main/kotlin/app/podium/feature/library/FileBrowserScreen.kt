package app.podium.feature.library

import android.os.Environment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.podium.core.designsystem.component.FocusList
import app.podium.core.designsystem.component.ListInputEffect
import app.podium.core.designsystem.component.LoadingScreen
import app.podium.core.designsystem.component.LocalOverlayHost
import app.podium.core.designsystem.component.LocalScreenInsets
import app.podium.core.designsystem.component.MenuAction
import app.podium.core.designsystem.component.MenuPreview
import app.podium.core.designsystem.component.MenuRow
import app.podium.core.designsystem.component.MenuSpec
import app.podium.core.designsystem.component.MessageState
import app.podium.core.designsystem.symbol.PodiumSymbol
import app.podium.core.interaction.rememberFocusListState
import java.io.File
import java.util.Comparator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Extensiones de audio que Podium reconoce. */
private val audioExtensions = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "wma")

private fun File.isAudio(): Boolean = extension.lowercase() in audioExtensions

/** Criterio de ordenamiento del explorador. */
private enum class SortCriterion { Name, Type, Date, Size }

/** Dirección del ordenamiento. */
private enum class SortDirection { Ascending, Descending }

/** Una fila del explorador: el orden, una carpeta, o un archivo de audio. */
private sealed interface BrowserItem {
    data object Sort : BrowserItem
    data class Folder(val name: String, val path: String) : BrowserItem
    data class AudioFile(val name: String, val file: File) : BrowserItem
}

private fun BrowserItem.pathOrNull(): String? = when (this) {
    is BrowserItem.Folder -> path
    is BrowserItem.AudioFile -> file.absolutePath
    BrowserItem.Sort -> null
}

/** Ruta relativa al almacenamiento compartido, sin barras extremas ("" es la raíz). */
private fun relativeToStorage(absolutePath: String): String {
    val root = Environment.getExternalStorageDirectory().absolutePath.trimEnd('/')
    // removePrefix(root) —no "$root/"—, porque la raíz misma no tiene barra final.
    return absolutePath.removePrefix(root).trim('/')
}

/** Explora carpetas y archivos de audio del almacenamiento del teléfono. */
@Composable
fun FileBrowserScreen(
    path: String,
    /** Rutas relativas (terminadas en "/") de las carpetas con música según MediaStore; filtra sin leer el disco. */
    musicFolderPaths: Set<String>,
    onNavigate: (String) -> Unit,
    /** El oyente eligió un archivo: reproduce la carpeta empezando por él ([selectedFilePath]). */
    onPlayFolder: (String, String) -> Unit,
) {
    val title = stringResource(R.string.file_browser_title)
    val permissionNeeded = stringResource(R.string.file_browser_permission_needed)
    val emptyLabel = stringResource(R.string.file_browser_empty)
    val sortLabel = stringResource(R.string.file_browser_sort)
    val sortName = stringResource(R.string.file_browser_sort_name)
    val sortType = stringResource(R.string.file_browser_sort_type)
    val sortDate = stringResource(R.string.file_browser_sort_date)
    val sortSize = stringResource(R.string.file_browser_sort_size)
    val sortAsc = stringResource(R.string.file_browser_sort_order_asc)
    val sortDesc = stringResource(R.string.file_browser_sort_order_desc)

    val insets = LocalScreenInsets.current
    val overlay = LocalOverlayHost.current

    val items = remember { mutableStateOf<List<BrowserItem>>(emptyList()) }
    val errorState = remember { mutableStateOf<Exception?>(null) }
    val loading = remember { mutableStateOf(true) }

    // El orden se conserva al navegar.
    val sortCriterion = rememberSaveable { mutableStateOf(SortCriterion.Name) }
    val sortDirection = rememberSaveable { mutableStateOf(SortDirection.Ascending) }
    // La última canción elegida, para devolverle el foco al volver del reproductor.
    val lastSelectedPath = rememberSaveable { mutableStateOf<String?>(null) }
    // Al cambiar el orden, el foco salta a la primera canción de la lista nueva.
    val jumpToFirst = remember { mutableStateOf(false) }
    val firstLoadDone = remember { mutableStateOf(false) }
    // Evita releer la carpeta si ya está cargada con este orden y estas carpetas conocidas.
    val loadedKey = rememberSaveable { mutableStateOf<String?>(null) }

    val criterionLabel = when (sortCriterion.value) {
        SortCriterion.Name -> sortName
        SortCriterion.Type -> sortType
        SortCriterion.Date -> sortDate
        SortCriterion.Size -> sortSize
    }
    val directionLabel = if (sortDirection.value == SortDirection.Ascending) sortAsc else sortDesc
    val sortSummary = "$criterionLabel, ${directionLabel.lowercase()}"

    // La lectura del disco va en Dispatchers.IO: la UI nunca se congela. Una sola listFiles por
    // carpeta; qué subcarpetas se muestran se decide con las rutas que MediaStore ya escaneó.
    LaunchedEffect(path, musicFolderPaths, sortCriterion.value, sortDirection.value) {
        val key = "$path|${musicFolderPaths.hashCode()}|${sortCriterion.value}|${sortDirection.value}"
        if (loadedKey.value == key && items.value.isNotEmpty()) {
            loading.value = false
            return@LaunchedEffect
        }
        loading.value = true
        val built: List<BrowserItem>? = try {
            withContext(Dispatchers.IO) {
                val dir = File(path)
                val all = dir.listFiles() ?: emptyArray()
                val subPrefix = relativeToStorage(path).let { if (it.isEmpty()) "" else "$it/" }
                val folders = all.filter { it.isDirectory }
                    .filter { f -> musicFolderPaths.any { it.startsWith("$subPrefix${f.name}/") } }
                val audio = all.filter { it.isFile && it.extension.lowercase() in audioExtensions }
                val sortedFolders = sortItems(folders, sortCriterion.value, sortDirection.value)
                val sortedAudio = sortItems(audio, sortCriterion.value, sortDirection.value)
                buildList {
                    add(BrowserItem.Sort)
                    sortedFolders.forEach { add(BrowserItem.Folder(it.name, it.absolutePath)) }
                    sortedAudio.forEach { add(BrowserItem.AudioFile(it.name, it)) }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        loading.value = false
        if (built != null) {
            items.value = built
            errorState.value = null
            loadedKey.value = key
        } else {
            errorState.value = Exception(path)
        }
    }

    val focus = rememberFocusListState("file-browser")

    // El foco: última canción elegida al volver; primera canción al cargar o al cambiar el orden.
    LaunchedEffect(items.value) {
        val list = items.value
        if (list.isEmpty()) return@LaunchedEffect
        val firstSong = list.indexOfFirst { it is BrowserItem.AudioFile }.coerceAtLeast(0)
        when {
            jumpToFirst.value -> {
                jumpToFirst.value = false
                focus.focus(firstSong)
            }
            lastSelectedPath.value != null -> {
                val index = list.indexOfFirst { it.pathOrNull() == lastSelectedPath.value }
                if (index >= 0) focus.focus(index)
                lastSelectedPath.value = null
            }
            !firstLoadDone.value -> {
                firstLoadDone.value = true
                focus.focus(firstSong)
            }
        }
    }

    val showSortMenu: () -> Unit = {
        overlay.show(
            MenuSpec(
                sortLabel,
                listOf(
                    MenuAction(sortName) {
                        sortCriterion.value = SortCriterion.Name
                        jumpToFirst.value = true
                        overlay.dismiss()
                    },
                    MenuAction(sortType) {
                        sortCriterion.value = SortCriterion.Type
                        jumpToFirst.value = true
                        overlay.dismiss()
                    },
                    MenuAction(sortDate) {
                        sortCriterion.value = SortCriterion.Date
                        jumpToFirst.value = true
                        overlay.dismiss()
                    },
                    MenuAction(sortSize) {
                        sortCriterion.value = SortCriterion.Size
                        jumpToFirst.value = true
                        overlay.dismiss()
                    },
                    MenuAction(directionLabel) {
                        sortDirection.value =
                            if (sortDirection.value == SortDirection.Ascending) SortDirection.Descending else SortDirection.Ascending
                        jumpToFirst.value = true
                        overlay.dismiss()
                    },
                ),
            ),
        )
    }

    val onActivate: (Int) -> Unit = { index ->
        when (val item = items.value.getOrNull(index)) {
            BrowserItem.Sort -> showSortMenu()
            is BrowserItem.Folder -> onNavigate(item.path)
            is BrowserItem.AudioFile -> {
                lastSelectedPath.value = item.file.absolutePath
                try {
                    onPlayFolder(path, item.file.absolutePath)
                } catch (e: Exception) {
                    errorState.value = e
                }
            }
            null -> Unit
        }
    }
    ListInputEffect(focus, onActivate = onActivate)

    when {
        errorState.value != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MessageState(PodiumSymbol.Error, title, permissionNeeded)
        }
        // La lista ocupa toda la pantalla, igual que cualquier menú de Podium: el FocusList ya
        // aplica los insets en su contentPadding; ningún envoltorio añade padding extra.
        loading.value && items.value.isEmpty() -> LoadingScreen()
        items.value.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MessageState(PodiumSymbol.Note, title, emptyLabel)
        }
        else -> FocusList(
            items = items.value,
            state = focus,
            key = {
                when (it) {
                    BrowserItem.Sort -> "sort"
                    is BrowserItem.Folder -> "dir:${it.path}"
                    is BrowserItem.AudioFile -> "aud:${it.file.absolutePath}"
                }
            },
            contentPadding = insets.listPadding(),
            onActivate = onActivate,
            preview = { item ->
                when (item) {
                    BrowserItem.Sort -> MenuPreview.Instrument
                    is BrowserItem.Folder -> MenuPreview.Instrument
                    is BrowserItem.AudioFile -> MenuPreview.None
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) { item, _, focused ->
            when (item) {
                BrowserItem.Sort -> MenuRow(sortLabel, focused, value = sortSummary, showChevron = true, leading = PodiumSymbol.Settings)
                is BrowserItem.Folder -> MenuRow(item.name, focused, showChevron = true, leading = PodiumSymbol.Album)
                is BrowserItem.AudioFile -> MenuRow(item.name, focused, showChevron = false, leading = PodiumSymbol.Note)
            }
        }
    }
}

/** Ordena los archivos según [criterion] y [direction]. */
private fun sortItems(files: List<File>, criterion: SortCriterion, direction: SortDirection): List<File> {
    val comparator: Comparator<File> = when (criterion) {
        SortCriterion.Name -> compareBy { it.name.lowercase() }
        SortCriterion.Type -> compareBy({ it.extension.lowercase() }, { it.name.lowercase() })
        SortCriterion.Date -> compareByDescending { it.lastModified() }
        SortCriterion.Size -> compareByDescending { it.length() }
    }
    val sorted = files.sortedWith(comparator)
    return if (direction == SortDirection.Descending) sorted.reversed() else sorted
}
