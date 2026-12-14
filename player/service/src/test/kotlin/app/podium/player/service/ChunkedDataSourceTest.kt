package app.podium.player.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/** googlevideo's streams are read as bounded ranges (D-111), byte for byte the same; nothing else is touched. */
@RunWith(AndroidJUnit4::class)
class ChunkedDataSourceTest {
    private val file = Random(22).nextBytes(5 * 1024 * 1024 + 123)

    /** Serves [bytes] for any range asked for; remembers each request, and can cut a range short once. */
    private class Upstream(private val bytes: ByteArray, var cutShortOnce: Int = 0) : DataSource {
        val opened = mutableListOf<DataSpec>()
        private var position = 0L
        private var end = 0L
        private var spec: DataSpec? = null

        override fun addTransferListener(transferListener: TransferListener) = Unit

        override fun open(dataSpec: DataSpec): Long {
            opened += dataSpec
            spec = dataSpec
            position = dataSpec.position
            end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) bytes.size.toLong() else minOf(bytes.size.toLong(), position + dataSpec.length)
            if (cutShortOnce > 0) {
                end = minOf(end, position + cutShortOnce)
                cutShortOnce = 0
            }
            return if (dataSpec.length == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else end - position
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (position >= end) return C.RESULT_END_OF_INPUT
            val n = minOf(length.toLong(), end - position).toInt()
            System.arraycopy(bytes, position.toInt(), buffer, offset, n)
            position += n
            return n
        }

        override fun getUri(): Uri? = spec?.uri

        override fun close() {
            spec = null
        }
    }

    private fun readAll(source: DataSource, spec: DataSpec): ByteArray {
        source.open(spec)
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = source.read(buffer, 0, buffer.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buffer, 0, n)
        }
        source.close()
        return out.toByteArray()
    }

    private fun googlevideo(client: String) =
        Uri.parse("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=251&c=$client&clen=${file.size}")

    @Test
    fun `a whole googlevideo stream arrives as one-megabyte ranges, the same bytes`() {
        val upstream = Upstream(file)
        val read = readAll(ChunkedDataSource(upstream, CHUNK_BYTES), DataSpec(googlevideo("WEB_REMIX")))

        assertContentEquals(file, read)
        assertEquals(6, upstream.opened.size)
        assertEquals(listOf(0L, 1L, 2L, 3L, 4L, 5L).map { it * 1024 * 1024 }, upstream.opened.map { it.position })
        assertEquals(1024L * 1024, upstream.opened.first().length)
        assertEquals(123L, upstream.opened.last().length, "the last range is the rest")
    }

    @Test
    fun `the apps that refuse more get half-megabyte ranges`() {
        val upstream = Upstream(file)
        readAll(ChunkedDataSource(upstream, CHUNK_BYTES), DataSpec(googlevideo("ANDROID_VR")))
        assertEquals(512L * 1024, upstream.opened.first().length)
        assertEquals(11, upstream.opened.size)
    }

    @Test
    fun `a request from the middle, bounded, stays within what was asked`() {
        val upstream = Upstream(file)
        val spec = DataSpec.Builder().setUri(googlevideo("WEB_REMIX")).setPosition(3_000_000).setLength(1_500_000).build()
        val read = readAll(ChunkedDataSource(upstream, CHUNK_BYTES), spec)
        assertContentEquals(file.copyOfRange(3_000_000, 4_500_000), read)
        assertEquals(4_500_000L, upstream.opened.last().position + upstream.opened.last().length)
    }

    @Test
    fun `a range cut short is asked for again from where it stopped`() {
        val upstream = Upstream(file, cutShortOnce = 300_000)
        val read = readAll(ChunkedDataSource(upstream, CHUNK_BYTES), DataSpec(googlevideo("WEB_REMIX")))
        assertContentEquals(file, read)
        assertEquals(300_000L, upstream.opened[1].position)
    }

    @Test
    fun `other servers, and streams without a size, are read as they are`() {
        val elsewhere = Upstream(file)
        readAll(ChunkedDataSource(elsewhere, CHUNK_BYTES), DataSpec(Uri.parse("https://music.example.org/song.opus?clen=${file.size}")))
        assertEquals(1, elsewhere.opened.size)
        assertEquals(C.LENGTH_UNSET.toLong(), elsewhere.opened.single().length)

        val sizeless = Upstream(file)
        readAll(ChunkedDataSource(sizeless, CHUNK_BYTES), DataSpec(Uri.parse("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=251")))
        assertEquals(1, sizeless.opened.size)
    }
}
