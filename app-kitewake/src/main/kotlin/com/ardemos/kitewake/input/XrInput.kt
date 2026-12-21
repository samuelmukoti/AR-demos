package com.ardemos.kitewake.input

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.xr.arcore.ArDevice
import androidx.xr.arcore.Eye
import androidx.xr.arcore.Hand
import androidx.xr.arcore.HandJointType
import androidx.xr.arcore.TrackingState
import androidx.xr.runtime.DeviceTrackingMode
import androidx.xr.runtime.EyeTrackingMode
import androidx.xr.runtime.HandTrackingMode
import androidx.xr.runtime.PlaneTrackingMode
import androidx.xr.runtime.Session
import androidx.xr.runtime.SessionConfigureSuccess
import androidx.xr.runtime.XrDevice
import androidx.xr.runtime.math.Pose
import androidx.xr.scenecore.scene
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Quat
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rotate
import com.ardemos.core.logic.transformPoint
import com.ardemos.kitewake.KiteSettings
import com.ardemos.kitewake.PauseReason
import com.ardemos.kitewake.PlayUi
import com.ardemos.kitewake.RunController
import com.ardemos.kitewake.engine.Command
import com.ardemos.kitewake.engine.EyeSample
import com.ardemos.kitewake.engine.ForkLook
import com.ardemos.kitewake.engine.HandCalibrator
import com.ardemos.kitewake.engine.HandRecognizer
import com.ardemos.kitewake.engine.HandSample
import com.ardemos.kitewake.engine.HandSignal
import com.ardemos.kitewake.engine.InputSource
import com.ardemos.kitewake.engine.LookArbiter
import com.ardemos.kitewake.engine.LookCalibration
import com.ardemos.kitewake.engine.LookMath
import com.ardemos.kitewake.engine.LookRay
import com.ardemos.kitewake.engine.LookSource
import com.ardemos.kitewake.engine.LookTarget
import com.ardemos.kitewake.engine.RenderFrame
import com.ardemos.kitewake.engine.SpoolFocus
import com.ardemos.kitewake.engine.Tuning
import com.ardemos.kitewake.render.XrPool
import kotlin.time.ComparableTimeMark

/** Status of one opt-in XR feature, shown in the control panel. */
enum class FeatureStatus(val label: String) {
    OFF("Off"), ASKING("Asking"), DENIED("Declined"), UNSUPPORTED("Not on this device"), FAILED("Unavailable"),
    ACTIVE("On"), NOT_SEEN("Not seen"),
}

/** Compose-observable XR input status. Written on transitions only, never per sample. */
@Stable
class XrInputState {
    var hands by mutableStateOf(FeatureStatus.OFF)
    var look by mutableStateOf(FeatureStatus.OFF)
    var lookSource by mutableStateOf(LookSource.MANUAL)
    var planes by mutableStateOf(FeatureStatus.OFF)
    var handProgress by mutableFloatStateOf(0f)
    var handCalibrated by mutableStateOf(false)
    var lookStep by mutableStateOf(LookCalibration.Step.CENTER)
    /** Bumped to restart calibration (recenter button, pad moved). */
    var recalibrate by mutableStateOf(0)
}

private const val P_HAND = "android.permission.HAND_TRACKING"
private const val P_EYE = "android.permission.EYE_TRACKING_FINE"
private const val P_HEAD = "android.permission.HEAD_TRACKING"
private const val P_SCENE = "android.permission.SCENE_UNDERSTANDING_COARSE"
private const val TAG = "KitewakeXrInput"

private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

private fun Pose.toP() = Pose3(Vec3(translation.x, translation.y, translation.z), Quat(rotation.x, rotation.y, rotation.z, rotation.w))

/**
 * The one coordinator for session configuration while spatial and resumed. Requests only
 * opted-in, supported features, configures incrementally from the last success, drops just the
 * failing feature, and restores the fields it changed on teardown. Never creates a session.
 */
