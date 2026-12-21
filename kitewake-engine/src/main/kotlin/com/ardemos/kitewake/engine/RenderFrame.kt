package com.ardemos.kitewake.engine

import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rotate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Pool capacities. Slots are bound once and parked disabled; nothing is created in play. */
object Pools {
    val CAPACITY: Map<RecipeId, Int> = linkedMapOf(
        RecipeId.CHUNK to 9, RecipeId.FORK to 1, RecipeId.BEACON_GOLD to 1, RecipeId.BEACON_MINT to 1, RecipeId.HALO to 1,
        RecipeId.BOBBIN to 8, RecipeId.RIPPLE to 4, RecipeId.COMB to 4,
        RecipeId.SPOOL to 12, RecipeId.CAP_SHELL to 2, RecipeId.CAP_DRAFT to 2, RecipeId.CAP_DUET to 2,
        RecipeId.MAST to 8, RecipeId.BLADES to 8, RecipeId.PINWHEEL to 2, RecipeId.SAIL to 2, RecipeId.BALLOON to 2,
        RecipeId.PIP to 1, RecipeId.GHOST to 1, RecipeId.SHADOW to 1, RecipeId.WAVE to 1,
        RecipeId.SHARD to 10, RecipeId.RING to 1, RecipeId.BUBBLE to 1, RecipeId.BEAD to 6,
    )
    val TOTAL get() = CAPACITY.values.sum()
    /** Cap on reward slots (spools + capsules) visible at once. */
    const val MAX_REWARDS = 12
}

/** One pooled instance's transform in game units (z positive behind Pip, −z ahead). */
class Slot {
    var visible = false
    var x = 0f; var y = 0f; var z = 0f
    var qx = 0f; var qy = 0f; var qz = 0f; var qw = 1f
    var scale = 1f

    fun set(x: Float, y: Float, z: Float, scale: Float = 1f) {
        visible = true; this.x = x; this.y = y; this.z = z; this.scale = scale
        qx = 0f; qy = 0f; qz = 0f; qw = 1f
    }

    /** Rotation = yaw(Y) · pitch(X) · roll(Z), radians. */
    fun euler(yaw: Float, pitch: Float, roll: Float) {
        val cy = cos(yaw / 2); val sy = sin(yaw / 2)
        val cp = cos(pitch / 2); val sp = sin(pitch / 2)
        val cr = cos(roll / 2); val sr = sin(roll / 2)
        // q = qy * qx * qz
        val ax = cy * sp; val ay = sy * cp; val az = -sy * sp; val aw = cy * cp // qy*qx
        qw = aw * cr - az * sr
        qx = ax * cr + ay * sr
        qy = ay * cr - ax * sr
        qz = aw * sr + az * cr
    }

    fun quat() = Quat(qx, qy, qz, qw)
    fun hide() { visible = false }
}

/** Presentation switches. Reduced motion fixes FOV, removes shake, banking, particles and drift. */
class RenderSettings {
    var reducedMotion = false
    var showGhost = true
    var sparks = true
    /** 1 = all scenery, 0.5 = half (frame-budget fallback). */
    var sceneryFraction = 1f
    /** Fork look dwell: side being dwelled (−1/+1, 0 none) and 0..1 progress. */
    var lookSide = 0
    var lookProgress = 0f
    /** Larger cues: scales hazard glyph markers and rewards. */
    var largerCues = false
}

/**
 * Builds the visual state for one rendered frame from the simulation, interpolated by [alpha]
 * between the previous and current tick. Reusable: slot arrays are allocated once.
 */
class RenderFrame {
    val slots: Array<Array<Slot>> = Array(RecipeId.entries.size) { i ->
        Array(Pools.CAPACITY[RecipeId.entries[i]] ?: 0) { Slot() }
    }
    /** Pip's animated node poses (Pip local frame, game units), keyed by [PipNodes] names. */
    val pipNodes = LinkedHashMap<String, Pose3>()
    /** Preview camera: sideways shake (game units) and vertical FOV in degrees. */
    var shakeX = 0f; private set
    var fovDeg = BASE_FOV; private set
    /** Interpolated course distance in metres. */
    var distanceM = 0.0; private set
    /** Pip's interpolated body. */
    var pipX = 0f; private set
    var pipFeet = 0f; private set
    /** World-space centres (game units) of the fork beacons, for gaze targets; null when hidden. */
    var beaconLeft: Vec3? = null; private set
    var beaconRight: Vec3? = null; private set
    /** Pickup id → game-unit centre for currently visible ordinary spools (gaze focus targets). */
    val spoolCenters = LinkedHashMap<Int, Vec3>()

