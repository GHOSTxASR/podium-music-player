@file:OptIn(UnstableApi::class)

package app.podium.player.service

import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import java.io.IOException

/**
 * Debug builds watch the players (issue #22's diagnosis): their loads and load errors (retried or
 * not), stalls, and how far ahead of the song they hold it. Release builds never set [log].
 *
 * Never an address: a stream's domain and its app (`c=`), its format (`itag=`) and the range asked
 * for, nothing else of it.
 */
object PlaybackDebug {
    @Volatile
    var log: ((String) -> Unit)? = null

    /** How often a playing player's lead (the audio it holds ahead of the song) is written down. */
    private const val LEAD_EVERY_MS = 5_000L

    internal fun attach(role: String, player: ExoPlayer) {
        val log = log ?: return
        val main = Handler(Looper.getMainLooper())
        var released = false
        var stalls = 0
        val lead = object : Runnable {
            override fun run() {
                if (released) return
                if (player.playWhenReady && player.playbackState != Player.STATE_IDLE) {
                    log("$role lead ${player.totalBufferedDuration} ms at ${player.currentPosition} ms, loading=${player.isLoading}, state=${stateName(player.playbackState)}, stalls=$stalls")
                }
                main.postDelayed(this, LEAD_EVERY_MS)
            }
        }
        player.addAnalyticsListener(object : AnalyticsListener {
            override fun onLoadError(eventTime: AnalyticsListener.EventTime, info: LoadEventInfo, data: MediaLoadData, error: IOException, wasCanceled: Boolean) {
                log("$role load error ${where(info)} after ${info.bytesLoaded} B in ${info.loadDurationMs} ms: ${chain(error)}${if (wasCanceled) " (canceled)" else ""}")
            }

            override fun onLoadCompleted(eventTime: AnalyticsListener.EventTime, info: LoadEventInfo, data: MediaLoadData) {
                if (info.bytesLoaded <= 0) return
                val rate = if (info.loadDurationMs > 0) info.bytesLoaded * 1000 / 1024 / info.loadDurationMs else 0
                log("$role load done ${where(info)}: ${info.bytesLoaded / 1024} kB in ${info.loadDurationMs} ms ($rate kB/s, waits for room included)")
            }

            override fun onPlaybackStateChanged(eventTime: AnalyticsListener.EventTime, state: Int) {
                if (state == Player.STATE_BUFFERING && player.playWhenReady && player.currentPosition > 0) stalls++
                log("$role state ${stateName(state)} at ${player.currentPosition} ms, lead ${player.totalBufferedDuration} ms")
            }

            override fun onPlayerError(eventTime: AnalyticsListener.EventTime, error: PlaybackException) {
                log("$role player error: ${PlaybackErrors.describe(error)}")
            }

            override fun onPlayerReleased(eventTime: AnalyticsListener.EventTime) {
                released = true
            }
        })
        main.post(lead)
    }

    private fun stateName(state: Int) = when (state) {
        Player.STATE_IDLE -> "idle"
        Player.STATE_BUFFERING -> "buffering"
        Player.STATE_READY -> "ready"
        Player.STATE_ENDED -> "ended"
        else -> state.toString()
    }

    /** The stream's host, app and format, and the range asked for; never the address itself. */
    private fun where(info: LoadEventInfo): String {
        val uri = info.uri
        val spec = info.dataSpec
        val range = if (spec.length >= 0) "${spec.position}+${spec.length}" else "${spec.position}-"
        val client = runCatching { uri.getQueryParameter("c") }.getOrNull()
        val itag = runCatching { uri.getQueryParameter("itag") }.getOrNull()
        // The domain only: a host like rr3---sn-….googlevideo.com names the server near the listener.
        val domain = uri.host?.split('.')?.takeLast(2)?.joinToString(".")
        return "${uri.scheme}://$domain${client?.let { " c=$it" }.orEmpty()}${itag?.let { " itag=$it" }.orEmpty()} [$range]"
    }

    private fun chain(error: Throwable): String = buildString {
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 6) {
            if (depth > 0) append(" <- ")
            append(cause.javaClass.simpleName)
            PlaybackErrors.responseCodeOf(cause)?.takeIf { cause is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException }?.let { append(' ').append(it) }
            if (cause is PodiumResolveException) append(" \"").append(cause.message).append('"')
            cause = cause.cause
            depth++
        }
    }
}
