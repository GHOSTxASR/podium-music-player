package app.podium.sources.youtubemusic

import app.podium.core.model.PlaybackRoute
import app.podium.core.model.SourceRef
import app.podium.core.model.Track
import app.podium.core.model.TrackId
import app.podium.sources.api.FacetResolution
import app.podium.sources.api.PlaybackTarget
import app.podium.sources.api.QualityRequest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume
import org.junit.Test
import java.util.concurrent.TimeUnit
import kotlin.test.assertIs

/**
 * Issue #22: how fast googlevideo sends a song's stream, asked for as the player used to ask (one
 * open-ended `bytes=0-` request) and as bounded ranges (BitChord's way, ported as ChunkedDataSource).
 * Reaches YouTube for real: run with PODIUM_LIVE_NETWORK=1. Prints its measurements; asserts only that
 * a stream was found. Never prints an address.
 */
class StreamSpeedLiveTest {
    private val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()

    @Test
    fun `open-ended request versus bounded ranges`() = runBlocking {
        Assume.assumeTrue("needs the network", System.getenv("PODIUM_LIVE_NETWORK") == "1")
        val failsafeOnly = System.getenv("PODIUM_SPEED_FAILSAFE") == "1"
        val downloader = YouTubeMusicDownloader({ "TestBrowser/1.0" })
        val resolver = if (failsafeOnly) {
            // NewPipe alone: the failsafe the walk falls back to.
            YouTubeMusicStreamResolver(YouTubeMusicSource.SOURCE_ID, downloader, region = { "US" }, walker = null)
        } else {
            YouTubeMusicStreamResolver(YouTubeMusicSource.SOURCE_ID, downloader, region = { "US" })
        }
        for (videoId in listOf("kJQP7kiw5Fk", "fJ9rUzIMcZQ", "JGwWNGJdvx8")) {
            val track = Track(
                id = TrackId.of(YouTubeMusicSource.SOURCE_ID, videoId), title = "t", artistDisplay = "a", artists = emptyList(), album = null,
                durationMs = 240_000, source = SourceRef(YouTubeMusicSource.SOURCE_ID, videoId), routes = setOf(PlaybackRoute.DIRECT),
            )
            val media = (assertIs<FacetResolution.Resolved>(resolver.resolve(track, QualityRequest.Maximum)).target as PlaybackTarget.DirectStream).media
            val clen = YouTubeStreamWalker.clenOf(media.uri)
            val app = media.uri.substringAfter("c=", "").substringBefore('&').ifEmpty { "?" }
            println("$videoId: ${clen ?: "?"} bytes from $app, ${media.claimedQuality?.codec}")
            // A first small read, so neither run pays for the connection alone.
            read(media.uri, media.headers, "0-65535", 64 * 1024, 10_000)
            val target = clen ?: (8L * 1024 * 1024)
            val (openBytes, openMs) = read(media.uri, media.headers, "0-", target, 90_000)
            println("  one open-ended request: ${openBytes / 1024} kB in $openMs ms = ${rate(openBytes, openMs)} kB/s")
            var got = 0L
            val started = System.nanoTime()
            while (got < target && elapsed(started) < 90_000) {
                val end = minOf(got + RANGE - 1, (clen ?: Long.MAX_VALUE) - 1)
                val (n, _) = read(media.uri, media.headers, "$got-$end", end - got + 1, 15_000)
                if (n <= 0) break
                got += n
            }
            val rangedMs = elapsed(started)
            println("  bounded 1 MB ranges:    ${got / 1024} kB in $rangedMs ms = ${rate(got, rangedMs)} kB/s")
        }
    }

    private fun read(url: String, headers: Map<String, String>, range: String, bytes: Long, limitMs: Long): Pair<Long, Long> {
        val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) } }.header("Range", "bytes=$range").build()
        val started = System.nanoTime()
        var got = 0L
        client.newCall(request).execute().use { response ->
            check(response.code in 200..299) { "HTTP ${response.code}" }
            val input = response.body!!.byteStream()
            val buffer = ByteArray(64 * 1024)
            while (got < bytes && elapsed(started) < limitMs) {
                val n = input.read(buffer)
                if (n < 0) break
                got += n
            }
        }
        return got to elapsed(started)
    }

    private fun elapsed(startedNanos: Long) = (System.nanoTime() - startedNanos) / 1_000_000

    private fun rate(bytes: Long, ms: Long) = if (ms > 0) bytes * 1000 / 1024 / ms else 0

    private companion object {
        const val RANGE = 1024L * 1024
    }
}
