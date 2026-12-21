package com.ardemos.kitewake.feedback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.ardemos.kitewake.engine.Run
import com.ardemos.kitewake.engine.RunEvent
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** The synthesized sound set. */
enum class Sfx { STITCH0, STITCH1, STITCH2, STITCH3, STITCH4, GRAZE, HIT, FORK, CAPSULE, POWER, SHELL_BREAK, KNOT, MULTI, BEAT, GO, CAUGHT, MISSION, PULSE, CUE }

/**
 * Sound and haptics for gameplay events. Short PCM16 envelopes are precomputed at 48 kHz mono
 * and mixed (at most six voices, click-free attack and release) by a dedicated writer thread
 * into a streaming AudioTrack with USAGE_GAME. Every sound has a visual equivalent on screen.
 */
class RunFeedback(context: Context) {
    @Volatile var muted = false
    var haptics = true

    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
    }.getOrNull()
    private var lastBuzz = 0L

    private val bank: Array<FloatArray> by lazy { Synth.bank() }
    private val mixer = Mixer()
    private var lastPulseAt = 0L

    init { Thread({ runCatching { bank } }, "kitewake-synth").apply { isDaemon = true; start() } }

    fun consume(run: Run, events: List<RunEvent>) {
        for (e in events) when (e) {
            is RunEvent.SpoolCollected -> play(Sfx.entries[Sfx.STITCH0.ordinal + e.stitch.coerceIn(0, 4)])
            is RunEvent.Graze -> { play(Sfx.GRAZE); buzz(12) }
            is RunEvent.Hit -> { play(if (e.knotsLeft <= 0) Sfx.CAUGHT else Sfx.HIT); buzz(55) }
            is RunEvent.Protected -> if (e.shellBroke) { play(Sfx.SHELL_BREAK); buzz(24) }
            is RunEvent.ForkTaken -> { play(Sfx.FORK); buzz(24) }
            is RunEvent.ForkMissed -> {}
            is RunEvent.CapsuleCollected -> play(Sfx.CAPSULE)
            is RunEvent.PowerActivated -> play(Sfx.POWER)
            is RunEvent.KnotRestored -> play(Sfx.KNOT)
            is RunEvent.MultiplierUp -> play(Sfx.MULTI)
            is RunEvent.MissionComplete -> play(Sfx.MISSION)
            is RunEvent.TeachCue, is RunEvent.Frozen -> play(Sfx.CUE)
            is RunEvent.Accepted -> {}
            else -> {}
        }
        // Soft pressure pulse below full knots; it doubles below two knots.
        if (run.chaseVisible && run.knots in 1..2) {
            val now = SystemClock.uptimeMillis()
            val period = if (run.knots == 1) 500L else 1000L
            if (now - lastPulseAt >= period) { lastPulseAt = now; play(Sfx.PULSE) }
        }
    }

    fun countdownBeat(go: Boolean) = play(if (go) Sfx.GO else Sfx.BEAT)

    fun play(s: Sfx) {
        if (muted) return
        mixer.trigger(bank[s.ordinal])
    }

    private fun buzz(ms: Long) {
        if (!haptics) return
        val v = vibrator ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastBuzz < 100) return
        lastBuzz = now
        runCatching { if (v.hasVibrator()) v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) }
    }

    /** Pause and flush on focus loss. */
    fun pause() = mixer.pause()
    fun resume() = mixer.resume()
    fun release() = mixer.release()

    private class Mixer {
        private val lock = Object()
        private val voices = ArrayList<IntArray>() // [bankIndexHash unused, position]
        private val sources = ArrayList<FloatArray>()
        private var track: AudioTrack? = null
        private var thread: Thread? = null
        @Volatile private var running = false
        @Volatile private var paused = false

        private fun ensure() {
            if (running) return
            val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val t = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(maxOf(minBuf, CHUNK * 2 * 4))
                    .build()
            }.getOrNull() ?: return
            track = t
            running = true
            runCatching { t.play() }
            thread = Thread({ loop(t) }, "kitewake-audio").apply { isDaemon = true; priority = Thread.MAX_PRIORITY; start() }
        }

        fun trigger(src: FloatArray) {
            synchronized(lock) {
                if (sources.size >= MAX_VOICES) { sources.removeAt(0); voices.removeAt(0) }
                sources += src; voices += intArrayOf(0, 0)
                lock.notifyAll()
            }
            if (!paused) ensure()
        }

        private fun loop(t: AudioTrack) {
            val mix = FloatArray(CHUNK)
            val out = ShortArray(CHUNK)
            while (running) {
                synchronized(lock) {
                    // Paused: wait. Otherwise keep the stream fed (silence included) for low latency.
                    while (running && paused) {
                        try { lock.wait(250) } catch (_: InterruptedException) { return }
                    }
                    java.util.Arrays.fill(mix, 0f)
                    var i = 0
                    while (i < sources.size) {
                        val s = sources[i]; val v = voices[i]
                        val n = min(CHUNK, s.size - v[1])
                        for (k in 0 until n) mix[k] += s[v[1] + k]
                        v[1] += n
                        if (v[1] >= s.size) { sources.removeAt(i); voices.removeAt(i) } else i++
                    }
                }
                for (k in 0 until CHUNK) {
                    // Soft clip keeps stacked voices from cracking.
                    val x = mix[k]
                    val y = if (x > 1f) 1f else if (x < -1f) -1f else x - x * x * x / 3f * 0.3f
                    out[k] = (y * 30000f).toInt().toShort()
                }
                if (!running) break
                runCatching { t.write(out, 0, CHUNK) }
            }
        }

        fun pause() {
            paused = true
            synchronized(lock) { sources.clear(); voices.clear() }
            runCatching { track?.pause(); track?.flush() }
        }

        fun resume() {
            paused = false
            runCatching { track?.play() }
            synchronized(lock) { lock.notifyAll() }
        }

        fun release() {
            running = false
            synchronized(lock) { lock.notifyAll() }
            runCatching { thread?.join(300) }
            runCatching { track?.stop() }
            runCatching { track?.release() }
            track = null
        }
    }

    companion object {
        const val RATE = 48_000
        const val CHUNK = 480
        const val MAX_VOICES = 6
    }
}

