package com.ardemos.kitewake.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.ardemos.core.xr.Chip
import com.ardemos.core.xr.CoachMark
import com.ardemos.core.xr.DemoMode
import com.ardemos.core.xr.DemoModeState
import com.ardemos.core.xr.GlassCard
import com.ardemos.core.xr.GlowButton
import com.ardemos.core.xr.ModeSwitcher
import com.ardemos.core.xr.Suite
import com.ardemos.core.xr.isSpatial
import com.ardemos.core.xr.rememberDemoModeState
import com.ardemos.kitewake.KitewakeViewModel
import com.ardemos.kitewake.PauseReason
import com.ardemos.kitewake.PlayUi
import com.ardemos.kitewake.R
import com.ardemos.kitewake.engine.Command
import com.ardemos.kitewake.engine.InputSource
import com.ardemos.kitewake.engine.TeachAction
import com.ardemos.kitewake.input.KeyMap
import com.ardemos.kitewake.input.TiltSteering
import com.ardemos.kitewake.input.playfieldInput
import com.ardemos.kitewake.render.CameraOrbit
import com.ardemos.kitewake.render.GameProjector
import com.ardemos.kitewake.render.RunnerStage
import com.ardemos.kitewake.render.StageStatus

@Composable
fun RunScreen(vm: KitewakeViewModel) {
    val controller = vm.controller
    val ui by controller.ui.collectAsState()
    val settings by vm.settings.collectAsState()
    val modeState = rememberDemoModeState(preferPreview = true)
    val spatial = modeState.mode == DemoMode.XR && isSpatial()

    // Pause on mode change (never on first composition), and on lifecycle stop / focus loss.
    var lastMode by remember { mutableStateOf(modeState.mode) }
    LaunchedEffect(modeState.mode, spatial) {
        if (modeState.mode != lastMode) { controller.pause(PauseReason.MODE_CHANGE); lastMode = modeState.mode }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> { controller.pause(PauseReason.BACKGROUND); vm.feedback.pause() }
                Lifecycle.Event.ON_RESUME -> vm.feedback.resume()
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    // Countdown beats.
    LaunchedEffect(ui.countdown, ui.stage) {
        if (ui.stage == PlayUi.Stage.COUNTDOWN && ui.countdown > 0) vm.feedback.countdownBeat(false)
        if (ui.stage == PlayUi.Stage.RUNNING) vm.feedback.countdownBeat(true)
    }

    if (spatial) {
        XrRunScreen(vm, modeState)
        return
    }

    val orbit = remember { CameraOrbit() }
    val placement = remember { com.ardemos.kitewake.render.ArPlacement() }
    var projector by remember { mutableStateOf<GameProjector?>(null) }
    var stageStatus by remember { mutableStateOf(StageStatus.READY) }
    var arFallback by remember { mutableStateOf(false) }
    RunnerStage(
        mode = modeState.mode,
        controller = controller,
        orbit = orbit,
        modifier = Modifier.fillMaxSize(),
        onProjector = { projector = it },
        onStatus = { stageStatus = it },
        onArUnavailable = { modeState.select(DemoMode.PREVIEW); arFallback = true },
        placement = placement,
    ) {
        PhoneHud(vm, ui, modeState, orbit, placement, projector, stageStatus, arFallback, settings.buttons, settings.leftHanded, settings.largerCues,
            settings.tilt && modeState.mode == DemoMode.PREVIEW)
    }
}

@Composable
private fun BoxScope.PhoneHud(
    vm: KitewakeViewModel,
    ui: PlayUi,
    modeState: DemoModeState,
    orbit: CameraOrbit,
    placement: com.ardemos.kitewake.render.ArPlacement,
    projector: GameProjector?,
    stageStatus: StageStatus,
    arFallback: Boolean,
    buttons: Boolean,
    leftHanded: Boolean,
    larger: Boolean,
    tilt: Boolean,
) {
    val controller = vm.controller
    val density = LocalDensity.current
    val slop = LocalViewConfiguration.current.touchSlop
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val frameTick = remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { while (true) withFrameNanos { frameTick.longValue = it } }
    val running = ui.stage == PlayUi.Stage.RUNNING
    val arPlacing = modeState.mode == DemoMode.AR && stageStatus != StageStatus.READY

    fun send(c: Command, src: InputSource) = controller.submit(c, src)

    TiltSteering(enabled = tilt && running) { send(it, InputSource.TILT) }

    // Playfield: swipes (and inspection orbit before the countdown). Never during AR placement.
    Box(
        Modifier.fillMaxSize()
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { e ->
                when (val a = KeyMap.of(e)) {
                    null -> false
                    is KeyMap.Action.Game -> { send(a.command, InputSource.KEY); true }
                    KeyMap.Action.Focus -> { controller.focusNearest(InputSource.KEY); true }
                    KeyMap.Action.Pause -> {
                        if (ui.stage == PlayUi.Stage.PAUSED) controller.beginCountdown() else controller.pause(PauseReason.USER)
                        true
                    }
                }
            }
            .playfieldInput(
                minPx = with(density) { 32.dp.toPx() }, slopPx = slop,
                orbitMode = { controller.stage == PlayUi.Stage.SETUP && modeState.mode == DemoMode.PREVIEW },
                onSwipe = { if (!arPlacing) send(it, InputSource.TOUCH) },
                onTap = { o ->
                    if (modeState.mode == DemoMode.AR && placement.tap?.invoke(o) == true) return@playfieldInput
                    // A tap on a spool's projected icon focuses it.
                    val r = controller.run
                    val p = r?.nearestFocusable()
                    val pr = projector
                    if (running && r != null && p != null && pr != null) {
                        val f = controller.frame
                        f.spoolCenters[p.id]?.let { c ->
                            pr.project(c.x, c.y, c.z)?.let { s -> if ((s - o).getDistance() < with(density) { 72.dp.toPx() }) send(Command.Focus(p.id), InputSource.TOUCH) }
                        }
                    }
                },
                onOrbit = { dx -> orbit.yaw = (orbit.yaw - dx * 0.006f).coerceIn(-1.2f, 1.2f) },
            ),
    )

    val h = ui.hud
    // Top: score (left) and chase gauge (right).
    if (h != null && ui.stage != PlayUi.Stage.OVER) {
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().safeDrawingPadding().padding(12.dp), verticalAlignment = Alignment.Top) {
            ScoreBlock(h)
            Spacer(Modifier.weight(1f))
            ChaseGauge(h)
        }
    }
    // Training caption and skip.
    if (ui.training && ui.stage != PlayUi.Stage.OVER && !ui.trainingDone) {
        Column(Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val input = if (buttons) InputLabel.BUTTONS else InputLabel.TOUCH
            CoachMark(ui.teach?.let { cueText(it, input) } ?: if (ui.stage == PlayUi.Stage.RUNNING) "Collect spools · they stitch your streamer" else null)
            Spacer(Modifier.height(8.dp))
            Chip(stringResource(R.string.skip_training), onClick = vm::skipTraining, icon = Icons.Rounded.FastForward)
        }
    }
    if (arPlacing && ui.stage != PlayUi.Stage.OVER) {
        CoachMark(
            when (stageStatus) {
                StageStatus.SCANNING -> stringResource(R.string.scan_ar)
                StageStatus.PLACING -> stringResource(R.string.place_ar)
                StageStatus.LOST -> stringResource(R.string.tracking_lost)
                else -> null
            },
            Modifier.align(Alignment.Center),
        )
    }

    // Bottom: upcoming cue centre, power + pause at the edges, optional arrows.
    if (ui.stage == PlayUi.Stage.RUNNING || ui.stage == PlayUi.Stage.COUNTDOWN) {
        Column(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 92.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            UpcomingCue({ controller.upcoming }, { controller.upcomingNext }, { frameTick.longValue }, larger)
            UpcomingLabelLive(controller, frameTick)
        }
        val powerAlign = if (leftHanded) Alignment.BottomEnd else Alignment.BottomStart
        val pauseAlign = if (leftHanded) Alignment.BottomStart else Alignment.BottomEnd
        PowerButton(h?.held, { send(Command.Activate, InputSource.BUTTON) }, pulse = ui.teach == TeachAction.ACTIVATE,
            modifier = Modifier.align(powerAlign).safeDrawingPadding().padding(16.dp))
        Column(Modifier.align(pauseAlign).safeDrawingPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (buttons) { ArrowPad({ send(it, InputSource.BUTTON) }, if (ui.frozen) ui.teach else null); Spacer(Modifier.height(12.dp)) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                if (h != null && controller.run?.nearestFocusable() != null) ControlButton(Icons.Rounded.CenterFocusStrong, "Focus spool", { controller.focusNearest(InputSource.BUTTON) }, size = 44.dp)
                PauseButton({ controller.pause(PauseReason.USER) })
            }
        }
    }

    Countdown(if (ui.stage == PlayUi.Stage.COUNTDOWN) ui.countdown else 0, Modifier.align(Alignment.Center))

    // Setup: ready card. Pause and results overlays.
    AnimatedVisibility(ui.stage == PlayUi.Stage.SETUP && !arPlacing, enter = fadeIn() + scaleIn(initialScale = 0.92f), exit = fadeOut(), modifier = Modifier.align(Alignment.BottomCenter)) {
        ReadyCard(vm, ui, modeState)
    }
    AnimatedVisibility(ui.stage == PlayUi.Stage.PAUSED, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        PauseOverlay(vm, ui, modeState, onReplace = if (modeState.mode == DemoMode.AR) ({ placement.reset?.invoke() }) else null)
    }
    if (arFallback && modeState.mode == DemoMode.PREVIEW && ui.stage != PlayUi.Stage.RUNNING) {
        CoachMark(stringResource(R.string.ar_unavailable), Modifier.align(Alignment.Center).padding(24.dp))
    }
    AnimatedVisibility(ui.stage == PlayUi.Stage.OVER && ui.result != null, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)), contentAlignment = Alignment.Center) {
            ResultsCard(vm, ui)
        }
    }
}

