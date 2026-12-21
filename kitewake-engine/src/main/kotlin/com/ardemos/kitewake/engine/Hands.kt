package com.ardemos.kitewake.engine

import com.ardemos.core.logic.Vec3
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * One hand sample as pure data, already in activity space and physical metres. Only the palm,
 * wrist, thumb tip and index tip are kept; raw tracking data never leaves the recogniser.
 */
data class HandSample(
    val timeNs: Long,
    val tracked: Boolean,
    val palm: Vec3?,
    val wrist: Vec3?,
    val thumbTip: Vec3? = null,
    val indexTip: Vec3? = null,
)

enum class HandSide { LEFT, RIGHT }

/** What the recogniser emits. */
sealed interface HandSignal {
    data class Step(val dir: Int) : HandSignal
    data object Jump : HandSignal
    data object Slide : HandSignal
    data object Power : HandSignal
    /** The active hand has been missing for 300 ms: pause. */
    data object Lost : HandSignal
    /** The hand is back and has held a stable neutral for 400 ms. */
    data object Ready : HandSignal
}

private fun Vec3.finite() = x.isFinite() && y.isFinite() && z.isFinite()
private fun dist(a: Vec3, b: Vec3): Float { val dx = a.x - b.x; val dy = a.y - b.y; val dz = a.z - b.z; return sqrt(dx * dx + dy * dy + dz * dz) }

/** Sample validity: tracked, finite palm and wrist 15–160 mm apart. */
fun HandSample.valid(): Boolean {
    val p = palm ?: return false
    val w = wrist ?: return false
    if (!tracked || !p.finite() || !w.finite()) return false
    val d = dist(p, w)
    return d in 0.015f..0.160f
}

/**
 * Neutral fit: hold a relaxed open palm for 0.8 s with ≥16 valid samples and RMS jitter ≤12 mm.
 * The median palm position becomes neutral. Invalid samples or gaps restart the window.
 */
class HandCalibrator {
    private val samples = ArrayList<Pair<Long, Vec3>>()
    var neutral: Vec3? = null; private set
    /** 0..1 progress through the hold. */
    var progress = 0f; private set

    fun reset() { samples.clear(); neutral = null; progress = 0f }

    /** Returns the neutral palm position once calibrated. */
    fun add(s: HandSample): Vec3? {
        neutral?.let { return it }
        if (!s.valid()) { samples.clear(); progress = 0f; return null }
        val last = samples.lastOrNull()
        if (last != null && s.timeNs - last.first > GAP_NS) samples.clear()
        samples += s.timeNs to s.palm!!
        // Slide the window to the last 0.8 s, dropping samples while jitter is too high.
        while (samples.size > 1 && s.timeNs - samples[1].first >= WINDOW_NS) samples.removeAt(0)
        while (samples.size > 2 && rms(samples) > MAX_RMS) samples.removeAt(0)
        val span = s.timeNs - samples.first().first
        progress = (span.toFloat() / WINDOW_NS).coerceIn(0f, 1f)
        if (span >= WINDOW_NS - FRAME_SLACK_NS && samples.size >= MIN_SAMPLES && rms(samples) <= MAX_RMS) {
            val n = median(samples.map { it.second })
            neutral = n
            return n
        }
        return null
    }

    companion object {
        const val WINDOW_NS = 800_000_000L
        const val FRAME_SLACK_NS = 12_000_000L
        const val GAP_NS = 100_000_000L
        const val MIN_SAMPLES = 16
        const val MAX_RMS = 0.012f

        fun rms(s: List<Pair<Long, Vec3>>): Float {
            var mx = 0.0; var my = 0.0; var mz = 0.0
            for ((_, v) in s) { mx += v.x; my += v.y; mz += v.z }
            mx /= s.size; my /= s.size; mz /= s.size
            var acc = 0.0
            for ((_, v) in s) { val dx = v.x - mx; val dy = v.y - my; val dz = v.z - mz; acc += dx * dx + dy * dy + dz * dz }
            return sqrt(acc / s.size).toFloat()
        }

        fun median(v: List<Vec3>): Vec3 {
            fun med(f: (Vec3) -> Float): Float { val s = v.map(f).sorted(); return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2f }
            return Vec3(med { it.x }, med { it.y }, med { it.z })
        }
    }
}

/**
 * Flick and pinch recogniser for one calibrated hand. Board right/up axes are fixed at
 * calibration; displacement is in physical metres, independent of model scale.
 *
 * Flicks: exponential smoothing (35 ms), 20 mm dead zone, dominant axis ≥1.3× the other, two
 * consecutive qualifying samples, then latched until both axes return within 25 mm for 80 ms.
 * Pinch: tips ≤22 mm for 90 ms near rest, rearmed by opening ≥38 mm for 100 ms.
 */