/** Offline synthesis of short envelopes (float, −1..1). */
internal object Synth {
    private const val R = RunFeedback.RATE.toFloat()
    private fun note(semitonesFromA4: Float) = 440f * 2f.pow(semitonesFromA4 / 12f)
    // Pentatonic stitch tones D5 E5 F#5 A5 B5.
    private val STITCH = floatArrayOf(5f, 7f, 9f, 12f, 14f)

    fun bank(): Array<FloatArray> = Array(Sfx.entries.size) { i ->
        when (Sfx.entries[i]) {
            Sfx.STITCH0, Sfx.STITCH1, Sfx.STITCH2, Sfx.STITCH3, Sfx.STITCH4 -> pluck(note(STITCH[i - Sfx.STITCH0.ordinal]), 0.20f, 0.32f)
            Sfx.GRAZE -> mix(pluck(note(12f), 0.28f, 0.22f), pluck(note(16f), 0.28f, 0.2f), pluck(note(19f), 0.3f, 0.16f))
            Sfx.HIT -> noiseFall(0.38f, 0.5f)
            Sfx.FORK -> concat(pluck(note(7f), 0.09f, 0.3f), pluck(note(14f), 0.2f, 0.32f))
            Sfx.CAPSULE -> mix(pluck(note(19f), 0.3f, 0.2f), pluck(note(26f), 0.25f, 0.12f))
            Sfx.POWER -> sweep(note(2f), note(26f), 0.28f, 0.28f)
            Sfx.SHELL_BREAK -> mix(noiseFall(0.22f, 0.25f), pluck(note(21f), 0.3f, 0.2f))
            Sfx.KNOT -> concat(pluck(note(12f), 0.08f, 0.25f), pluck(note(16f), 0.08f, 0.25f), pluck(note(19f), 0.22f, 0.25f))
            Sfx.MULTI -> concat(pluck(note(14f), 0.06f, 0.22f), pluck(note(21f), 0.16f, 0.24f))
            Sfx.BEAT -> pluck(note(0f), 0.12f, 0.3f)
            Sfx.GO -> mix(pluck(note(12f), 0.3f, 0.3f), pluck(note(19f), 0.3f, 0.18f))
            Sfx.CAUGHT -> mix(noiseFall(0.7f, 0.45f), sweep(note(-5f), note(-24f), 0.7f, 0.25f))
            Sfx.MISSION -> concat(pluck(note(12f), 0.1f, 0.25f), pluck(note(16f), 0.1f, 0.25f), pluck(note(19f), 0.1f, 0.25f), pluck(note(24f), 0.35f, 0.28f))
            Sfx.PULSE -> thump(0.16f, 0.22f)
            Sfx.CUE -> pluck(note(9f), 0.14f, 0.18f)
        }
    }

