package app.podium.player.service

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.test.utils.robolectric.RobolectricUtil
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.podium.core.common.Clock
import app.podium.core.model.PlaybackRoute
import app.podium.core.model.SourceId
import app.podium.core.model.SourceRef
import app.podium.core.model.Track
import app.podium.core.model.TrackId
import app.podium.player.api.TrackCatalog
import app.podium.sources.api.ArtworkResolver
import app.podium.sources.api.Basis
import app.podium.sources.api.Capability
import app.podium.sources.api.CapabilityState
import app.podium.sources.api.FacetResolution
import app.podium.sources.api.HealthOutcome
import app.podium.sources.api.HealthPolicy
import app.podium.sources.api.MusicEnvironment
import app.podium.sources.api.MusicSource
import app.podium.sources.api.PlayableMedia
import app.podium.sources.api.PlaybackFacet
import app.podium.sources.api.PlaybackTarget
import app.podium.sources.api.Purpose
import app.podium.sources.api.QualityRequest
import app.podium.sources.api.SourceCapabilities
import app.podium.sources.api.SourceDescriptor
import app.podium.sources.api.SourceHealth
import app.podium.sources.api.SourceHealthMonitor
import app.podium.sources.api.SourceRegistry
import app.podium.sources.api.matching.TrackMatcher
import app.podium.sources.api.resolve.StreamResolver
import app.podium.sources.test.TestMusicSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.atomic.AtomicInteger
import app.podium.core.common.PodiumError
import app.podium.player.api.Recovery
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Issue #22 (D-111): the online source every song plays from (and falls back to) goes unreachable for
 * a moment — a network change, a blip on mobile data — and comes back. The music carries on once it
 * has: the source isn't benched for the blip, and the songs after it aren't skipped unasked. An
 * outage that doesn't end pauses the music with the reason, rather than running through the queue.
 */
