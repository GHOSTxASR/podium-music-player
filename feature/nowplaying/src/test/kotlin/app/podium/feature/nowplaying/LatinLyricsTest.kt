package app.podium.feature.nowplaying

import app.podium.core.lyrics.Lyrics
import app.podium.core.lyrics.LyricsLine
import app.podium.core.lyrics.LyricsWord
import app.podium.core.lyrics.WordTiming
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class LatinLyricsTest {

    // A stand-in for the phone's romaniser: Korean words it knows, a line with 漢 it can't do.
    private val romanise: (String) -> String? = { text ->
        when {
            '漢' in text -> null
            text.none { it in '가'..'힣' } -> null
            else -> text.split(' ').joinToString(" ") { WORDS[it] ?: it }
        }
    }

    @Test
    fun `a line in another script is shown in Latin letters, its own words kept beneath`() {
        val shown = LatinLyrics.of(Lyrics.Synced(listOf(LyricsLine(1_000, "사랑해 너를"), LyricsLine(4_000, "I love you"))), romanise)
        val lines = (shown.latin as Lyrics.Synced).lines
        assertEquals("saranghae neoreul", lines[0].text)
        assertEquals(1_000, lines[0].startMs)
        assertEquals("I love you", lines[1].text)
        assertEquals(listOf("사랑해 너를", null), shown.originals)
    }

    @Test
    fun `a timed word that becomes two Latin words gives both its own time`() {
        val line = LyricsLine(
            1_000,
            "안녕 친구",
            words = listOf(LyricsWord(1_000, "안녕", 1_400), LyricsWord(1_500, "친구", 2_000)),
        )
        val latin = LatinLyrics.line(line, romanise)!!
        assertEquals("an nyeong chingu", latin.text)
        assertEquals(listOf(1_000L, 1_000L, 1_500L), latin.words.map { it.startMs })
        assertEquals(listOf(null, 1_400L, 2_000L), latin.words.map { it.endMs })
        // One to a word of the Latin line: the library's times, not Podium's estimate.
        assertFalse(WordTiming.isEstimated(latin))
    }

    @Test
    fun `a line that can't be given in Latin letters, or needs none, stays as it is`() {
        assertNull(LatinLyrics.line(LyricsLine(0, "漢字 사랑해"), romanise))
        assertNull(LatinLyrics.line(LyricsLine(0, "Hello again"), romanise))
    }

    @Test
    fun `plain lyrics are given in Latin letters line by line`() {
        val shown = LatinLyrics.of(Lyrics.Plain(listOf("사랑해", "la la la")), romanise)
        assertEquals(Lyrics.Plain(listOf("saranghae", "la la la")), shown.latin)
        assertEquals(listOf("사랑해", null), shown.originals)
    }

    private companion object {
        val WORDS = mapOf("사랑해" to "saranghae", "너를" to "neoreul", "안녕" to "an nyeong", "친구" to "chingu")
    }
}