    /** Ramped attack (3 ms) and exponential decay; a touch of second harmonic. */
    private fun pluck(f: Float, dur: Float, amp: Float): FloatArray {
        val n = (dur * R).toInt()
        return FloatArray(n) { k ->
            val t = k / R
            val env = min(1f, t / 0.003f) * exp(-t * 5f / dur) * release(k, n)
            amp * env * (sin(2 * PI * f * t).toFloat() + 0.25f * sin(4 * PI * f * t).toFloat())
        }
    }

    private fun sweep(f0: Float, f1: Float, dur: Float, amp: Float): FloatArray {
        val n = (dur * R).toInt()
        var phase = 0.0
        return FloatArray(n) { k ->
            val u = k.toFloat() / n
            phase += 2 * PI * (f0 + (f1 - f0) * u) / R
            amp * min(1f, k / (0.004f * R)) * (1f - u) * release(k, n) * sin(phase).toFloat()
        }
    }

    /** Falling, low-passed noise for damage. */
    private fun noiseFall(dur: Float, amp: Float): FloatArray {
        val n = (dur * R).toInt()
        val rnd = Random(7)
        var lp = 0f
        return FloatArray(n) { k ->
            val u = k.toFloat() / n
            val cutoff = 0.25f * (1f - u) + 0.02f
            lp += cutoff * (rnd.nextFloat() * 2f - 1f - lp)
            amp * 2.5f * lp * min(1f, k / (0.002f * R)) * (1f - u) * release(k, n)
        }
    }

    private fun thump(dur: Float, amp: Float): FloatArray {
        val n = (dur * R).toInt()
        return FloatArray(n) { k ->
            val t = k / R
            val f = 70f + 50f * exp(-t * 30f)
            amp * min(1f, t / 0.004f) * exp(-t * 14f) * release(k, n) * sin(2 * PI * f * t).toFloat()
        }
    }

    /** 4 ms release ramp at the tail so voices never click. */
    private fun release(k: Int, n: Int): Float { val tail = (0.004f * R).toInt(); return if (k > n - tail) (n - k).toFloat() / tail else 1f }

    private fun mix(vararg parts: FloatArray): FloatArray {
        val n = parts.maxOf { it.size }
        return FloatArray(n) { k -> parts.sumOf { if (k < it.size) it[k].toDouble() else 0.0 }.toFloat() }
    }

    private fun concat(vararg parts: FloatArray): FloatArray {
        val gap = (0.01f * R).toInt()
        val step = (0.09f * R).toInt()
        var offset = 0
        var total = 0
        for (p in parts) { total = maxOf(total, offset + p.size); offset += min(p.size, step) + gap }
        val out = FloatArray(total)
        offset = 0
        for (p in parts) { for (k in p.indices) out[offset + k] += p[k]; offset += min(p.size, step) + gap }
        return out
    }
}
