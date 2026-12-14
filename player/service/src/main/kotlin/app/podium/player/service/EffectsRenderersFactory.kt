@file:OptIn(UnstableApi::class)

package app.podium.player.service

import android.content.Context
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import app.podium.player.service.alac.AlacAudioRenderer
import app.podium.player.service.audio.DspChain
import app.podium.player.service.audio.OutputRoute
import app.podium.player.service.audio.PrecisionAudioSink
import app.podium.player.service.audio.ReplayGainProcessor
import app.podium.player.service.audio.bitperfect.BitPerfectAudioSink
import app.podium.player.service.audio.bitperfect.BitPerfectOutputs
import app.podium.player.service.audio.bitperfect.BitPerfectRoutingSink
import app.podium.player.service.audio.flacSafeCodecs

/**
 * The default renderers, with Podium's sound path in their sink (D-112, after BitChord's, by way of AETHER):
 *
 * - FLAC is decoded by a software decoder, Android's own first, and never by Samsung's, which garbles
 *   it when asked for float (BitChord's selector, [flacSafeCodecs]).
 * - Podium's own ALAC decoder (D-87) comes before the platform's audio decoders, for every phone.
 * - Every decoded format goes through [PrecisionAudioSink] in float: the equaliser (D-76), the sound
 *   effect (D-89), ReplayGain and the bass meter the lyrics move with (D-82, when there is one) run on
 *   24-bit and float audio too, where Media3's own sink would leave them out. What leaves is float where
 *   [output] says the route takes it, 16-bit where it doesn't (the phone's own speaker, BitChord's rule).
 * - With [bitPerfect], a lossless song a USB DAC can take as it is goes to it untouched, at its own
 *   rate and depth, past all of the above (BitChord's bit-perfect output, the listener's choice, D-113).
 */
internal class EffectsRenderersFactory(
    context: Context,
    private val equalizer: EqualizerProcessor,
    private val sound: SoundEffectProcessor,
    private val replayGain: ReplayGainProcessor,
    private val output: OutputRoute,
    private val meter: AudioMeter? = null,
    private val bitPerfect: BitPerfectOutputs? = null,
) : DefaultRenderersFactory(context) {

    init {
        setMediaCodecSelector(flacSafeCodecs())
        // Asked for always; [output] says per route whether a float track is real there.
        setEnableAudioFloatOutput(true)
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        // First, ahead of the phone's decoders: a track goes to the first renderer that handles it.
        // Some phones' own ALAC decoders claim the format and then fail on the file's configuration
        // (issue #6); Podium's is bit-exact and handles nothing but ALAC, so every other format still
        // goes to the phone's decoders exactly as before.
        out.add(AlacAudioRenderer(eventHandler, eventListener, audioSink))
        super.buildAudioRenderers(context, extensionRendererMode, mediaCodecSelector, enableDecoderFallback, audioSink, eventHandler, eventListener, out)
    }

    override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink {
        val media3 = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            // Speed is the AudioTrack's own (BitChord's and AETHER's choice): on a float route Media3's own
            // time-stretcher isn't in the path at all, and crossfade's catching up (D-77) changes speed.
            .setEnableAudioOutputPlaybackParameters(true)
            // Sized for the speeds Podium plays at, not Media3's 8x: the buffer stays short, so what the
            // equaliser does is heard soon after it's done.
            .setAudioTrackBufferSizeProvider(SpeedSizedBuffer)
            .build()
        val precision = PrecisionAudioSink(
            delegate = media3,
            dspChain = DspChain(equalizer, sound, replayGain, meter),
            enableFloatOutput = { enableFloatOutput && output.floatOutput() },
            preferredOutputEncodingProvider = output::preferredEncoding,
        )
        return bitPerfect?.let { BitPerfectRoutingSink(precision, BitPerfectAudioSink(it)) } ?: precision
    }
}

/** The AudioTrack's buffer as Media3 sizes it, for speeds up to [MaxSpeed] rather than its 8x (AETHER's). */
private object SpeedSizedBuffer : DefaultAudioSink.AudioTrackBufferSizeProvider {
    private val base = androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider.Builder().build()

    /** Above crossfade's fastest catching up (1.15x, [app.podium.player.api.CrossfadeRules.catchUpSpeed]). */
    private const val MaxSpeed = 1.5

    override fun getBufferSizeInBytes(
        minBufferSizeInBytes: Int,
        encoding: Int,
        outputMode: Int,
        pcmFrameSize: Int,
        sampleRate: Int,
        bitrate: Int,
        maxAudioTrackPlaybackSpeed: Double,
    ): Int = base.getBufferSizeInBytes(minBufferSizeInBytes, encoding, outputMode, pcmFrameSize, sampleRate, bitrate, minOf(maxAudioTrackPlaybackSpeed, MaxSpeed))
}