@RunWith(AndroidJUnit4::class)
class OnlineOutageTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val health = SourceHealthMonitor(Clock.System)
    private val registry = SourceRegistry(health)
    private val tones = TestMusicSource(context, TestMusicSource.Variant.PRIMARY, durationScale = 0.1)
    private val catalog = TrackCatalog(registry)
    private var engine: PodiumPlaybackEngine? = null

    /** The online source: its streams play, except while [reachable] is false (the outage). */
    private inner class FlakyOnline(private val toneUri: String) : MusicSource {
        @Volatile var reachable = true
        val asked = AtomicInteger()
        override val descriptor = SourceDescriptor(SourceId("online"), "Online", "Online", Basis.UNOFFICIAL_API, environment = MusicEnvironment.ONLINE)
        override val capabilities = MutableStateFlow(SourceCapabilities(mapOf(Capability.DIRECT_STREAM to CapabilityState.Available)))
        override val playback = object : PlaybackFacet {
            override val routes = setOf(PlaybackRoute.DIRECT)
            override suspend fun resolve(track: Track, quality: QualityRequest, purpose: Purpose): FacetResolution {
                asked.incrementAndGet()
                if (!reachable) return FacetResolution.Failed(HealthOutcome.NETWORK_FAILURE, "unreachable")
                return FacetResolution.Resolved(
                    PlaybackTarget.DirectStream(
                        track.id,
                        PlayableMedia(uri = toneUri, mimeType = "audio/wav", sourceId = descriptor.id, cacheKey = "${track.id.value}|tone"),
                    ),
                )
            }
        }

        fun song(key: String) = Track(
            id = TrackId.of(descriptor.id, key),
            title = "Song $key",
            artistDisplay = "Artist",
            artists = emptyList(),
            album = null,
            durationMs = 2_000,
            source = SourceRef(descriptor.id, key),
            routes = setOf(PlaybackRoute.DIRECT),
        )
    }

    private fun online(): FlakyOnline {
        registry.register(tones)
        val track = runBlocking { tones.allTracks() }.first { it.title == "Tuning Fork" }
        val target = runBlocking { tones.playback.resolve(track, QualityRequest.Maximum, Purpose.PLAYBACK) } as FacetResolution.Resolved
        return FlakyOnline((target.target as PlaybackTarget.DirectStream).media.uri).also {
            registry.register(it)
            // As the app has it for the source every online song plays from or falls back to (AppGraph).
            health.usePolicy(it.descriptor.id, HealthPolicy.FALLBACK)
        }
    }

    /** What the engine said it was doing about a problem, in order (the session's extras). */
    private val recoveries: MutableList<String?> = Collections.synchronizedList(mutableListOf())

    private fun engineFor(retryBudgetMs: Long = PodiumLoadErrorPolicy.TRANSIENT_BUDGET_MS): PodiumPlaybackEngine {
        val deps = object : PlaybackDependencies {
            override val registry = this@OnlineOutageTest.registry
            override val health = this@OnlineOutageTest.health
            override val resolver = StreamResolver(registry, health, TrackMatcher(), Clock.System)
            override val catalog = this@OnlineOutageTest.catalog
            override val artwork = ArtworkResolver(registry)
            override val clock = Clock.System
            override fun sessionActivity(context: Context) = null
        }
        return PodiumPlaybackEngine(context, deps, retryBudgetMs = retryBudgetMs) { ctx, factory -> TestExoPlayerBuilder(ctx).setMediaSourceFactory(factory).build() }
            .also { e ->
                engine = e
                e.onExtrasChanged = { extras -> recoveries += extras.getString(PodiumExtras.RECOVERY) }
            }
    }

    @Before
    fun showLogs() {
        ShadowLog.stream = System.out
    }

    @After
    fun tearDown() {
        engine?.release()
    }

    @Test
    fun `a short outage doesn't bench the online source or stop the music`() {
        val source = online()
        val engine = engineFor()
        val songs = (1..6).map { source.song("outage%07d".format(it)) }
        catalog.remember(songs)
        val errors = AtomicInteger()
        engine.player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                errors.incrementAndGet()
            }
        })

        // The outage: the first songs can't be resolved (the song playing, and the next one asked ahead).
        source.reachable = false
        runBlocking { engine.playContext(songs.map { it.id }, 0, "Test", shuffle = false) }
        RobolectricUtil.runMainLooperUntil { source.asked.get() >= 3 }
        // The network is back.
        source.reachable = true
        val askedDuringOutage = source.asked.get()

        RobolectricUtil.runMainLooperUntil({ engine.player.isPlaying || errors.get() >= 3 }, 20_000, androidx.media3.common.util.Clock.DEFAULT)
        assertTrue(
            engine.player.isPlaying,
            "playback stopped after ${errors.get()} errors (last: ${engine.lastError}); the source was asked " +
                "${source.asked.get() - askedDuringOutage} times after it came back; its health: ${health.health(source.descriptor.id)}",
        )
        assertFalse(health.health(source.descriptor.id) is SourceHealth.Unreachable, "a blip never benches the source every song plays from")
        assertEquals(0, engine.player.currentMediaItemIndex, "the song that was waiting plays: none skipped")
    }

    @Test
    fun `an outage that doesn't end pauses the music on the second song, and says why`() {
        val source = online()
        val engine = engineFor(retryBudgetMs = 1_500)
        val songs = (1..6).map { source.song("endless%07d".format(it)) }
        catalog.remember(songs)

        source.reachable = false
        runBlocking { engine.playContext(songs.map { it.id }, 0, "Test", shuffle = false) }
        RobolectricUtil.runMainLooperUntil({ !engine.player.playWhenReady }, 30_000, androidx.media3.common.util.Clock.DEFAULT)

        assertEquals(1, engine.player.currentMediaItemIndex, "one song skipped (it might have been the song's fault), then no more")
        assertIs<PodiumError.Network>(engine.lastError, "the note says the source can't be reached, and to press play")
        assertTrue(source.asked.get() > 4, "each song was retried, not given up on at once: asked ${source.asked.get()} times")
        assertTrue(health.canAttempt(source.descriptor.id), "still not benched: play tries it again")
        assertEquals(listOf(Recovery.RECONNECTING.name, Recovery.SKIPPING.name, Recovery.RECONNECTING.name, null), recoveries.filter { it != null }.distinctRuns() + listOf(recoveries.last()))
    }

    /** The runs of equal neighbours, one each. */
    private fun <T> List<T>.distinctRuns(): List<T> = filterIndexed { i, v -> i == 0 || this[i - 1] != v }
}
