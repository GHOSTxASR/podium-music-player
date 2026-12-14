package app.podium.player.service

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.podium.sources.api.HealthOutcome
import app.podium.sources.api.MissReason
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** What the player retries itself, for how long, and what it leaves to the engine at once (D-111). */
@RunWith(AndroidJUnit4::class)
class PodiumLoadErrorPolicyTest {
    private var now = 1_000_000L
    private val retried = mutableListOf<Long>()
    private val policy = PodiumLoadErrorPolicy({ now }, budgetMillis = 90_000) { _, delay -> retried += delay }
    private val spec = DataSpec(Uri.parse("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=251"))

    private fun info(error: IOException, count: Int, task: Long = 7L) = LoadErrorInfo(
        LoadEventInfo(task, spec, 0L),
        MediaLoadData(C.DATA_TYPE_MEDIA),
        error,
        count,
    )

    private fun http(code: Int, headers: Map<String, List<String>> = emptyMap()) =
        HttpDataSource.InvalidResponseCodeException(code, null, null, headers, spec, ByteArray(0))

    @Test
    fun `passing problems are retried with growing waits`() {
        val delays = (1..8).map { policy.getRetryDelayMsFor(info(HttpDataSource.HttpDataSourceException(UnknownHostException(), spec, 2001, HttpDataSource.HttpDataSourceException.TYPE_OPEN), it)) }
        assertEquals(listOf(0L, 1_000L, 2_000L, 4_000L, 8_000L, 15_000L, 15_000L, 15_000L), delays)
        assertEquals(delays, retried, "the engine hears of each retry")
        assertEquals(PodiumLoadErrorPolicy.NEVER_BY_COUNT, policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA), "the error never surfaces while retrying")
    }

    @Test
    fun `retrying stops once the budget is spent, counted from the first failure in a row`() {
        assertEquals(0L, policy.getRetryDelayMsFor(info(http(503), 1)))
        now += 60_000
        assertEquals(1_000L, policy.getRetryDelayMsFor(info(http(503), 2)))
        now += 30_000
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(http(503), 3)), "90 s since the first failure: the engine decides")

        // Progress made (Media3 counts from one again): a new run, a new budget.
        assertEquals(0L, policy.getRetryDelayMsFor(info(http(503), 1)))
    }

    @Test
    fun `a server's Retry-After is waited for, up to a minute`() {
        assertEquals(20_000L, policy.getRetryDelayMsFor(info(http(429, mapOf("Retry-After" to listOf("20"))), 1)))
        assertEquals(60_000L, policy.getRetryDelayMsFor(info(http(429, mapOf("Retry-After" to listOf("3600"))), 2, task = 8L)))
    }

    @Test
    fun `refused streams, songs no source has and rebuilt items go to the engine at once`() {
        for (code in listOf(401, 403, 404, 410)) assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(http(code), 1)), "HTTP $code")
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(PodiumResolveException(null, "none", MissReason.NOT_FOUND), 1)))
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(PodiumResolveException(HealthOutcome.INVALID_MEDIA, "refused"), 1)))
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(PodiumReopenException(app.podium.core.model.QueueUid("q1"), StreamKind.HLS), 1)))
        assertTrue(retried.isEmpty())
    }

    @Test
    fun `resolves that failed for a passing reason are retried, the source resting too`() {
        assertEquals(0L, policy.getRetryDelayMsFor(info(PodiumResolveException(HealthOutcome.NETWORK_FAILURE, "timed out"), 1)))
        assertEquals(1_000L, policy.getRetryDelayMsFor(info(PodiumResolveException(null, "resting", MissReason.SOURCE_UNAVAILABLE), 2, task = 9L)))
    }

    @Test
    fun `anything else is retried a few times, as Media3 does, then given up`() {
        val broken = ParserException.createForMalformedContainer("bad", null)
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(broken, 1)), "Media3 never retries bad media")
        val odd = IOException("disk")
        assertTrue(policy.getRetryDelayMsFor(info(odd, 3)) != C.TIME_UNSET)
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(odd, 4)))
    }

    @Test
    fun `what counts as passing`() {
        assertTrue(PlaybackErrors.isTransient(SocketTimeoutException()))
        assertTrue(PlaybackErrors.isTransient(IOException(UnknownHostException())))
        assertTrue(PlaybackErrors.isTransient(http(500)))
        assertTrue(PlaybackErrors.isTransient(http(429)))
        assertFalse(PlaybackErrors.isTransient(http(403)))
        assertFalse(PlaybackErrors.isTransient(http(416)))
        assertFalse(PlaybackErrors.isTransient(PodiumResolveException(HealthOutcome.AUTH_FAILURE, "sign in")))
        assertFalse(PlaybackErrors.isTransient(java.io.FileNotFoundException()))
    }
}
