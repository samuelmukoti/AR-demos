package com.ardemos.kitewake.render

import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.xr.compose.platform.LocalSession
import androidx.xr.compose.platform.requestHomeSpace
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.width
import androidx.xr.runtime.Session
import androidx.xr.runtime.math.Pose
import androidx.xr.runtime.math.Quaternion
import androidx.xr.runtime.math.Vector3
import androidx.xr.scenecore.AnchorPlacement
import androidx.xr.scenecore.Entity
import androidx.xr.scenecore.EntityMoveListener
import androidx.xr.scenecore.MovableComponent
import androidx.xr.scenecore.PlaneOrientation
import androidx.xr.scenecore.PlaneSemanticType
import androidx.xr.scenecore.scene
import com.ardemos.core.xr.Chip
import com.ardemos.core.xr.DemoMode
import com.ardemos.core.xr.DemoModeState
import com.ardemos.core.xr.Edge
import com.ardemos.core.xr.EdgeOrbiter
import com.ardemos.core.xr.GlassCard
import com.ardemos.core.xr.GlowButton
import com.ardemos.core.xr.Suite
import com.ardemos.kitewake.KitewakeViewModel
import com.ardemos.kitewake.PauseReason
import com.ardemos.kitewake.PlayUi
import com.ardemos.kitewake.engine.Command
import com.ardemos.kitewake.engine.InputSource
import com.ardemos.kitewake.engine.LookCalibration
import com.ardemos.kitewake.engine.LookSource
import com.ardemos.kitewake.engine.TeachAction
import com.ardemos.kitewake.input.FeatureStatus
import com.ardemos.kitewake.input.XrInputCoordinator
import com.ardemos.kitewake.input.XrInputState
import com.ardemos.kitewake.ui.ChaseGauge
import com.ardemos.kitewake.ui.ControlButton
import com.ardemos.kitewake.ui.Countdown
import com.ardemos.kitewake.ui.InputLabel
import com.ardemos.kitewake.ui.PowerButton
import com.ardemos.kitewake.ui.ResultsCard
import com.ardemos.kitewake.ui.ScoreBlock
import com.ardemos.kitewake.ui.UpcomingCue
import com.ardemos.kitewake.ui.UpcomingLabel
import com.ardemos.kitewake.ui.cueText
import com.ardemos.kitewake.ui.upcomingLabel
import kotlinx.coroutines.launch

private const val TAG = "KitewakeXr"

/** Initial pad pose: centre of the recommended content box, 0.32 m lower, a little nearer. */
private fun initialPadPose(session: Session): Pose = runCatching {
    val box = session.scene.activitySpace.recommendedContentBoxInFullSpace
    Pose(Vector3((box.min.x + box.max.x) / 2f, (box.min.y + box.max.y) / 2f - 0.32f, (box.min.z + box.max.z) / 2f + 0.15f), Quaternion.Identity)
}.getOrDefault(Pose(Vector3(0f, -0.32f, -0.7f), Quaternion.Identity))

/**
 * Android XR (XREAL Aura): the course is a Full Space SceneCore volume on a movable pad, driven
 * by a main-thread frame loop while resumed. A 560×112 dp HUD sits above the track and the large
 * clickable controls (puck, point and pinch all work) below it. Hands steer, eyes or head aim
 * choose branches, and every action also has a button.
 */
@Composable
fun XrRunnerStage(vm: KitewakeViewModel, modeState: DemoModeState) {
    val session = LocalSession.current
    val controller = vm.controller
    if (session == null) {
        XrUnavailable(onRetry = {}, onPreview = { modeState.select(DemoMode.PREVIEW) })
        return
    }
    var attempt by remember { mutableIntStateOf(0) }
    val pool = remember(session, attempt) { XrPool(session) }
    val input = remember { XrInputState() }
    val settings by vm.settings.collectAsState()
    val ui by controller.ui.collectAsState()
    val driver = remember(pool) { Any() }
    var failed by remember(pool) { mutableStateOf(false) }
    var ready by remember(pool) { mutableStateOf(false) }

    LaunchedEffect(pool) {
        pool.prewarm(initialPadPose(session))
        failed = pool.failed; ready = pool.ready
    }
    DisposableEffect(pool) { onDispose { controller.releaseDriver(driver); pool.dispose() } }

    // One main-thread frame driver while resumed.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(pool, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) withFrameNanos { n ->
                if (pool.ready) {
                    val t0 = System.nanoTime()
                    if (controller.onFrame(n, driver)) {
                        pool.apply(controller.frame)
                        controller.reportWork(System.nanoTime() - t0, n)
                    }
                }
            }
        }
    }

    // Movable pad during setup and pauses; locked (movement removed) for countdown and play.
    val movable = ui.stage == PlayUi.Stage.SETUP || ui.stage == PlayUi.Stage.PAUSED || ui.stage == PlayUi.Stage.OVER
    PadMover(session, pool, ready, movable, snap = input.planes == FeatureStatus.ACTIVE, onMoved = { input.recalibrate++ })

    if (ready) XrInputCoordinator(session, settings, controller, pool, input)

    if (failed) {
        XrUnavailable(onRetry = { attempt++ }, onPreview = { modeState.select(DemoMode.PREVIEW) })
        return
    }

    Subspace {
        SpatialPanel(SubspaceModifier.width(560.dp).height(112.dp).offset(0.dp, 300.dp, (-60).dp)) {
            XrHud(vm)
        }
        SpatialPanel(SubspaceModifier.width(640.dp).height(420.dp).offset(0.dp, (-330).dp, 40.dp)) {
            Box {
                XrControls(vm, ui, input, ready, modeState)
                XrOrbiter(modeState)
            }
        }
    }
}