class HandRecognizer(
    neutral: Vec3,
    private val right: Vec3,
    private val up: Vec3,
    seated: Boolean = false,
) {
    var neutral: Vec3 = neutral; private set
    var seated: Boolean = seated
    /** A fork selection window is open: lateral flicks are turns (longer cooldown), no pinch. */
    var forkOpen = false
    /** Game gestures are off during UI, placement and countdown. */
    var enabled = true
        set(v) { if (field != v) { field = v; clearEvidence() } }

    private var smoothX = 0f; private var smoothY = 0f
    private var hasSmooth = false
    private var lastT = 0L
    private var lastValidT = 0L
    private var lastPalm: Vec3? = null
    private var lastPalmT = 0L
    private val histT = LongArray(HIST); private val histX = FloatArray(HIST); private val histY = FloatArray(HIST)
    private var histN = 0; private var histHead = 0
    private var candidate: HandSignal? = null
    private var candidateCount = 0
    private var latched = false
    private var neutralSince = -1L
    private var lastStepT = Long.MIN_VALUE / 2
    private var lastVertT = Long.MIN_VALUE / 2
    private var lastPinchT = Long.MIN_VALUE / 2
    private var pinchSince = -1L
    private var openSince = -1L
    private var pinchArmed = true
    /** LOST until a stable neutral has been held; also the state right after creation. */
    var lost = false; private set
    private var reacquireSince = -1L

    /** Displacement from neutral along the board axes (metres), for debug UI and tests. */
    var dx = 0f; private set
    var dy = 0f; private set

    private fun scale() = if (seated) SEATED_SCALE else 1f

    fun recenter(newNeutral: Vec3) { neutral = newNeutral; clearEvidence(); latched = false }

    private fun clearEvidence() {
        hasSmooth = false; histN = 0; candidate = null; candidateCount = 0; pinchSince = -1L; neutralSince = -1L
    }

    /** Feeds one sample (in time order). Returns a signal or null. */
    fun update(s: HandSample): HandSignal? {
        val t = s.timeNs
        val gap = lastT != 0L && t - lastT > GAP_NS
        lastT = t
        if (!s.valid() || speedTooHigh(s)) {
            clearEvidence()
            lastPalm = null
            if (!lost && lastValidT != 0L && t - lastValidT >= LOST_NS) { lost = true; reacquireSince = -1L; return HandSignal.Lost }
            return null
        }
        lastPalm = s.palm; lastPalmT = t
        if (gap) clearEvidence()
        val wasValidAt = lastValidT
        lastValidT = t
        if (!lost && wasValidAt != 0L && t - wasValidAt >= LOST_NS) { lost = true; reacquireSince = -1L }

        // Smooth palm displacement along the board axes.
        val d = s.palm!! - neutral
        val rx = d.dot(right); val ry = d.dot(up)
        if (!hasSmooth) { smoothX = rx; smoothY = ry; hasSmooth = true; histN = 0 } else {
            val dt = (t - histT[(histHead - 1 + HIST) % HIST]).coerceAtLeast(1L) / 1e9f
            val a = 1f - exp(-dt / TAU_S)
            smoothX += (rx - smoothX) * a; smoothY += (ry - smoothY) * a
        }
        dx = smoothX; dy = smoothY
        push(t, smoothX, smoothY)

        if (lost) {
            // Reacquire: hold a stable neutral for 400 ms. Never infer a flick on reacquisition.
            if (abs(smoothX) <= REST && abs(smoothY) <= REST) {
                if (reacquireSince < 0) reacquireSince = t
                if (t - reacquireSince >= REACQUIRE_NS) { lost = false; latched = false; clearEvidence(); return HandSignal.Ready }
            } else reacquireSince = -1L
            return null
        }
        if (!enabled) return null

        // Unlatch after both axes return near neutral for 80 ms.
        if (abs(smoothX) <= REST && abs(smoothY) <= REST) {
            if (neutralSince < 0) neutralSince = t
            if (latched && t - neutralSince >= UNLATCH_NS) latched = false
        } else neutralSince = -1L

        val pinch = pinch(s, t)
        if (pinch != null) return pinch
        if (latched) return null

        val c = classify(t)
        if (c == null) { candidate = null; candidateCount = 0; return null }
        if (c == candidate) candidateCount++ else { candidate = c; candidateCount = 1 }
        if (candidateCount < 2) return null
        candidate = null; candidateCount = 0
        latched = true
        pinchSince = -1L
        when (c) {
            is HandSignal.Step -> lastStepT = t
            else -> lastVertT = t
        }
        return c
    }

    private fun speedTooHigh(s: HandSample): Boolean {
        val p = s.palm ?: return false
        val lp = lastPalm ?: return false
        val dt = s.timeNs - lastPalmT
        if (dt <= 0L || dt > GAP_NS) return false
        return dist(p, lp) / (dt / 1e9f) > MAX_SPEED
    }

    /**
     * Session heartbeat, called on every fresh session update even when the hand state did not
     * change. Reports [HandSignal.Lost] once the active hand has been missing for 300 ms.
     */
    fun heartbeat(nowNs: Long): HandSignal? {
        if (!lost && lastValidT != 0L && nowNs - lastValidT >= LOST_NS) {
            lost = true; reacquireSince = -1L; clearEvidence()
            return HandSignal.Lost
        }
        return null
    }

    private fun push(t: Long, x: Float, y: Float) {
        histT[histHead] = t; histX[histHead] = x; histY[histHead] = y
        histHead = (histHead + 1) % HIST
        if (histN < HIST) histN++
    }

    /** Velocity over the last ~100 ms of smoothed history. */
    private fun velocity(t: Long): Pair<Float, Float>? {
        if (histN < 2) return null
        var idx = -1
        for (k in 1 until histN) {
            val i = (histHead - 1 - k + HIST * 2) % HIST
            idx = i
            if (t - histT[i] >= VEL_WINDOW_NS) break
        }
        if (idx < 0) return null
        // After cleared evidence, wait for 50 ms of history: never infer a flick from a jump.
        if (t - histT[idx] < VEL_MIN_NS) return null
        val dt = (t - histT[idx]) / 1e9f
        val cur = (histHead - 1 + HIST) % HIST
        return (histX[cur] - histX[idx]) / dt to (histY[cur] - histY[idx]) / dt
    }

    private fun classify(t: Long): HandSignal? {
        val x = smoothX; val y = smoothY
        if (abs(x) < DEAD && abs(y) < DEAD) return null
        val (vx, vy) = velocity(t) ?: return null
        val k = scale()
        if (abs(x) >= DOMINANCE * abs(y)) {
            if (abs(x) >= LATERAL * k && abs(vx) >= LATERAL_V * k && (x > 0) == (vx > 0)) {
                val cooldown = if (forkOpen) TURN_COOLDOWN_NS else STEP_COOLDOWN_NS
                if (t - lastStepT < cooldown) return null
                return HandSignal.Step(if (x > 0) 1 else -1)
            }
        } else if (abs(y) >= DOMINANCE * abs(x)) {
            if (t - lastVertT < VERT_COOLDOWN_NS) return null
            if (y >= JUMP * k && vy >= JUMP_V * k) return HandSignal.Jump
            if (y <= -SLIDE * k && vy <= -SLIDE_V * k) return HandSignal.Slide
        }
        return null
    }

    private fun pinch(s: HandSample, t: Long): HandSignal? {
        val th = s.thumbTip; val ix = s.indexTip
        if (th == null || ix == null || !th.finite() || !ix.finite()) { pinchSince = -1L; openSince = -1L; return null }
        val gap = dist(th, ix)
        if (gap >= PINCH_OPEN) {
            if (openSince < 0) openSince = t
            if (t - openSince >= REARM_NS) pinchArmed = true
        } else openSince = -1L
        val nearRest = sqrt(smoothX * smoothX + smoothY * smoothY) <= PINCH_REST
        if (gap <= PINCH_CLOSED && pinchArmed && !forkOpen && !latched && nearRest && t - lastPinchT >= PINCH_COOLDOWN_NS) {
            if (pinchSince < 0) pinchSince = t
            if (t - pinchSince >= PINCH_HOLD_NS) {
                pinchArmed = false; pinchSince = -1L; lastPinchT = t
                return HandSignal.Power
            }
        } else pinchSince = -1L
        return null
    }

    companion object {
        const val HIST = 32
        const val TAU_S = 0.035f
        const val DEAD = 0.020f
        const val REST = 0.025f
        const val DOMINANCE = 1.3f
        const val LATERAL = 0.055f; const val LATERAL_V = 0.32f
        const val JUMP = 0.060f; const val JUMP_V = 0.35f
        const val SLIDE = 0.055f; const val SLIDE_V = 0.32f
        const val SEATED_SCALE = 0.75f
        const val STEP_COOLDOWN_NS = 220_000_000L
        const val TURN_COOLDOWN_NS = 350_000_000L
        const val VERT_COOLDOWN_NS = 500_000_000L
        const val UNLATCH_NS = 80_000_000L
        const val VEL_WINDOW_NS = 100_000_000L
        const val VEL_MIN_NS = 50_000_000L
        const val GAP_NS = 100_000_000L
        const val LOST_NS = 300_000_000L
        const val REACQUIRE_NS = 400_000_000L
        const val MAX_SPEED = 3f
        const val PINCH_CLOSED = 0.022f
        const val PINCH_OPEN = 0.038f
        const val PINCH_REST = 0.035f
        const val PINCH_HOLD_NS = 90_000_000L
        const val REARM_NS = 100_000_000L
        const val PINCH_COOLDOWN_NS = 600_000_000L
    }
}