/** Recomposes only when the label text changes, not every frame. */
@Composable
private fun UpcomingLabelLive(controller: com.ardemos.kitewake.RunController, tick: androidx.compose.runtime.MutableLongState) {
    val label by remember { androidx.compose.runtime.derivedStateOf { tick.longValue; upcomingLabel(controller.upcoming) } }
    UpcomingLabel(label, Modifier.padding(top = 4.dp))
}

@Composable
private fun ReadyCard(vm: KitewakeViewModel, ui: PlayUi, modeState: DemoModeState) {
    val p = Suite.palette
    GlassCard(Modifier.safeDrawingPadding().padding(16.dp).widthIn(max = 520.dp).fillMaxWidth(), corner = 28.dp, padding = 20.dp) {
        Text(if (ui.training) stringResource(R.string.training) else "Ready to ride?", style = MaterialTheme.typography.headlineSmall, color = p.onGlass)
        Text(
            if (modeState.mode == DemoMode.PREVIEW) "Swipe left, right, up and down to steer. Drag now to look around the course."
            else "Swipe to steer. Keep the course in view.",
            style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted,
        )
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlowButton("Start", onClick = vm.controller::beginCountdown, icon = Icons.Rounded.PlayArrow)
            ModeSwitcher(modeState)
        }
    }
}