@Composable
fun XrInputCoordinator(
    session: Session,
    settings: KiteSettings,
    controller: RunController,
    pool: XrPool,
    state: XrInputState,
) {
    val context = LocalContext.current
    val device = remember { runCatching { XrDevice.getCurrentDevice(context) }.getOrNull() }
    val handsSupported = remember { runCatching { device?.isHandTrackingModeSupported(HandTrackingMode.BOTH) }.getOrNull() ?: true }
    val eyesSupported = remember { runCatching { device?.isEyeTrackingModeSupported(EyeTrackingMode.FINE_TRACKING) }.getOrNull() ?: false }

    var grants by remember { mutableStateOf(setOf(P_HAND, P_EYE, P_HEAD, P_SCENE).filter { granted(context, it) }.toSet()) }
    var askedFirst by remember { mutableStateOf(false) }
    var askedHead by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        grants = grants + res.filterValues { it }.keys - res.filterValues { !it }.keys
    }
    // Round one: hands, fine eyes (if supported) and scene understanding, for opted-in features.
    LaunchedEffect(settings.xrHands, settings.xrLook, settings.xrSnap) {
        val want = buildList {
            if (settings.xrHands && handsSupported && P_HAND !in grants) add(P_HAND)
            if (settings.xrLook && eyesSupported && P_EYE !in grants) add(P_EYE)
            if (settings.xrSnap && P_SCENE !in grants) add(P_SCENE)
        }
        if (want.isNotEmpty() && !askedFirst) { askedFirst = true; runCatching { launcher.launch(want.toTypedArray()) } }
    }
    // Round two: head aim, only if eyes are unsupported or declined.
    val eyeUsable = settings.xrLook && eyesSupported && P_EYE in grants
    LaunchedEffect(askedFirst, grants, settings.xrLook) {
        if (settings.xrLook && !eyeUsable && askedFirst && !askedHead && P_HEAD !in grants) {
            askedHead = true; runCatching { launcher.launch(arrayOf(P_HEAD)) }
        }
    }

    val wantHands = settings.xrHands && handsSupported && P_HAND in grants
    val wantEyes = eyeUsable
    val wantHead = settings.xrLook && P_HEAD in grants
    val wantPlanes = settings.xrSnap && P_SCENE in grants
    state.hands = when { !settings.xrHands -> FeatureStatus.OFF; !handsSupported -> FeatureStatus.UNSUPPORTED; P_HAND !in grants -> if (askedFirst) FeatureStatus.DENIED else FeatureStatus.ASKING; else -> state.hands.takeIf { it == FeatureStatus.ACTIVE || it == FeatureStatus.NOT_SEEN || it == FeatureStatus.FAILED } ?: FeatureStatus.ASKING }

    val sampler = remember(session) { XrSampler(session, controller, pool, state) }

    // Incremental configuration; restore owned fields on teardown.
    DisposableEffect(session, wantHands, wantEyes, wantHead, wantPlanes) {
        val owned = ArrayList<String>()
        fun attempt(name: String, f: () -> androidx.xr.runtime.Config): Boolean {
            val r = runCatching { session.configure(f()) }.onFailure { Log.w(TAG, "configure $name failed", it) }.getOrNull()
            val ok = r is SessionConfigureSuccess
            if (ok) owned += name else Log.w(TAG, "configure $name: $r")
            return ok
        }
        if (wantHands) state.hands = if (attempt("hands") { session.config.copy(handTracking = HandTrackingMode.BOTH) }) FeatureStatus.ACTIVE else FeatureStatus.FAILED
        val eyesOk = wantEyes && attempt("eyes") { session.config.copy(eyeTracking = EyeTrackingMode.FINE_TRACKING) }
        val headOk = wantHead && attempt("head") { session.config.copy(deviceTracking = DeviceTrackingMode.SPATIAL) }
        state.look = when { !settings.xrLook -> FeatureStatus.OFF; eyesOk || headOk -> FeatureStatus.ACTIVE; wantEyes || wantHead -> FeatureStatus.FAILED; else -> FeatureStatus.DENIED }
        state.planes = if (!settings.xrSnap) FeatureStatus.OFF else if (wantPlanes && attempt("planes") { session.config.copy(planeTracking = PlaneTrackingMode.HORIZONTAL_AND_VERTICAL) }) FeatureStatus.ACTIVE else FeatureStatus.DENIED
        sampler.eyesEnabled = eyesOk
        sampler.headEnabled = headOk
        sampler.handsEnabled = wantHands && state.hands == FeatureStatus.ACTIVE
        onDispose {
            for (name in owned) runCatching {
                session.configure(when (name) {
                    "hands" -> session.config.copy(handTracking = HandTrackingMode.DISABLED)
                    "eyes" -> session.config.copy(eyeTracking = EyeTrackingMode.DISABLED)
                    "head" -> session.config.copy(deviceTracking = DeviceTrackingMode.DISABLED)
                    else -> session.config.copy(planeTracking = PlaneTrackingMode.DISABLED)
                })
            }
        }
    }

    sampler.leftHanded = settings.leftHanded
    sampler.seated = settings.seated
    LaunchedEffect(state.recalibrate) { sampler.recalibrate() }
    LaunchedEffect(session, sampler) {
        // Fresh session updates drive sampling; equal StateFlow values may conflate, so the
        // heartbeat uses the CoreState time mark rather than the number of callbacks.
        session.state.collect { core -> sampler.sample(core.timeMark) }
    }
}

