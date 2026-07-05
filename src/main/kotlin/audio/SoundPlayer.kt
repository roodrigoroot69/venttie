package audio

import io.github.oshai.kotlinlogging.KotlinLogging
import state.SoundChoice
import state.SoundPresets
import java.io.File
import java.util.concurrent.Executors
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.FloatControl
import javax.sound.sampled.SourceDataLine
import kotlin.math.PI
import kotlin.math.ln
import kotlin.math.exp
import kotlin.math.sin

private val log = KotlinLogging.logger {}

/**
 * Plays a cue's [SoundChoice]: a built-in [SoundChoice.Preset] is *synthesized*
 * (keeping the repo free of fabricated binaries), a [SoundChoice.File] is decoded
 * from the user's imported clip. Presets remain trivially swappable for bundled
 * sample clips later — add a resource branch in [renderPreset].
 *
 * Playback is off-thread and failure-tolerant: a headless or audio-less
 * environment logs and moves on instead of crashing the pet. When a *file* can't
 * be played, [onError] fires so the caller can fall back and flag the choice.
 */
class SoundPlayer {

    private val sampleRate = 44_100f
    private val format = AudioFormat(sampleRate, 16, 1, true, false)
    private val playbackThread = Executors.newSingleThreadExecutor { r ->
        Thread(r, "pet-sound").apply { isDaemon = true }
    }

    /** Waveform used by a synthesized segment. */
    private enum class Wave { SINE, SQUARE, SAW }

    /**
     * Fire-and-forget. [volume] is 0f..1f. [onError] (called off-thread) fires
     * only when a [SoundChoice.File] fails to play, so the caller can fall back to
     * a default preset and flag the choice invalid (design D9).
     */
    fun play(choice: SoundChoice, volume: Float, onError: (() -> Unit)? = null) {
        val v = volume.coerceIn(0f, 1f)
        if (v <= 0f) return
        playbackThread.execute {
            when (choice) {
                is SoundChoice.Preset -> {
                    try {
                        renderPreset(choice.id, v)?.let { playSamples(it) }
                    } catch (t: Throwable) {
                        log.warn { "Preset playback failed for ${choice.id}: ${t.message}" }
                    }
                }
                is SoundChoice.File -> {
                    try {
                        playFile(File(choice.path), v)
                    } catch (t: Throwable) {
                        log.warn { "Custom sound failed (${choice.path}): ${t.message}" }
                        onError?.invoke()
                    }
                }
            }
        }
    }

    // --- preset synthesis -----------------------------------------------------

    /** Synthesize a preset into 16-bit PCM, or null for the silent preset. */
    private fun renderPreset(id: String, volume: Float): ByteArray? = when (id) {
        // Two rising sine notes — a pleasant "ding".
        SoundPresets.DING -> tones(volume, seg(660.0, 0.10), seg(880.0, 0.18))
        // Three-note sine arpeggio — brighter "chime".
        SoundPresets.CHIME -> tones(volume, seg(784.0, 0.12), seg(988.0, 0.12), seg(1319.0, 0.20))
        // Two short square beeps — crisp attention.
        SoundPresets.BEEP -> tones(volume, seg(990.0, 0.09, Wave.SQUARE), seg(990.0, 0.09, Wave.SQUARE))
        // Rising square blips — retro "coin".
        SoundPresets.COIN -> tones(volume, seg(988.0, 0.07, Wave.SQUARE), seg(1319.0, 0.28, Wave.SQUARE))
        // Low, detuned sawtooth — reads as "something went wrong".
        SoundPresets.BUZZ -> tones(volume, seg(220.0, 0.16, Wave.SAW), seg(180.0, 0.22, Wave.SAW))
        SoundPresets.NONE -> null
        else -> {
            log.warn { "Unknown preset '$id'; playing nothing." }
            null
        }
    }

    private data class Segment(val freq: Double, val dur: Double, val wave: Wave)

    private fun seg(freq: Double, dur: Double, wave: Wave = Wave.SINE) = Segment(freq, dur, wave)

    /** Concatenate decaying wave segments into 16-bit little-endian PCM. */
    private fun tones(volume: Float, vararg segments: Segment): ByteArray {
        val out = ArrayList<Byte>()
        for (s in segments) {
            val n = (s.dur * sampleRate).toInt()
            for (i in 0 until n) {
                val t = i / sampleRate.toDouble()
                // Exponential decay envelope so notes don't click at the tail.
                val env = exp(-3.0 * t / s.dur)
                val amp = volume * env * 0.6
                val wave = when (s.wave) {
                    Wave.SINE -> sin(2.0 * PI * s.freq * t)
                    Wave.SQUARE -> if (sin(2.0 * PI * s.freq * t) >= 0) 1.0 else -1.0
                    Wave.SAW -> 2.0 * ((s.freq * t) % 1.0) - 1.0
                }
                val sample = (wave * amp * Short.MAX_VALUE).toInt()
                    .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                out.add((sample and 0xFF).toByte())
                out.add(((sample shr 8) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }

    private fun playSamples(samples: ByteArray) {
        val line = AudioSystem.getSourceDataLine(format)
        // Mixer lines are a finite native resource: close on EVERY path, or
        // repeated failures eventually kill all sound for the process (audit #7).
        try {
            line.open(format)
            line.start()
            line.write(samples, 0, samples.size)
            line.drain()
            line.stop()
        } finally {
            line.close()
        }
    }

    // --- user file playback ---------------------------------------------------

    /** Stream a decoded audio file to the speakers at [volume]. Throws on failure. */
    private fun playFile(file: File, volume: Float) {
        AudioSystem.getAudioInputStream(file).use { ais ->
            val fmt = ais.format
            val info = DataLine.Info(SourceDataLine::class.java, fmt)
            val line = AudioSystem.getLine(info) as SourceDataLine
            try {
                line.open(fmt)
                applyGain(line, volume)
                line.start()
                val buf = ByteArray(8192)
                var read = ais.read(buf)
                while (read != -1) {
                    line.write(buf, 0, read)
                    read = ais.read(buf)
                }
                line.drain()
                line.stop()
            } finally {
                line.close()
            }
        }
    }

    /** Best-effort volume for file playback via the line's master gain (dB). */
    private fun applyGain(line: SourceDataLine, volume: Float) {
        if (!line.isControlSupported(FloatControl.Type.MASTER_GAIN)) return
        val ctrl = line.getControl(FloatControl.Type.MASTER_GAIN) as FloatControl
        val db = if (volume <= 0f) ctrl.minimum
        else (20.0 * ln(volume.toDouble()) / ln(10.0)).toFloat()
        ctrl.value = db.coerceIn(ctrl.minimum, ctrl.maximum)
    }

    fun close() = playbackThread.shutdownNow().let {}
}