    // Effects timeline (in ticks of run.tick).
    private var grazeAt = -1000; private var grazeX = 0f
    private var pulseAt = -1000
    private var ringAt = -1000
    private var hitAt = -1000
    private var landAt = -1000
    private val collectedAt = HashMap<Int, Int>()
    private val collectedFrom = HashMap<Int, Vec3>()
    private var waveGap = 3f
    private var lastT = 0f
    private var wasAirborne = false

    fun slots(id: RecipeId) = slots[id.ordinal]

    /** Feeds the events of one tick (called by the controller after each [Run.tick]). */
    fun onEvents(run: Run, events: List<RunEvent>) {
        val t = run.tick
        for (e in events) when (e) {
            is RunEvent.Graze -> { grazeAt = t; grazeX = run.curSample.x }
            is RunEvent.ForkTaken -> if (e.perfect) pulseAt = t
            is RunEvent.Protected -> if (e.shellBroke) ringAt = t
            is RunEvent.Hit -> hitAt = t
            is RunEvent.SpoolCollected -> markCollected(run, e.pickupId, t)
            is RunEvent.CapsuleCollected -> markCollected(run, e.pickupId, t)
            else -> {}
        }
        val air = run.motion.stance == Stance.JUMP
        if (wasAirborne && !air) landAt = t
        wasAirborne = air
        if (collectedAt.size > 32) {
            val old = collectedAt.filterValues { t - it > 30 }.keys
            old.forEach { collectedAt.remove(it); collectedFrom.remove(it) }
        }
    }

    private fun markCollected(run: Run, id: Int, t: Int) {
        val p = run.course.pickups.firstOrNull { it.id == id } ?: return
        collectedAt[id] = t
        collectedFrom[id] = Vec3(p.x, p.y + 0.25f, 0f)
    }

    fun build(run: Run, alpha: Float, settings: RenderSettings, ghost: Run? = null) {
        for (pool in slots) for (s in pool) s.visible = false
        spoolCenters.clear()
        val a = alpha.coerceIn(0f, 1f)
        val t = run.tick + a
        val dt = (t - lastT).coerceIn(0f, 6f); lastT = t
        val reduced = settings.reducedMotion
        val d = (run.prevDistMm + (run.distMm - run.prevDistMm) * a) / 1000.0
        distanceM = d
        val s0 = run.prevSample; val s1 = run.curSample
        val x = s0.x + (s1.x - s0.x) * a
        val feet = s0.feet + (s1.feet - s0.feet) * a
        pipX = x; pipFeet = feet

        chunks(d)
        rows(run, d, settings)
        pickups(run, d, t, settings)
        pip(run, x, feet, t, reduced)
        effects(run, x, feet, t, settings)
        scenery(run, d, t, settings)

        // Shadow, wave, ghost.
        slots(RecipeId.SHADOW)[0].set(x, 0.004f, 0f, (1f - 0.55f * feet / Tuning.JUMP_HEIGHT).coerceIn(0.4f, 1f))
        if (run.chaseVisible) {
            waveGap += (run.chaseGap - waveGap) * (1f - exp(-dt / 10f))
            val w = slots(RecipeId.WAVE)[0]
            w.set(0f, if (reduced) 0f else sin(t * 0.12f) * 0.08f, waveGap + 0.6f)
        }
        if (ghost != null && settings.showGhost) {
            val gd = ghost.distMm / 1000.0
            val gz = -(gd - d).toFloat()
            val gx = ghost.curSample.x
            val overlap = abs(gz) < 0.7f && abs(gx - x) < 0.7f
            if (!overlap && gz > -Tuning.RENDER_AHEAD_M && gz < Tuning.RENDER_BEHIND_M) {
                slots(RecipeId.GHOST)[0].set(gx, ghost.curSample.feet, gz)
            }
        }

        // Camera feel (Preview only).
        val since = run.tick - hitAt + a
        shakeX = if (reduced || since > 7f) 0f else 0.04f * sin(since * 2.6f) * exp(-since / 3f)
        fovDeg = if (reduced) BASE_FOV else {
            val f = (run.speedMmS() - SpeedProfile.MIN_MM_S).toFloat() / (SpeedProfile.MAX_MM_S - SpeedProfile.MIN_MM_S)
            BASE_FOV + (MAX_FOV - BASE_FOV) * f.coerceIn(0f, 1f)
        }
    }

