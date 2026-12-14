// After BitChord's DspChain (app/src/main/java/com/music/bitchord/playback/audio/DspChain.kt,
// github.com/kushagrasinghx/BitChord, GPL-3.0), by way of AETHER (player/src/main/kotlin/app/aether/player/
// audio/DspChain.kt, GPL-3.0): its order and its contract, with Podium's own stages.
@file:OptIn(UnstableApi::class)

package app.podium.player.service.audio

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Podium's processors in their sequence, on [PrecisionAudioSink]'s float blocks (D-112):
 *
 * AudioBlock(Float32) -> equaliser -> sound effect -> ReplayGain -> meter
 *
 * BitChord's order: the listener's own sound first; levelling after it, per sink, so each song is
 * levelled for itself; the meter last, so it hears what's heard (crossfade's second player has none).
 *
 * ## Staying out of the way
 *
 * Every stage passes a block through untouched when it has nothing to do (the equaliser off or flat,
 * no effect, ReplayGain off), so with all of them idle the block leaves as it arrived, which is what
 * lets [PcmBoundary]'s power-of-two scaling round-trip 16- and 24-bit integers unchanged.
 */
internal class DspChain(
    equalizer: AudioProcessor,
    sound: AudioProcessor,
    val replayGain: ReplayGainProcessor,
    meter: AudioProcessor? = null,
) : FloatAudioProcessor {

    private val equalizer = Media3Stage(equalizer)
    private val sound = Media3Stage(sound)
    private val meter = meter?.let(::Media3Stage)

    /** The song about to play, as the decoder hands it over: what ReplayGain reads its tags from. */
    fun onFormat(format: Format) = replayGain.setFormat(format)

    override fun configure(sampleRate: Int, channelCount: Int) {
        equalizer.configure(sampleRate, channelCount)
        sound.configure(sampleRate, channelCount)
        replayGain.configure(sampleRate, channelCount)
        meter?.configure(sampleRate, channelCount)
    }

    /**
     * A new song has begun gaplessly on this sink. ReplayGain has already switched, at [onFormat],
     * which the renderer calls before the song's first sample.
     */
    fun onStreamBoundary() = Unit

    /** The stream starts afresh at [positionOffsetUs] in the song (a seek, a new song): for the meter's stamps. */
    fun onStreamStart(positionOffsetUs: Long) {
        meter?.flush(AudioProcessor.StreamMetadata(positionOffsetUs))
    }

    override fun process(block: AudioBlock) {
        if (block.frameCount == 0) return
        equalizer.process(block)
        sound.process(block)
        replayGain.process(block)
        meter?.process(block)
    }

    override fun flush() {
        equalizer.flush(AudioProcessor.StreamMetadata.DEFAULT)
        sound.flush(AudioProcessor.StreamMetadata.DEFAULT)
        replayGain.flush()
        meter?.flush(AudioProcessor.StreamMetadata.DEFAULT)
    }

    override fun reset() {
        equalizer.reset()
        sound.reset()
        replayGain.reset()
        meter?.reset()
    }
}

/**
 * One of Podium's own Media3 processors (the equaliser, the sound effect, the meter) as a stage of the
 * float chain: each block handed to it as float PCM, and its output put back in the block. They all
 * take float and give back as many samples as they were given, and one that has nothing to do copies
 * its input across untouched, so a stage changes nothing it isn't asked to. One that can't take the
 * block's layout (the sound effect with mono) stays out of the way.
 */
internal class Media3Stage(private val processor: AudioProcessor) {
    private var buffer: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())
    private var configured = false

    fun configure(sampleRate: Int, channelCount: Int) {
        configured = try {
            processor.configure(AudioProcessor.AudioFormat(sampleRate, channelCount, C.ENCODING_PCM_FLOAT))
            true
        } catch (_: AudioProcessor.UnhandledAudioFormatException) {
            false
        }
        // What Media3's own sink does after configuring: the new format takes effect at a flush.
        processor.flush(AudioProcessor.StreamMetadata.DEFAULT)
    }

    fun process(block: AudioBlock) {
        if (!configured || !processor.isActive) return
        val count = block.sampleCount
        val bytes = count * Float.SIZE_BYTES
        if (buffer.capacity() < bytes) buffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
        buffer.clear()
        buffer.asFloatBuffer().put(block.samples, 0, count)
        buffer.limit(bytes)
        processor.queueInput(buffer)
        val out = processor.output.order(ByteOrder.nativeOrder())
        val floats = minOf(out.remaining() / Float.SIZE_BYTES, count)
        out.asFloatBuffer().get(block.samples, 0, floats)
        out.position(out.position() + floats * Float.SIZE_BYTES)
    }

    fun flush(metadata: AudioProcessor.StreamMetadata) {
        if (configured) processor.flush(metadata)
    }

    fun reset() {
        processor.reset()
        configured = false
    }
}
