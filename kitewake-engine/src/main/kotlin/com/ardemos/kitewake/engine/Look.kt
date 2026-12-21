package com.ardemos.kitewake.engine

import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rotate
import kotlin.math.acos
import kotlin.math.sqrt

/** Where look input currently comes from. */
enum class LookSource { EYE, HEAD, MANUAL }

/** A ray in activity space. [dir] is unit length. */
data class LookRay(val origin: Vec3, val dir: Vec3)

/** A gaze target: a stable id and its actual activity-space centre (after placement and scale). */
data class LookTarget(val id: Int, val center: Vec3)

/** One eye as pure data. */
data class EyeSample(val position: Vec3, val rotation: Quat, val open: Boolean, val tracking: Boolean)

object LookMath {
    private val FORWARD = Vec3(0f, 0f, -1f)

    /**
     * Combined gaze from both eyes: origin at the midpoint, direction the normalised mean of the
     * forward vectors (rotation applied to local −Z). Both eyes must be open and tracked: the
     * runtime can report TRACKING with a shut eye, so both fields are checked.
     */
    fun eyeRay(left: EyeSample?, right: EyeSample?): LookRay? {
        if (left == null || right == null) return null
        if (!left.open || !right.open || !left.tracking || !right.tracking) return null
        val fl = left.rotation.rotate(FORWARD); val fr = right.rotation.rotate(FORWARD)
        val mean = (fl + fr).normalize()
        if (mean.length() < 0.5f || !mean.x.isFinite()) return null
        return LookRay((left.position + right.position) * 0.5f, mean)
    }

    /** Head aim: the device pose's forward axis. */
    fun headRay(position: Vec3, rotation: Quat): LookRay = LookRay(position, rotation.rotate(FORWARD).normalize())

    /** Angle in degrees between the ray and the direction to [p]; 180 when [p] is behind. */
    fun angleTo(ray: LookRay, p: Vec3): Float {
        val d = (p - ray.origin)
        val len = d.length()
        if (len < 1e-6f) return 0f
        val c = (d.dot(ray.dir) / len).coerceIn(-1f, 1f)
        if (c <= 0f) return 180f
        return Math.toDegrees(acos(c.toDouble())).toFloat()
    }

    /** Nearest target in front of the ray, by angle, within [maxDeg]. */
    fun nearest(ray: LookRay, targets: List<LookTarget>, maxDeg: Float): LookTarget? {
        var best: LookTarget? = null; var bestA = maxDeg
        for (t in targets) {
            val a = angleTo(ray, t.center)
            if (a <= bestA) { bestA = a; best = t }
        }
        return best
    }

    /** Smooths a direction with time constant [tauMs]. */
    fun smooth(prev: Vec3?, next: Vec3, dtMs: Float, tauMs: Float): Vec3 {
        if (prev == null) return next
        val a = 1f - kotlin.math.exp(-dtMs / tauMs)
        return (prev + (next - prev) * a).normalize()
    }
}

/**
 * Dwell selection with hysteresis: a target is entered within [entryDeg] and kept until the ray
 * leaves [exitDeg]. Selection completes after [dwellMs] on one target. Progress never transfers
 * between targets or sources; blinks and tracking loss reset it.
 */
class DwellSelector(
    var entryDeg: Float,
    var exitDeg: Float,
    var dwellMs: Long,
    /** Time the ray must stay off every target before another selection (menus: 250 ms). */
    private val rearmMs: Long = 0,
) {
    var current: Int = -1; private set
    private var since = 0L
    private var offSince = -1L
    private var armed = true
    /** 0..1 progress of the current dwell, for the filling halo. */
    var progress = 0f; private set

    fun reset() { current = -1; progress = 0f; since = 0L }

    /** Feeds one sample. Returns the selected target id when a dwell completes. */
    fun update(tMs: Long, ray: LookRay?, targets: List<LookTarget>): Int? {
        if (ray == null) { reset(); offSince = -1L; return null }
        val cur = current
        val keep = if (cur >= 0) targets.firstOrNull { it.id == cur }?.takeIf { LookMath.angleTo(ray, it.center) <= exitDeg } else null
        val target = keep ?: LookMath.nearest(ray, targets, entryDeg)
        if (target == null) {
            reset()
            if (offSince < 0) offSince = tMs
            if (!armed && tMs - offSince >= rearmMs) armed = true
            return null
        }
        offSince = -1L
        if (target.id != current) { current = target.id; since = tMs; progress = 0f }
        if (!armed) { progress = 0f; return null }
        progress = ((tMs - since).toFloat() / dwellMs).coerceIn(0f, 1f)
        if (tMs - since >= dwellMs) {
            val id = target.id
            reset()
            if (rearmMs > 0) armed = false else { current = id; since = Long.MAX_VALUE / 4 }
            return id
        }
        return null
    }
}

/**
 * Fork beacons: left (−1) and right (+1) targets flank the Y at ±8°. 4° entry, 5.5° exit, 220 ms
 * eye or 300 ms head dwell. Latches once per fork; the centre and out-of-window input are ignored.
 */
class ForkLook {
    private val dwell = DwellSelector(ENTRY_DEG, EXIT_DEG, EYE_DWELL_MS)
    private var latchedFork = -1
    private var fork = -1
    private var source = LookSource.MANUAL
    val progress get() = dwell.progress
    val focusedSide get() = dwell.current