    private fun chunks(d: Double) {
        val frac = (d % Extents.CHUNK_LEN).toFloat()
        val pool = slots(RecipeId.CHUNK)
        for (k in pool.indices) pool[k].set(0f, 0f, 1f + frac - Extents.CHUNK_LEN * k)
    }

    private fun rows(run: Run, d: Double, settings: RenderSettings) {
        var bob = 0; var rip = 0; var comb = 0
        beaconLeft = null; beaconRight = null
        for (row in run.course.rows) {
            val ahead = (row.distMm / 1000.0 - d).toFloat()
            if (ahead < -Tuning.RENDER_BEHIND_M) continue
            if (ahead > Tuning.RENDER_AHEAD_M) break
            val z = -ahead
            when (row.kind) {
                RowKind.SINGLE -> if (bob < 8) slots(RecipeId.BOBBIN)[bob++].set(Tuning.laneX(row.lane), 0f, z)
                RowKind.TWIN -> {
                    if (bob < 8) slots(RecipeId.BOBBIN)[bob++].set(Tuning.laneX(-1), 0f, z)
                    if (bob < 8) slots(RecipeId.BOBBIN)[bob++].set(Tuning.laneX(1), 0f, z)
                }
                RowKind.RIPPLE -> if (rip < 4) slots(RecipeId.RIPPLE)[rip++].set(0f, 0f, z)
                RowKind.COMB -> if (comb < 4) slots(RecipeId.COMB)[comb++].set(0f, 0f, z)
                RowKind.FORK -> if (ahead > -2f) {
                    slots(RecipeId.FORK)[0].set(0f, 0f, z)
                    if (ahead > 0f) {
                        val gold = slots(RecipeId.BEACON_GOLD)[0]; val mint = slots(RecipeId.BEACON_MINT)[0]
                        val bz = z - BEACON_AHEAD
                        val bob2 = sin(run.tick * 0.08f) * 0.08f
                        val left = Vec3(-BEACON_X, BEACON_Y + bob2, bz); val right = Vec3(BEACON_X, BEACON_Y - bob2, bz)
                        val goldPos = if (row.goldSide < 0) left else right
                        val mintPos = if (row.goldSide < 0) right else left
                        gold.set(goldPos.x, goldPos.y, goldPos.z, if (settings.largerCues) 1.3f else 1f)
                        gold.euler(run.tick * 0.05f, 0f, 0f)
                        mint.set(mintPos.x, mintPos.y, mintPos.z, if (settings.largerCues) 1.3f else 1f)
                        mint.euler(-run.tick * 0.05f, 0f, 0f)
                        beaconLeft = left; beaconRight = right
                        if (settings.lookSide != 0 && settings.lookProgress > 0f) {
                            val p = if (settings.lookSide < 0) left else right
                            slots(RecipeId.HALO)[0].set(p.x, p.y, p.z + 0.05f, 0.4f + settings.lookProgress * 0.9f)
                        }
                        if (run.forkChoice != 0) {
                            val chosen = if (run.forkChoice < 0) left else right
                            slots(RecipeId.HALO)[0].set(chosen.x, chosen.y, chosen.z + 0.05f, 1.35f)
                        }
                    }
                }
                else -> {}
            }
        }
    }