@Composable
private fun PauseOverlay(vm: KitewakeViewModel, ui: PlayUi, modeState: DemoModeState, onReplace: (() -> Unit)?) {
    val p = Suite.palette
    val settings by vm.settings.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (p.isOpticalSeeThrough) 0f else 0.35f)), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.padding(24.dp).widthIn(max = 440.dp), corner = 28.dp, padding = 22.dp) {
            Text(stringResource(R.string.paused), style = MaterialTheme.typography.headlineSmall, color = p.onGlass)
            val why = when (ui.pauseReason) {
                PauseReason.GAP, PauseReason.BACKGROUND -> stringResource(R.string.gap_pause)
                PauseReason.HAND_LOST -> stringResource(R.string.hand_lost)
                PauseReason.TRACKING -> stringResource(R.string.tracking_lost)
                PauseReason.MODE_CHANGE -> "View changed. Resume when you are ready."
                else -> null
            }
            if (why != null) Text(why, style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted)
            Spacer(Modifier.height(14.dp))
            GlowButton(stringResource(R.string.resume), onClick = vm.controller::beginCountdown, icon = Icons.Rounded.PlayArrow)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip(stringResource(R.string.retry), onClick = vm::retry, icon = Icons.Rounded.Refresh)
                Chip(stringResource(R.string.home), onClick = vm::quitToHome, icon = Icons.Rounded.Home)
                if (onReplace != null) Chip("Re-place", onClick = onReplace, icon = Icons.Rounded.CenterFocusStrong)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Sound", onClick = { vm.updateSettings { it.copy(mute = !it.mute) } }, selected = !settings.mute)
                Chip("Arrows", onClick = { vm.updateSettings { it.copy(buttons = !it.buttons) } }, selected = settings.buttons)
                Chip("Calm", onClick = { vm.updateSettings { it.copy(reducedMotion = !it.reducedMotion) } }, selected = settings.reducedMotion)
            }
            Spacer(Modifier.height(10.dp))
            ModeSwitcher(modeState)
        }
    }
}