    /** Feeds a look sample while fork [forkId] is open. Returns the chosen side once. */
    fun update(tMs: Long, forkId: Int, src: LookSource, ray: LookRay?, left: Vec3, right: Vec3): Int? {
        if (forkId != fork) { fork = forkId; dwell.reset() }
        if (src != source) { source = src; dwell.reset() }
        dwell.dwellMs = if (src == LookSource.HEAD) HEAD_DWELL_MS else EYE_DWELL_MS
        if (forkId == latchedFork || src == LookSource.MANUAL) { dwell.reset(); return null }
        val id = dwell.update(tMs, ray, listOf(LookTarget(-1, left), LookTarget(1, right))) ?: return null
        latchedFork = forkId
        return id
    }

    /** Called when the fork closes or input is interrupted. */
    fun reset() { dwell.reset() }

    companion object {
        const val BEACON_DEG = 8f
        const val ENTRY_DEG = 4f
        const val EXIT_DEG = 5.5f
        const val EYE_DWELL_MS = 220L
        const val HEAD_DWELL_MS = 300L
    }
}

/**
 * Spool focus outside forks: the nearest ordinary spool 0.3–1.2 s ahead within 3° for 160 ms
 * emits one Focus. 1 s cooldown and one pending id at a time.
 */
class SpoolFocus {
    private val dwell = DwellSelector(DEG, DEG, DWELL_MS)
    private var cooldownUntil = 0L
    val focused get() = dwell.current

    fun update(tMs: Long, ray: LookRay?, candidates: List<LookTarget>, pending: Boolean): Int? {
        if (pending || tMs < cooldownUntil) { dwell.reset(); return null }
        val id = dwell.update(tMs, ray, candidates) ?: return null
        cooldownUntil = tMs + COOLDOWN_MS
        return id
    }

    fun reset() = dwell.reset()

    companion object {
        const val DEG = 3f
        const val DWELL_MS = 160L
        const val COOLDOWN_MS = 1000L
    }
}

/**
 * Look calibration: hold the centre then the left and right targets for 400 ms each. Passes with
 * a centre error ≤4° and the correct left/right signs (left target to the left of centre in the
 * board frame).
 */
class LookCalibration(private val boardRight: Vec3) {
    enum class Step { CENTER, LEFT, RIGHT, DONE, FAILED }
    var step = Step.CENTER; private set
    private var since = -1L
    private var centerDir: Vec3? = null
    private val dirs = HashMap<Step, Vec3>()
    var centerErrorDeg = 0f; private set

    fun reset() { step = Step.CENTER; since = -1L; centerDir = null; dirs.clear() }

    /** [targetFor] returns the current target position. Returns the new step. */
    fun update(tMs: Long, ray: LookRay?, target: Vec3): Step {
        if (step == Step.DONE || step == Step.FAILED) return step
        if (ray == null) { since = -1L; return step }
        val a = LookMath.angleTo(ray, target)
        val window = if (step == Step.CENTER) 8f else 12f
        if (a > window) { since = -1L; return step }
        if (since < 0) since = tMs
        if (tMs - since < HOLD_MS) return step
        dirs[step] = ray.dir
        since = -1L
        step = when (step) {
            Step.CENTER -> { centerErrorDeg = a; if (a > MAX_CENTER_ERR) Step.FAILED else Step.LEFT }
            Step.LEFT -> Step.RIGHT
            Step.RIGHT -> if (signsOk()) Step.DONE else Step.FAILED
            else -> step
        }
        return step
    }

    private fun signsOk(): Boolean {
        val c = dirs[Step.CENTER] ?: return false
        val l = dirs[Step.LEFT] ?: return false
        val r = dirs[Step.RIGHT] ?: return false
        return (l - c).dot(boardRight) < 0f && (r - c).dot(boardRight) > 0f
    }

    companion object {
        const val HOLD_MS = 400L
        const val MAX_CENTER_ERR = 4f
    }
}

/**
 * Source arbitration: eye when available, otherwise head aim, otherwise manual buttons. After
 * 350 ms unavailable the next source is offered. Changing source resets all dwell.
 */
class LookArbiter(var eyeEnabled: Boolean, var headEnabled: Boolean) {
    var source = when { eyeEnabled -> LookSource.EYE; headEnabled -> LookSource.HEAD; else -> LookSource.MANUAL }
        private set
    private var eyeMissingSince = -1L
    private var headMissingSince = -1L
    /** Bumps whenever the source changes so consumers can drop partial dwell. */
    var generation = 0; private set

    fun update(tMs: Long, eyeAvailable: Boolean, headAvailable: Boolean): LookSource {
        eyeMissingSince = if (eyeAvailable) -1L else if (eyeMissingSince < 0) tMs else eyeMissingSince
        headMissingSince = if (headAvailable) -1L else if (headMissingSince < 0) tMs else headMissingSince
        val eyeOk = eyeEnabled && (eyeAvailable || tMs - eyeMissingSince < FALLBACK_MS)
        val headOk = headEnabled && (headAvailable || tMs - headMissingSince < FALLBACK_MS)
        val next = when {
            eyeOk && (source == LookSource.EYE || eyeAvailable) -> LookSource.EYE
            headOk -> LookSource.HEAD
            else -> LookSource.MANUAL
        }
        if (next != source) { source = next; generation++ }
        return source
    }

    companion object { const val FALLBACK_MS = 350L }
}

/** Unit-length helper for callers building rays. */
fun Vec3.unit(): Vec3 { val l = sqrt(x * x + y * y + z * z); return if (l > 0f) Vec3(x / l, y / l, z / l) else this }
