package app.podium.sources.api

import app.podium.core.common.Clock
import app.podium.core.model.SourceId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The classification of one interaction with a source. */
enum class HealthOutcome {
    SUCCESS,

    /** The source answered but doesn't have / won't serve this item. Never damages health. */
    MISS,
    NETWORK_FAILURE,
    AUTH_FAILURE,
    RATE_LIMIT,
    SERVER_ERROR,

    /** The media itself was bad (corrupt, unsupported). Per-item, not an infrastructure problem. */
    INVALID_MEDIA,
    POLICY_DISABLED,
    UNKNOWN;

    /** Failures that indicate the source's infrastructure may be down. */
    val isInfrastructureFailure: Boolean
        get() = this == NETWORK_FAILURE || this == SERVER_ERROR || this == UNKNOWN
}

sealed interface SourceHealth {
    val isAttemptAllowed: Boolean

    data object Healthy : SourceHealth {
        override val isAttemptAllowed = true
    }

    /** Some recent infrastructure failures, below the breaker threshold. */
    data class Degraded(val consecutiveFailures: Int) : SourceHealth {
        override val isAttemptAllowed = true
    }

    /** Circuit open: skip this source until [retryAtMillis]; then one probe attempt is allowed. */
    data class Unreachable(val retryAtMillis: Long, val openCount: Int) : SourceHealth {
        override val isAttemptAllowed = false
    }

    /** One probe attempt is allowed after an open circuit expires. */
    data class Probing(val openCount: Int) : SourceHealth {
        override val isAttemptAllowed = true
    }

    /** Credentials refused. No retries until the user acts (re-sign-in clears it). */
    data class AuthRejected(val detail: String?) : SourceHealth {
        override val isAttemptAllowed = false
    }

    data class RateLimited(val untilMillis: Long) : SourceHealth {
        override val isAttemptAllowed = false
    }

    data object Disabled : SourceHealth {
        override val isAttemptAllowed = false
    }
}

data class HealthPolicy(
    val failureThreshold: Int = 3,
    /** Open-circuit durations for the 1st, 2nd, 3rd+ consecutive openings. */
    val backoffMillis: List<Long> = listOf(30_000L, 120_000L, 600_000L),
    /** A rate limit's rest when the source didn't say how long ("Retry-After"). */
    val defaultRateLimitMillis: Long = 60_000L,
    /**
     * Whether failures in a row bench the source ([SourceHealth.Unreachable]). Off for the source
     * every song of its environment plays from and falls back to (D-111): there is nothing to fall
     * back to from it, so benching it only stops the music.
     */
    val circuitBreaker: Boolean = true,
    /** The longest a rate limit rests the source, whatever it asked for. */
    val maxRateLimitMillis: Long = Long.MAX_VALUE,
) {
    companion object {
        /**
         * The source every song of its environment plays from and falls back to (D-111, issue #22):
         * never benched for failures, however many; a rate limit rests it as long as the source asked
         * (a real `Retry-After`, up to ten minutes), and only briefly when it didn't say.
         */
        val FALLBACK = HealthPolicy(circuitBreaker = false, defaultRateLimitMillis = 10_000L, maxRateLimitMillis = 600_000L)
    }
}

/**
 * Per-source health with a circuit breaker (MUSIC_SOURCE_ARCHITECTURE §7).
 * - A MISS proves the source is reachable: it clears the failure streak and never counts against it.
 * - INVALID_MEDIA is per-item and does not affect the breaker.
 * - N consecutive infrastructure failures open the circuit with escalating backoff; after it expires
 *   a single probe is allowed (half-open); success closes it, failure re-opens it longer. A failure
 *   while it's open (a source asked anyway) keeps it open for the same time, never longer.
 * - A source given a policy without the breaker ([HealthPolicy.FALLBACK], [usePolicy]) is only ever
 *   Degraded by failures, never benched (D-111).
 * - A rate limit's rest lasts as long as it was set for: failures during it don't end it early.
 */
