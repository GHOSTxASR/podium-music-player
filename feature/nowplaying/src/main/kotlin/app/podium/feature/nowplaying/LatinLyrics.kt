package app.podium.feature.nowplaying

import app.podium.core.lyrics.Lyrics
import app.podium.core.lyrics.LyricsLine
import app.podium.core.lyrics.LyricsWord

/**
 * Lyrics in Latin letters (D-116, after AETHER's "Latin letters first"): each line that has words in
 * another script is given in Latin letters, and the screen shows that line, with the line's own words
 * beneath it, smaller. Everything else (times, the orb, the Continuous line) reads the Latin lyrics as
 * it reads any lyrics.
 *
 * Each word is romanised on its own and keeps its own time: where the library timed the words, a word
 * that becomes several Latin words gives them all its start, so they come in together, as the word
 * did. A line timed whole is paced afresh over its Latin words. A line with nothing to change, or one
 * that can't be given in Latin letters ([romanise] null for the whole line: a Japanese line with
 * kanji), stays as it is.
 */
internal object LatinLyrics {

    /** [latin], and per line of it the line's own words, null where the line is unchanged. */
    data class Shown(val latin: Lyrics, val originals: List<String?>)

    fun of(lyrics: Lyrics, romanise: (String) -> String?): Shown = when (lyrics) {
        is Lyrics.Synced -> {
            val lines = lyrics.lines.map { line -> line(line, romanise) }
            Shown(lyrics.copy(lines = lines.mapIndexed { i, l -> l ?: lyrics.lines[i] }), lines.mapIndexed { i, l -> if (l != null) lyrics.lines[i].text else null })
        }
        is Lyrics.Plain -> {
            val lines = lyrics.lines.map { text -> text(text, romanise) }
            Shown(Lyrics.Plain(lines.mapIndexed { i, l -> l ?: lyrics.lines[i] }), lines.mapIndexed { i, l -> if (l != null) lyrics.lines[i] else null })
        }
        Lyrics.Instrumental -> Shown(lyrics, emptyList())
    }

    /** [line] in Latin letters, or null when it's left as it is. */
    fun line(line: LyricsLine, romanise: (String) -> String?): LyricsLine? {
        val text = text(line.text, romanise) ?: return null
        val own = words(line.text)
        // The library's word times, when they are one to a word of the line.
        val timed = line.words.size == own.size && own.isNotEmpty()
        val words = if (!timed) {
            emptyList()
        } else {
            line.words.flatMap { w ->
                val latin = words(romanise(w.text) ?: w.text)
                latin.mapIndexed { k, piece -> LyricsWord(w.startMs, piece, if (k == latin.lastIndex) w.endMs else null) }
            }
        }
        return line.copy(text = text, words = words, background = line.background?.let { b -> line(b, romanise) ?: b })
    }

    /**
     * A line's text in Latin letters, word by word (so a word keeps its place in the line), or null when
     * the line has nothing to change or can't be changed.
     */
    fun text(text: String, romanise: (String) -> String?): String? {
        if (romanise(text) == null) return null
        return words(text).joinToString(" ") { w -> romanise(w) ?: w }.takeIf { it.isNotBlank() && it != text }
    }

    private fun words(text: String): List<String> = text.trim().split(SPACES).filter { it.isNotEmpty() }

    private val SPACES = Regex("""\s+""")
}