    private fun pickups(run: Run, d: Double, t: Float, settings: RenderSettings) {
        var spool = 0; val caps = IntArray(3); var rewards = 0
        val focusId = run.focusedPickup
        var focusPos: Vec3? = null
        for (p in run.course.pickups) {
            val ahead = (p.distMm / 1000.0 - d).toFloat()
            if (ahead > Tuning.RENDER_AHEAD_M) break
            val collectedTick = collectedAt[p.id]
            if (p.collected) {
                // Fly into Pip and shrink for 10 ticks.
                if (collectedTick != null && !settings.reducedMotion) {
                    val u = ((t - collectedTick) / 10f)
                    val from = collectedFrom[p.id]
                    if (u in 0f..1f && from != null && rewards < Pools.MAX_REWARDS) {
                        val target = Vec3(pipX, pipFeet + 0.7f, 0f)
                        val pos = from + (target - from) * (u * u)
                        val slot = rewardSlot(p, spool, caps) ?: continue
                        if (p.kind == PickupKind.SPOOL) spool++ else caps[p.power!!.ordinal]++
                        rewards++
                        slot.set(pos.x, pos.y, pos.z, (1f - 0.7f * u) * (if (settings.largerCues) 1.25f else 1f))
                    }
                }
                continue
            }
            if (ahead < -2f || rewards >= Pools.MAX_REWARDS) continue
            val slot = rewardSlot(p, spool, caps) ?: continue
            if (p.kind == PickupKind.SPOOL) spool++ else caps[p.power!!.ordinal]++
            rewards++
            val bobY = if (settings.reducedMotion) 0f else sin(t * 0.09f + p.id) * 0.05f
            slot.set(p.x, p.y + 0.22f + bobY, -ahead, if (settings.largerCues) 1.25f else 1f)
            slot.euler(if (settings.reducedMotion) 0.4f else t * 0.07f, 0f, 0f)
            if (p.kind == PickupKind.SPOOL) spoolCenters[p.id] = Vec3(p.x, p.y + 0.22f, -ahead)
            if (p.id == focusId) focusPos = Vec3(p.x, p.y + 0.22f, -ahead)
        }
        // Focus thread: beads from Pip's chest to the focused spool.
        val fp = focusPos
        if (fp != null) {
            val from = Vec3(pipX, pipFeet + 0.7f, 0f)
            val beads = slots(RecipeId.BEAD)
            for (i in beads.indices) {
                val u = (i + 1f) / (beads.size + 1f)
                val pos = from + (fp - from) * u
                beads[i].set(pos.x, pos.y + sin(u * PI.toFloat()) * 0.3f, pos.z)
            }
        }
    }

    private fun rewardSlot(p: Pickup, spool: Int, caps: IntArray): Slot? = when (p.kind) {
        PickupKind.SPOOL -> slots(RecipeId.SPOOL).getOrNull(spool)
        PickupKind.CAPSULE -> when (p.power) {
            PowerType.SHELL -> slots(RecipeId.CAP_SHELL)
            PowerType.DRAFT -> slots(RecipeId.CAP_DRAFT)
            else -> slots(RecipeId.CAP_DUET)
        }.getOrNull(caps[(p.power ?: PowerType.SHELL).ordinal])
    }