@Composable
private fun PadMover(session: Session, pool: XrPool, ready: Boolean, movable: Boolean, snap: Boolean, onMoved: () -> Unit) {
    var component by remember(pool) { mutableStateOf<MovableComponent?>(null) }
    val listener = remember(pool) {
        object : EntityMoveListener {
            override fun onMoveEnd(entity: Entity, finalInputRay: androidx.xr.runtime.math.Ray, finalPose: Pose, finalScale: Float, updatedParent: Entity?) { onMoved() }
        }
    }
    LaunchedEffect(pool, ready, movable, snap) {
        val pad = pool.pad ?: return@LaunchedEffect
        component?.let { runCatching { pad.removeComponent(it) } }
        component = null
        if (!movable) return@LaunchedEffect
        val m = runCatching {
            if (snap) MovableComponent.createAnchorable(session, setOf(AnchorPlacement.createForPlanes(setOf(PlaneOrientation.HORIZONTAL), setOf(PlaneSemanticType.TABLE, PlaneSemanticType.FLOOR))))
            else MovableComponent.createSystemMovable(session, scaleInZ = false)
        }.onFailure { Log.w(TAG, "movable", it) }.getOrNull() ?: return@LaunchedEffect
        m.addMoveListener(listener)
        if (pad.addComponent(m)) component = m
    }
}

@Composable
private fun XrHud(vm: KitewakeViewModel) {
    val controller = vm.controller
    val ui by controller.ui.collectAsState()
    val settings by vm.settings.collectAsState()
    val tick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { tick.longValue = it } }
    val h = ui.hud ?: return
    Row(Modifier.fillMaxSize().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
        ScoreBlock(h)
        Spacer(Modifier.weight(1f))
        UpcomingCue({ controller.upcoming }, { controller.upcomingNext }, { tick.longValue }, settings.largerCues, Modifier.height(100.dp))
        Spacer(Modifier.weight(1f))
        ChaseGauge(h)
    }
}

