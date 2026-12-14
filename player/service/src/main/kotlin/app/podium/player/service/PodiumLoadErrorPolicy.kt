package app.podium.player.service

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo
import java.util.concurrent.ConcurrentHashMap

/**
 * How the player retries a song that fails to load (D-111, issue #22).
 *
 * - A passing problem (no network, a timeout, a server error, a rate limit, the source resting, a
 *   resolve that failed for any of these) is retried by the player itself, with growing waits, for up
 *   to [budgetMillis] ([TRANSIENT_BUDGET_MS]) since its first failure in a row. The player stays buffering meanwhile,
 *   so it keeps its wake and Wi-Fi locks and the media service stays in front: with the screen off,
 *   a player in error holds neither, and nothing is left awake to recover. A server's `Retry-After`
 *   is respected, up to [MAX_RETRY_AFTER_MS].
 * - A refused stream (401/403/404/410), a song no source has, a stream of another kind than the item
 *   was built for: never retried here. The engine deals with them at once (a fresh stream, a rebuilt
 *   item, the next song).
 * - Anything else (a local file that can't be read, say) as Media3 does by default: a few retries,
 *   then the error.
 *
 * [onRetry] is told of each passing problem retried, and the wait (on the player's thread).
 */
@UnstableApi
internal class PodiumLoadErrorPolicy(
    /** Monotonic, and the clock the player's own retry waits run on (wall time can jump). */
    private val nowMillis: () -> Long = android.os.SystemClock::elapsedRealtime,
    private val budgetMillis: Long = TRANSIENT_BUDGET_MS,
    private val onRetry: (error: Throwable, delayMillis: Long) -> Unit = { _, _ -> },
) : DefaultLoadErrorHandlingPolicy() {

    /** When each load's run of failures started, by load task. */
    private val firstFailure = ConcurrentHashMap<Long, Long>()

    override fun getRetryDelayMsFor(info: LoadErrorInfo): Long {
        val error = info.exception
        if (PlaybackErrors.isHandledByEngine(error)) return C.TIME_UNSET
        if (!PlaybackErrors.isTransient(error)) {
            // Media3's own rule, with its own limit: the player retries these that many times only.
            return if (info.errorCount > super.getMinimumLoadableRetryCount(info.mediaLoadData.dataType)) C.TIME_UNSET else super.getRetryDelayMsFor(info)
        }
        val now = nowMillis()
        val task = info.loadEventInfo.loadTaskId
        // A load that made progress since its last failure starts a new run (Media3 resets the count).
        val since = if (info.errorCount <= 1) now.also { firstFailure[task] = it } else firstFailure.getOrPut(task) { now }
        if (now - since >= budgetMillis) return C.TIME_UNSET
        val step = RETRY_STEPS_MS[(info.errorCount - 1).coerceIn(0, RETRY_STEPS_MS.lastIndex)]
        val asked = PlaybackErrors.retryAfterMillis(error)?.coerceAtMost(MAX_RETRY_AFTER_MS) ?: 0L
        val delay = maxOf(step, asked)
        onRetry(error, delay)
        return delay
    }

    /**
     * The player never gives up on a load by count: [getRetryDelayMsFor] decides when it's over.
     * Not Int.MAX_VALUE: Media3 adds to it somewhere, and a player given that never finishes a song.
     */
    override fun getMinimumLoadableRetryCount(dataType: Int): Int = NEVER_BY_COUNT

    override fun onLoadTaskConcluded(loadTaskId: Long) {
        firstFailure.remove(loadTaskId)
    }

    companion object {
        /** How long one song keeps being retried through a passing problem before the engine hears of it. */
        const val TRANSIENT_BUDGET_MS = 90_000L

        /**
         * The waits between retries; the last repeats. The first is at once, as Media3's own: most
         * blips are over by then (and a fresh resolve is a new attempt anyway).
         */
        val RETRY_STEPS_MS = listOf(0L, 1_000L, 2_000L, 4_000L, 8_000L, 15_000L)

        /** More retries than any budget allows. */
        const val NEVER_BY_COUNT = 1_000_000

        /** The longest wait a server's `Retry-After` gets. */
        const val MAX_RETRY_AFTER_MS = 60_000L
    }
}