    private fun pip(run: Run, x: Float, feet: Float, t: Float, reduced: Boolean) {
        val m = run.motion
        // Lean: ease the wing bank only while stepping (collision stays linear).
        var roll = 0f
        if (m.stepLeft > 0 && !reduced) {
            val u = (Tuning.STEP_TICKS - m.stepLeft).toFloat() / Tuning.STEP_TICKS
            val dir = if (m.lane > m.fromLane) 1f else -1f
            roll = -dir * LEAN_RAD * sin(u * PI.toFloat())
        }
        // Fork sweep: out along the chosen arm, bank 16°, straighten and rejoin in 0.65 s.
        var sweepX = 0f
        if (run.turnTicks > 0) {
            val u = 1f - run.turnTicks.toFloat() / Tuning.TURN_VISUAL_TICKS
            val e = sin(u * PI.toFloat())
            sweepX = run.turnSide * 1.2f * e
            if (!reduced) roll = -run.turnSide * TURN_BANK_RAD * e
        } else if (run.openFork != null && run.forkChoice != 0 && !reduced) {
            roll = -run.forkChoice * TURN_BANK_RAD * 0.35f
        }
        // Hit recoil.
        val since = run.tick - hitAt
        val recoil = if (since in 0..14) sin(since / 14f * PI.toFloat()) * 0.35f else 0f
        val slide = m.stance == Stance.SLIDE
        val pitch = if (slide) -0.95f else if (m.stance == Stance.JUMP) 0.18f * cos(m.stanceTicks / 48f * PI.toFloat()) else 0f
        val pipSlot = slots(RecipeId.PIP)[0]
        pipSlot.set(x + sweepX, feet + (if (slide) 0.12f else 0f), recoil, if (slide) 0.82f else 1f)
        pipSlot.euler(0f, pitch, roll)

        // Wings: idle glide, pump ±12° on landing, fold flat during slide.
        val landSince = run.tick - landAt
        val pump = if (landSince in 0..18 && !reduced) 12f * sin(landSince / 18f * 2f * PI.toFloat()) * (1f - landSince / 18f) else 0f
        val idle = if (reduced) 0f else 5f * sin(t * 0.18f)
        val air = if (m.stance == Stance.JUMP) 14f * sin(m.stanceTicks / 48f * PI.toFloat()) else 0f
        val flap = Math.toRadians((10f + idle + pump + air).toDouble()).toFloat()
        val fold = if (slide) 1.1f else 0f
        wing(PipNodes.WING_L, PipNodes.EDGE_L, PipNodes.SHOULDER_L, -1f, flap, fold)
        wing(PipNodes.WING_R, PipNodes.EDGE_R, PipNodes.SHOULDER_R, 1f, flap, fold)
        // Streamer sway.
        val sway = if (reduced) 0f else 0.22f * sin(t * 0.11f) - roll * 0.6f
        streamer(PipNodes.STREAMER_A, PipNodes.STREAMER_ROOT_A, PipNodes.STREAMER_LEN, sway, 0.10f)
        streamer(PipNodes.STREAMER_B, PipNodes.STREAMER_ROOT_B, PipNodes.STREAMER_LEN * 0.8f, -sway * 0.8f, 0.16f)
    }

    private fun wing(node: String, edge: String, shoulder: Vec3, side: Float, flap: Float, fold: Float) {
        val q = (Quats.yaw(-side * fold) * Quats.axisAngle(Vec3(0f, 0f, 1f), side * flap))
        val hs = PipNodes.WING_SPAN / 2
        pipNodes[node] = Pose3(shoulder + q.rotate(Vec3(side * hs, 0f, 0f)), q)
        pipNodes[edge] = Pose3(shoulder + q.rotate(Vec3(side * hs, 0f, -PipNodes.WING_CHORD / 2)), q)
    }

    private fun streamer(node: String, root: Vec3, len: Float, yaw: Float, droop: Float) {
        val q = Quats.yaw(yaw) * Quats.axisAngle(Vec3(1f, 0f, 0f), droop)
        pipNodes[node] = Pose3(root + q.rotate(Vec3(0f, 0f, len / 2)), q)
    }

    private fun effects(run: Run, x: Float, feet: Float, t: Float, settings: RenderSettings) {
        val shards = slots(RecipeId.SHARD)
        var used = 0
        val particles = settings.sparks && !settings.reducedMotion
        // Graze: six diamond shards for 240 ms.
        val g = t - grazeAt
        if (particles && g in 0f..14f) {
            val u = g / 14f
            for (i in 0 until 6) {
                val ang = i / 6f * 2f * PI.toFloat()
                shards[used++].set(grazeX + cos(ang) * 0.9f * u, feet + 0.6f + sin(ang) * 0.7f * u, 0.2f * u, 1.2f - u)
            }
        }
        // Perfect turn: a pulse travelling up both seams.
        val pu = t - pulseAt
        if (particles && pu in 0f..30f) {
            val z = -pu / 30f * 24f
            for (sx in floatArrayOf(-0.7f, 0.7f)) if (used < shards.size) shards[used++].set(sx, 0.08f, z, 1.6f)
            for (sx in floatArrayOf(-0.7f, 0.7f)) if (used < shards.size) shards[used++].set(sx, 0.08f, z + 1.2f, 1.1f)
        }
        // Shield break ring.
        val r = t - ringAt
        if (particles && r in 0f..20f) slots(RecipeId.RING)[0].set(x, feet + 0.6f, 0f, 0.5f + r / 20f * 2f)
        // Shell bubble while active.
        val shell = run.powers.remaining[PowerType.SHELL.ordinal]
        if (shell > 0) {
            val blink = shell < 120 && (shell / 8) % 2 == 0
            if (!blink) {
                val b = slots(RecipeId.BUBBLE)[0]
                b.set(x, feet + 0.55f, 0f, 1f + if (settings.reducedMotion) 0f else 0.05f * sin(t * 0.3f))
                b.euler(0f, 0.25f, 0f)
            }
        }
    }