@Composable
private fun XrControls(vm: KitewakeViewModel, ui: PlayUi, input: XrInputState, ready: Boolean, modeState: DemoModeState) {
    val controller = vm.controller
    val p = Suite.palette
    val settings by vm.settings.collectAsState()
    fun send(c: Command) = controller.submit(c, InputSource.BUTTON)
    GlassCard(Modifier.fillMaxSize(), corner = 32.dp, padding = 18.dp) {
        // Status line: hands and look source are always visible.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusPill("Hands", input.hands.label, input.hands == FeatureStatus.ACTIVE)
            StatusPill("Look", when { input.look != FeatureStatus.ACTIVE -> input.look.label; else -> when (input.lookSource) { LookSource.EYE -> "Eye"; LookSource.HEAD -> "Head"; LookSource.MANUAL -> "Manual" } },
                input.look == FeatureStatus.ACTIVE && input.lookSource != LookSource.MANUAL)
            StatusPill("Table", input.planes.label, input.planes == FeatureStatus.ACTIVE)
        }
        Spacer(Modifier.height(10.dp))
        when (ui.stage) {
            PlayUi.Stage.SETUP, PlayUi.Stage.IDLE -> {
                Text(if (!ready) "Folding the course…" else "Pinch the glowing handle to move the course", style = MaterialTheme.typography.titleLarge, color = p.onGlass)
                if (input.hands == FeatureStatus.ACTIVE || input.hands == FeatureStatus.NOT_SEEN) {
                    if (!input.handCalibrated) {
                        Text("Hold an open ${if (settings.leftHanded) "left" else "right"} palm still in front of you", color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium)
                        LinearProgressIndicator(progress = { input.handProgress }, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), color = p.accent)
                    } else Text("Hand ready: flick left, right, up or down. Pinch for Power.", color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium)
                }
                if (input.look == FeatureStatus.ACTIVE && input.lookSource != LookSource.MANUAL) {
                    Text(when (input.lookStep) {
                        LookCalibration.Step.CENTER -> "Look at the gold diamond in the middle"
                        LookCalibration.Step.LEFT -> "Now look at it on the left"
                        LookCalibration.Step.RIGHT -> "And on the right"
                        LookCalibration.Step.DONE -> "Look steering ready: glance at a fork beacon to branch"
                        LookCalibration.Step.FAILED -> "Let's try that again"
                    }, color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlowButton("Start", onClick = controller::beginCountdown, icon = Icons.Rounded.PlayArrow, enabled = ready)
                    Chip("Recenter hand", onClick = { input.recalibrate++ }, icon = Icons.Rounded.CenterFocusStrong)
                    if (ui.training) Chip("Skip training", onClick = vm::skipTraining, icon = Icons.Rounded.FastForward)
                }
            }
            PlayUi.Stage.COUNTDOWN, PlayUi.Stage.RUNNING -> {
                val input0 = if (input.hands == FeatureStatus.ACTIVE && input.handCalibrated) InputLabel.HAND else InputLabel.BUTTONS
                Box(Modifier.fillMaxWidth()) {
                    Column(Modifier.align(Alignment.TopStart)) {
                        val label = upcomingLabel(controller.upcoming)
                        UpcomingLabel(label)
                        ui.teach?.let { Text(cueText(it, input0), color = p.onGlass, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 6.dp).width(300.dp)) }
                    }
                    if (ui.stage == PlayUi.Stage.COUNTDOWN) Countdown(ui.countdown, Modifier.align(Alignment.TopEnd))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    PowerButton(ui.hud?.held, { send(Command.Activate) }, pulse = ui.teach == TeachAction.ACTIVATE)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        val pulse = if (ui.frozen) ui.teach else null
                        ControlButton(Icons.AutoMirrored.Rounded.ArrowBack, "Left", { send(Command.Step(-1)) }, size = 68.dp, pulse = pulse == TeachAction.STEP_LEFT || pulse == TeachAction.TURN || pulse == TeachAction.DODGE)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ControlButton(Icons.Rounded.KeyboardArrowUp, "Jump", { send(Command.Jump) }, size = 60.dp, pulse = pulse == TeachAction.JUMP)
                            ControlButton(Icons.Rounded.KeyboardArrowDown, "Fold", { send(Command.Slide) }, size = 60.dp, pulse = pulse == TeachAction.SLIDE)
                        }
                        ControlButton(Icons.AutoMirrored.Rounded.ArrowForward, "Right", { send(Command.Step(1)) }, size = 68.dp, pulse = pulse == TeachAction.STEP_RIGHT || pulse == TeachAction.TURN)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ControlButton(Icons.Rounded.CenterFocusStrong, "Focus spool", { controller.focusNearest(InputSource.BUTTON) }, size = 52.dp)
                        ControlButton(Icons.Rounded.Pause, "Pause", { controller.pause(PauseReason.USER) }, size = 52.dp)
                    }
                }
            }
            PlayUi.Stage.PAUSED -> {
                Text("Paused", style = MaterialTheme.typography.headlineSmall, color = p.onGlass)
                Text(when (ui.pauseReason) {
                    PauseReason.HAND_LOST -> "Hand out of view. Show your open palm for a moment, or press Resume."
                    PauseReason.TRACKING -> "Tracking was interrupted."
                    PauseReason.BACKGROUND, PauseReason.GAP -> "Paused while the game was not visible."
                    else -> "Move the course with its handle if you like."
                }, color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GlowButton("Resume", onClick = controller::beginCountdown, icon = Icons.Rounded.PlayArrow)
                    Chip("Retry", onClick = vm::retry, icon = Icons.Rounded.Refresh)
                    Chip("Recenter hand", onClick = { input.recalibrate++ }, icon = Icons.Rounded.CenterFocusStrong)
                    Chip("Home", onClick = vm::quitToHome, icon = Icons.Rounded.Home)
                }
            }
            PlayUi.Stage.OVER -> ResultsCard(vm, ui, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StatusPill(name: String, value: String, on: Boolean) {
    val p = Suite.palette
    Text("$name · $value", color = if (on) com.ardemos.kitewake.ui.Kite.INK else p.onGlassMuted, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) com.ardemos.kitewake.ui.Kite.MINT else p.glass).padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
private fun XrOrbiter(modeState: DemoModeState) {
    val activity = LocalContext.current as? ComponentActivity
    val scope = rememberCoroutineScope()
    EdgeOrbiter(Edge.Bottom) {
        GlassCard(corner = 40.dp, padding = 10.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Flat view", onClick = { modeState.select(DemoMode.PREVIEW) }, icon = Icons.Rounded.PhoneAndroid)
                Chip("Home Space", onClick = { activity?.let { a -> scope.launch { runCatching { a.requestHomeSpace() } } } }, icon = Icons.Rounded.Home)
            }
        }
    }
}

@Composable
private fun XrUnavailable(onRetry: () -> Unit, onPreview: () -> Unit) {
    Subspace {
        SpatialPanel(SubspaceModifier.width(520.dp).height(260.dp)) {
            GlassCard(Modifier.fillMaxSize(), corner = 28.dp, padding = 22.dp) {
                Text("Spatial view unavailable", style = MaterialTheme.typography.headlineSmall, color = Suite.palette.onGlass)
                Text("The spatial session could not start. Retry, or play in Preview.", color = Suite.palette.onGlassMuted, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlowButton("Retry", onClick = onRetry, icon = Icons.Rounded.Replay)
                    Chip("Preview", onClick = onPreview, icon = Icons.Rounded.PhoneAndroid)
                }
            }
        }
    }
}
