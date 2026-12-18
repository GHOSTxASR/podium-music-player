package app.podium.core.model

/**
 * How a library song list is ordered. Labels follow Podium's sentence-case copy convention.
 */
enum class SongSortOrder(val label: String) {
    TITLE_ASC("Title (A–Z)"),
    TITLE_DESC("Title (Z–A)"),
    RECENTLY_ADDED("Recently added"),
    OLDEST_ADDED("Oldest added"),
    ARTIST_ASC("Artist (A–Z)"),
    ALBUM_ASC("Album (A–Z)"),
    YEAR_DESC("Year (newest)"),
}

/**
 * Deterministic sorting and normalized text matching for local library lists. Sort keys are computed
 * once per track so large libraries sort smoothly off or on the main thread.
 */
object LibrarySort {

    fun sortTracks(tracks: List<Track>, order: SongSortOrder): List<Track> {
        if (tracks.size <= 1) return tracks
        return when (order) {
            SongSortOrder.TITLE_ASC -> tracks
                .map { Keyed(LibraryGrouping.sortKey(it.title), "", it) }
                .sortedWith(compareBy({ it.primary }, { it.track.id.value }))
                .map { it.track }

            SongSortOrder.TITLE_DESC -> tracks
                .map { Keyed(LibraryGrouping.sortKey(it.title), "", it) }
                .sortedWith(compareByDescending<Keyed> { it.primary }.thenByDescending { it.track.id.value })
                .map { it.track }

            SongSortOrder.RECENTLY_ADDED -> tracks
                .map { Keyed(LibraryGrouping.sortKey(it.title), "", it) }
                .sortedWith(
                    compareBy<Keyed> { it.track.addedAtMs == null }
                        .thenByDescending { it.track.addedAtMs ?: Long.MIN_VALUE }
                        .thenBy { it.primary }
                        .thenBy { it.track.id.value },
                )
                .map { it.track }

            SongSortOrder.OLDEST_ADDED -> tracks
                .map { Keyed(LibraryGrouping.sortKey(it.title), "", it) }
                .sortedWith(
                    compareBy<Keyed> { it.track.addedAtMs == null }
                        .thenBy { it.track.addedAtMs ?: Long.MAX_VALUE }
                        .thenBy { it.primary }
                        .thenBy { it.track.id.value },
                )
                .map { it.track }

            SongSortOrder.ARTIST_ASC -> tracks
                .map {
                    Keyed(
                        primary = LibraryGrouping.sortKey(it.artistDisplay),
                        secondary = LibraryGrouping.sortKey(it.album?.title.orEmpty()),
                        tertiary = LibraryGrouping.sortKey(it.title),
                        track = it,
                    )
                }
                .sortedWith(
                    compareBy<Keyed> { it.primary }
                        .thenBy { it.secondary }
                        .thenBy { it.track.discNumber ?: 1 }
                        .thenBy { it.track.trackNumber ?: Int.MAX_VALUE }
                        .thenBy { it.tertiary }
                        .thenBy { it.track.id.value },
                )
                .map { it.track }

            SongSortOrder.ALBUM_ASC -> tracks
                .map { Keyed(LibraryGrouping.sortKey(it.album?.title.orEmpty()), LibraryGrouping.sortKey(it.title), it) }
                .sortedWith(
                    compareBy<Keyed> { it.primary.isEmpty() }
                        .thenBy { it.primary }
                        .thenBy { it.track.discNumber ?: 1 }
                        .thenBy { it.track.trackNumber ?: Int.MAX_VALUE }
                        .thenBy { it.secondary }
                        .thenBy { it.track.id.value },
                )
                .map { it.track }

            SongSortOrder.YEAR_DESC -> tracks
                .map { Keyed(LibraryGrouping.sortKey(it.title), "", it) }
                .sortedWith(
                    compareBy<Keyed> { it.track.releaseDate?.year == null }
                        .thenByDescending { it.track.releaseDate?.year ?: Int.MIN_VALUE }
                        .thenBy { it.primary }
                        .thenBy { it.track.id.value },
                )
                .map { it.track }
        }
    }

    /** Accent- and case-folded words for instant local matching ("café" → ["cafe"]). */
    fun searchTokens(text: String): List<String> =
        foldForSearch(text).split(NON_WORD).filter { it.isNotEmpty() }

    /** Accent- and case-folded string preserving word boundaries. */
    fun foldForSearch(text: String): String =
        java.text.Normalizer.normalize(text.trim(), java.text.Normalizer.Form.NFKD)
            .replace(COMBINING_MARKS, "")
            .lowercase()

    private data class Keyed(val primary: String, val secondary: String, val track: Track, val tertiary: String = "")

    private val COMBINING_MARKS = Regex("\\p{M}+")
    private val NON_WORD = Regex("[^\\p{L}\\p{N}]+")
}