    private fun scenery(run: Run, d: Double, t: Float, settings: RenderSettings) {
        val drift = if (settings.reducedMotion) 0.0 else d * 0.35
        val masts = slots(RecipeId.MAST); val blades = slots(RecipeId.BLADES)
        val count = (masts.size * settings.sceneryFraction).toInt().coerceIn(0, masts.size)
        for (k in 0 until count) {
            val pair = k / 2
            val side = if (k % 2 == 0) -1f else 1f
            val z = (((pair * 12.0 + drift) % 48.0) - 44.0).toFloat()
            val mx = side * (5.6f + (pair % 2) * 1.6f)
            masts[k].set(mx, -1.5f, z)
            blades[k].set(mx, 5.5f, z * 1f, 1f)
            blades[k].euler(0f, 0f, if (settings.reducedMotion) 0.3f else t * 0.04f * side + pair)
        }
        // Rotating silhouettes every 30 s: coral pinwheel, mint sail, lavender balloon.
        val variant = (run.activeTick / 1800) % 3
        val id = when (variant) { 0 -> RecipeId.PINWHEEL; 1 -> RecipeId.SAIL; else -> RecipeId.BALLOON }
        val pool = slots(id)
        val n = if (settings.sceneryFraction < 1f) 1 else pool.size
        for (k in 0 until n) {
            val side = if (k % 2 == 0) -1f else 1f
            val z = (((k * 23.0 + 10 + drift * 0.6) % 48.0) - 44.0).toFloat()
            pool[k].set(side * 8.5f, 4.2f + if (settings.reducedMotion) 0f else sin(t * 0.03f + k) * 0.4f, z)
            if (id == RecipeId.PINWHEEL) pool[k].euler(0f, 0f, if (settings.reducedMotion) 0f else t * 0.06f)
        }
    }

    companion object {
        const val BASE_FOV = 56f
        const val MAX_FOV = 61f
        const val LEAN_RAD = 0.35f
        val TURN_BANK_RAD = Math.toRadians(16.0).toFloat()
        const val BEACON_X = 2.3f
        const val BEACON_Y = 2.6f
        const val BEACON_AHEAD = 2.5f

        private val OBSTACLES = setOf(RecipeId.BOBBIN, RecipeId.RIPPLE, RecipeId.COMB)
        private val REWARDS = setOf(RecipeId.SPOOL, RecipeId.CAP_SHELL, RecipeId.CAP_DRAFT, RecipeId.CAP_DUET)
        private val FLOATERS = setOf(RecipeId.PINWHEEL, RecipeId.SAIL, RecipeId.BALLOON)
        const val MAX_OBSTACLE_ROWS = 4

        /**
         * Worst-case visible primitive parts: every always-on pool full, plus four obstacle rows of
         * the heaviest template, twelve of the heaviest reward and one floater variant.
         */
        fun worstCaseParts(models: Map<RecipeId, com.ardemos.core.logic.Model>): Int {
            fun parts(id: RecipeId) = models[id]?.parts?.size ?: 0
            val base = Pools.CAPACITY.entries.filter { it.key !in OBSTACLES && it.key !in REWARDS && it.key !in FLOATERS }
                .sumOf { (id, n) -> n * parts(id) }
            val row = maxOf(2 * parts(RecipeId.BOBBIN), parts(RecipeId.RIPPLE), parts(RecipeId.COMB))
            val reward = REWARDS.maxOf { parts(it) }
            val floater = FLOATERS.maxOf { parts(it) } * (Pools.CAPACITY[RecipeId.PINWHEEL] ?: 0)
            return base + MAX_OBSTACLE_ROWS * row + Pools.MAX_REWARDS * reward + floater
        }
    }
}