class SourceHealthMonitor(
    private val clock: Clock,
    private val policy: HealthPolicy = HealthPolicy(),
) {
    /** Sources with a policy of their own ([usePolicy]); every other source has [policy]. */
    private val policies = java.util.concurrent.ConcurrentHashMap<SourceId, HealthPolicy>()

    /** [source] is judged by [sourcePolicy] from now on (D-111: the fallback source by [HealthPolicy.FALLBACK]). */
    fun usePolicy(source: SourceId, sourcePolicy: HealthPolicy) {
        policies[source] = sourcePolicy
    }

    private fun policyOf(source: SourceId): HealthPolicy = policies[source] ?: policy

    private data class Entry(
        val consecutiveFailures: Int = 0,
        val openCount: Int = 0,
        val state: SourceHealth = SourceHealth.Healthy,
    )

    private val entries = MutableStateFlow<Map<SourceId, Entry>>(emptyMap())

    private val _states = MutableStateFlow<Map<SourceId, SourceHealth>>(emptyMap())
    val states: StateFlow<Map<SourceId, SourceHealth>> = _states.asStateFlow()

    /** Current health, applying time-based transitions (open → probing, rate limit expiry). */
    fun health(source: SourceId): SourceHealth {
        val entry = entries.value[source] ?: return SourceHealth.Healthy
        val now = clock.nowMillis()
        return when (val s = entry.state) {
            is SourceHealth.Unreachable -> if (now >= s.retryAtMillis) SourceHealth.Probing(s.openCount) else s
            is SourceHealth.RateLimited -> if (now >= s.untilMillis) SourceHealth.Healthy else s
            else -> s
        }
    }

    fun canAttempt(source: SourceId): Boolean = health(source).isAttemptAllowed

    fun record(source: SourceId, outcome: HealthOutcome, retryAfterMillis: Long? = null) {
        val now = clock.nowMillis()
        val before = SourceHealthDebug.trace?.let { health(source) }
        val policy = policyOf(source)
        entries.update { all ->
            val current = all[source] ?: Entry()
            val was = health(source)
            val wasProbing = was is SourceHealth.Probing
            val next = when {
                outcome == HealthOutcome.SUCCESS || outcome == HealthOutcome.MISS ->
                    Entry(consecutiveFailures = 0, openCount = 0, state = SourceHealth.Healthy)

                outcome == HealthOutcome.INVALID_MEDIA -> current.copy(state = was)

                outcome == HealthOutcome.AUTH_FAILURE ->
                    current.copy(state = SourceHealth.AuthRejected(null))

                outcome == HealthOutcome.RATE_LIMIT -> {
                    val rest = (retryAfterMillis ?: policy.defaultRateLimitMillis).coerceIn(0, policy.maxRateLimitMillis)
                    // A second limit never shortens a rest already longer.
                    val until = maxOf(now + rest, (was as? SourceHealth.RateLimited)?.untilMillis ?: 0L)
                    current.copy(state = SourceHealth.RateLimited(until))
                }

                outcome == HealthOutcome.POLICY_DISABLED -> current.copy(state = SourceHealth.Disabled)

                outcome.isInfrastructureFailure -> {
                    val failures = current.consecutiveFailures + 1
                    when {
                        // Resting after a rate limit: the rest stands until it ends (a failure then
                        // says nothing new, and must not cut it short).
                        was is SourceHealth.RateLimited -> current.copy(consecutiveFailures = failures)

                        // The fallback source (D-111): counted, never benched.
                        !policy.circuitBreaker -> current.copy(consecutiveFailures = failures, state = SourceHealth.Degraded(failures))

                        // Still open — it was asked anyway (every source's breaker was open): it stays
                        // open for its current backoff. Only a failed probe makes the backoff longer.
                        was is SourceHealth.Unreachable ->
                            current.copy(consecutiveFailures = failures, state = SourceHealth.Unreachable(now + policy.backoff(current.openCount), current.openCount))

                        wasProbing || failures >= policy.failureThreshold -> {
                            val opens = current.openCount + 1
                            Entry(failures, opens, SourceHealth.Unreachable(now + policy.backoff(opens), opens))
                        }

                        else -> current.copy(consecutiveFailures = failures, state = SourceHealth.Degraded(failures))
                    }
                }

                else -> current
            }
            all + (source to next)
        }
        publish()
        if (before != null) SourceHealthDebug.trace?.invoke(source, outcome, retryAfterMillis, before, health(source))
    }

    private fun HealthPolicy.backoff(opens: Int) = backoffMillis[(opens - 1).coerceIn(0, backoffMillis.lastIndex)]

    /** User re-authenticated or re-enabled the source. */
    fun reset(source: SourceId) {
        entries.update { it - source }
        publish()
    }

    private fun publish() {
        _states.value = entries.value.keys.associateWith { health(it) }
    }
}

/**
 * Debug builds watch every outcome recorded, and what it did to the source's health (issue #22's
 * diagnosis). Release builds never set it.
 */
object SourceHealthDebug {
    @Volatile
    var trace: ((source: SourceId, outcome: HealthOutcome, retryAfterMillis: Long?, before: SourceHealth, after: SourceHealth) -> Unit)? = null
}