/** Samples hands, eyes and head on each session update and turns them into commands. */
class XrSampler(
    private val session: Session,
    private val controller: RunController,
    private val pool: XrPool,
    private val state: XrInputState,
) {
    var handsEnabled = false
    var eyesEnabled = false
    var headEnabled = false
    var leftHanded = false
    var seated = true

    private var origin: ComparableTimeMark? = null
    private val calibrator = HandCalibrator()
    private var recognizer: HandRecognizer? = null
    private var handFirstEnabledNs = -1L
    private var handSeen = false
    private val arbiter = LookArbiter(eyeEnabled = true, headEnabled = true)
    private var lastGen = 0
    private var smoothed: Vec3? = null
    private var lastLookMs = 0L
    private val forkLook = ForkLook()
    private val spoolFocus = SpoolFocus()
    private var lookCalib: LookCalibration? = null

    fun recalibrate() {
        calibrator.reset(); recognizer = null
        state.handCalibrated = false; state.handProgress = 0f
        lookCalib = null; state.lookStep = LookCalibration.Step.CENTER
        pool.calibrationTarget = null
    }

    fun sample(mark: ComparableTimeMark) {
        val o = origin ?: mark.also { origin = it }
        val tNs = (mark - o).inWholeNanoseconds
        val tMs = tNs / 1_000_000L
        val pad = pool.padPose() ?: return
        val right = pad.rotation.rotate(Vec3(1f, 0f, 0f)).let { Vec3(it.x, 0f, it.z).normalize() }
        val up = Vec3(0f, 1f, 0f)
        val stage = controller.stage
        val run = controller.run

        // Hands.
        if (handsEnabled) {
            if (handFirstEnabledNs < 0) handFirstEnabledNs = tNs
            val hs = handSample(tNs)
            if (hs != null && hs.tracked) handSeen = true
            if (!handSeen && tNs - handFirstEnabledNs > 2_000_000_000L && state.hands == FeatureStatus.ACTIVE) state.hands = FeatureStatus.NOT_SEEN
            if (handSeen && state.hands == FeatureStatus.NOT_SEEN) state.hands = FeatureStatus.ACTIVE
            val rec = recognizer
            if (hs != null) {
                if (rec == null) {
                    val n = calibrator.add(hs)
                    val p = (calibrator.progress * 10).toInt() / 10f
                    if (p != state.handProgress) state.handProgress = p
                    if (n != null) {
                        recognizer = HandRecognizer(n, right, up, seated)
                        state.handCalibrated = true
                    }
                } else {
                    rec.seated = seated
                    rec.forkOpen = run?.openFork != null
                    rec.enabled = stage == PlayUi.Stage.RUNNING
                    rec.update(hs)?.let { dispatch(it) }
                }
            }
            recognizer?.heartbeat(tNs)?.let { dispatch(it) }
        }

        // Look: eyes, then head aim, then manual buttons.
        if (eyesEnabled || headEnabled) {
            arbiter.eyeEnabled = eyesEnabled; arbiter.headEnabled = headEnabled
            val eyeRay = if (eyesEnabled) eyeRay() else null
            val headRay = if (headEnabled) headRay() else null
            val src = arbiter.update(tMs, eyeRay != null, headRay != null)
            if (arbiter.generation != lastGen) { lastGen = arbiter.generation; smoothed = null; forkLook.reset(); spoolFocus.reset() }
            if (src != state.lookSource) state.lookSource = src
            val raw = when (src) { LookSource.EYE -> eyeRay; LookSource.HEAD -> headRay; LookSource.MANUAL -> null }
            val ray = raw?.let { r ->
                val d = LookMath.smooth(smoothed, r.dir, (tMs - lastLookMs).coerceIn(0L, 100L).toFloat(), 50f)
                smoothed = d
                LookRay(r.origin, d)
            }
            if (raw == null) smoothed = null
            lastLookMs = tMs
            look(tMs, src, ray, pad, right)
        } else if (state.lookSource != LookSource.MANUAL) state.lookSource = LookSource.MANUAL
    }

    private fun dispatch(s: HandSignal) {
        when (s) {
            is HandSignal.Step -> controller.submit(Command.Step(s.dir), InputSource.HAND)
            HandSignal.Jump -> controller.submit(Command.Jump, InputSource.HAND)
            HandSignal.Slide -> controller.submit(Command.Slide, InputSource.HAND)
            HandSignal.Power -> controller.submit(Command.Activate, InputSource.HAND)
            HandSignal.Lost -> controller.pause(PauseReason.HAND_LOST)
            HandSignal.Ready -> if (controller.stage == PlayUi.Stage.PAUSED && controller.ui.value.pauseReason == PauseReason.HAND_LOST) controller.beginCountdown()
        }
    }

    private fun toActivity(p: Pose): Pose3? = runCatching {
        session.scene.perceptionSpace.transformPoseTo(p, session.scene.activitySpace).toP()
    }.getOrNull()

    private fun handSample(tNs: Long): HandSample? = runCatching {
        val hand = (if (leftHanded) Hand.left(session) else Hand.right(session))
        val st = hand.state.value
        val tracked = st.trackingState == TrackingState.TRACKING
        val j = st.handJoints
        fun joint(t: HandJointType) = j[t]?.let { toActivity(it)?.translation }
        HandSample(tNs, tracked, joint(HandJointType.PALM), joint(HandJointType.WRIST), joint(HandJointType.THUMB_TIP), joint(HandJointType.INDEX_TIP))
    }.getOrNull()

    private fun eyeRay(): LookRay? = runCatching {
        fun eye(e: Eye): EyeSample? {
            val s = e.state.value
            val p = toActivity(s.pose) ?: return null
            return EyeSample(p.translation, p.rotation, s.isOpen, s.trackingState == TrackingState.TRACKING)
        }
        LookMath.eyeRay(eye(Eye.left(session)), eye(Eye.right(session)))
    }.getOrNull()

    private fun headRay(): LookRay? = runCatching {
        val s = ArDevice.getInstance(session).state.value
        if (s.trackingState != TrackingState.TRACKING) return@runCatching null
        val p = toActivity(s.devicePose) ?: return@runCatching null
        LookMath.headRay(p.translation, p.rotation)
    }.getOrNull()

    private fun look(tMs: Long, src: LookSource, ray: LookRay?, pad: Pose3, right: Vec3) {
        val stage = controller.stage
        val run = controller.run
        fun activity(game: Vec3) = pad.transformPoint(pool.toPadLocal(game))
        // Calibration in setup: centre, then left and right targets, 400 ms each.
        if (stage == PlayUi.Stage.SETUP && src != LookSource.MANUAL) {
            val cal = lookCalib ?: LookCalibration(right).also { lookCalib = it }
            val target = when (cal.step) {
                LookCalibration.Step.CENTER -> Vec3(0f, RenderFrame.BEACON_Y, -20f)
                LookCalibration.Step.LEFT -> Vec3(-RenderFrame.BEACON_X * 1.5f, RenderFrame.BEACON_Y, -20f)
                LookCalibration.Step.RIGHT -> Vec3(RenderFrame.BEACON_X * 1.5f, RenderFrame.BEACON_Y, -20f)
                else -> null
            }
            pool.calibrationTarget = target
            if (target != null) {
                val step = cal.update(tMs, ray, activity(target))
                if (step != state.lookStep) state.lookStep = step
                if (step == LookCalibration.Step.FAILED) { lookCalib = null } // retry from centre
            }
            return
        }
        pool.calibrationTarget = null
        val calibrated = state.lookStep == LookCalibration.Step.DONE
        if (run == null || stage != PlayUi.Stage.RUNNING || !calibrated) { controller.settings.lookSide = 0; controller.settings.lookProgress = 0f; return }
        val fork = run.openFork
        val frame = controller.frame
        if (fork != null) {
            val l = frame.beaconLeft; val r = frame.beaconRight
            if (l == null || r == null) return
            val side = forkLook.update(tMs, fork.id, src, ray, activity(l), activity(r))
            controller.settings.lookSide = forkLook.focusedSide.takeIf { it == -1 || it == 1 } ?: 0
            controller.settings.lookProgress = forkLook.progress
            if (side != null) controller.submit(Command.Turn(side, fork.id), if (src == LookSource.HEAD) InputSource.HEAD else InputSource.EYE)
            return
        }
        controller.settings.lookSide = 0; controller.settings.lookProgress = 0f
        // Spool focus: ordinary spools 0.3–1.2 s ahead within 3° for 160 ms.
        val now = run.activeTick
        val candidates = run.course.pickups.filter { it.kind == com.ardemos.kitewake.engine.PickupKind.SPOOL && !it.collected && it.tick - now in Tuning.FOCUS_MIN_TICKS..Tuning.FOCUS_MAX_TICKS }
            .mapNotNull { p -> frame.spoolCenters[p.id]?.let { LookTarget(p.id, activity(it)) } }
        spoolFocus.update(tMs, ray, candidates, pending = run.focusedPickup >= 0)?.let { id ->
            controller.submit(Command.Focus(id), if (src == LookSource.HEAD) InputSource.HEAD else InputSource.EYE)
        }
    }
}
