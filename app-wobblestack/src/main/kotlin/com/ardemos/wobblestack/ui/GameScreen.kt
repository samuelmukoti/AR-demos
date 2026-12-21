package com.ardemos.wobblestack.ui

import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.xr.compose.platform.requestHomeSpace
import com.ardemos.core.logic.Vec3
import com.ardemos.core.xr.Badge
import com.ardemos.core.xr.Chip
import com.ardemos.core.xr.CoachMark
import com.ardemos.core.xr.DemoMode
import com.ardemos.core.xr.DemoStage
import com.ardemos.core.xr.Edge
import com.ardemos.core.xr.EdgeOrbiter
import com.ardemos.core.xr.GlassCard
import com.ardemos.core.xr.GlassIconButton
import com.ardemos.core.xr.GlowButton
import com.ardemos.core.xr.ModeSwitcher
import com.ardemos.core.xr.SpatialLayout
import com.ardemos.core.xr.StageConfig
import com.ardemos.core.xr.StagePick
import com.ardemos.core.xr.StageState
import com.ardemos.core.xr.Suite
import com.ardemos.core.xr.XrPanelSpec
import com.ardemos.core.xr.coachLine
import com.ardemos.core.xr.isSpatial
import com.ardemos.core.xr.rememberDemoModeState
import com.ardemos.core.xr.rememberStageState
import com.ardemos.wobblestack.WobblestackViewModel
import com.ardemos.wobblestack.engine.rules.RiskBand
import com.ardemos.wobblestack.engine.rules.RiskInfo
import com.ardemos.wobblestack.engine.stability.TowerState
import com.ardemos.wobblestack.game.GHOST_KEY
import com.ardemos.wobblestack.game.MatchController
import com.ardemos.wobblestack.game.MatchMode
import com.ardemos.wobblestack.game.MatchUi
import com.ardemos.wobblestack.game.TOWER_KEY
import com.ardemos.wobblestack.game.TowerColors
import com.ardemos.wobblestack.game.TowerRender
import com.ardemos.wobblestack.game.parseBlockPart
import com.ardemos.wobblestack.game.parseSlotPart
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt

private const val TOWER_HEIGHT_1X = 0.30f

@Composable
fun GameScreen(vm: WobblestackViewModel) {
    val ui by vm.match.ui.collectAsState()
    val u = ui ?: return
    val scale by vm.scale.collectAsState()
    val modeState = rememberDemoModeState()
    val stage = rememberStageState()
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(haptics) {
        vm.setHaptics { h ->
            haptics.performHapticFeedback(
                when (h) {
                    MatchController.Haptic.TOPPLE -> HapticFeedbackType.LongPress
                    MatchController.Haptic.SELECT -> HapticFeedbackType.TextHandleMove
                    else -> HapticFeedbackType.Confirm
                },
            )
        }
    }
    // Shared animation clock (the controller stamps animations with uptimeMillis).
    var now by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }
    LaunchedEffect(Unit) { while (true) withFrameMillis { now = SystemClock.uptimeMillis() } }

    val spatial = modeState.mode == DemoMode.XR && isSpatial()
    // On the XR pad the tower is real tabletop size (1.5x for easier pinching).
    val renderScale = if (spatial) 1.5f else scale
    val showGhosts = u.myTurn && u.game.phase == TowerState.Phase.PLACE
    val models = TowerRender.models(u, now, renderScale, showGhosts)
    val h = TOWER_HEIGHT_1X * renderScale
    val config = StageConfig(
        previewTarget = Vec3(0f, h * 0.45f, 0f),
        previewDistance = h * 2.3f + 0.2f,
        previewPitchDegrees = 22f,
        groundRadius = (0.12f * renderScale).coerceAtLeast(0.25f),
        xrPadRadius = 0.15f,
        xrAnchorToFloors = false,
        xrOffset = Vec3(0f, -0.45f, -0.15f),
    )
    val onPick: (StagePick) -> Unit = { pick ->
        when (pick.modelKey) {
            GHOST_KEY -> parseSlotPart(pick.partId)?.let(vm.match::place)
            TOWER_KEY -> parseBlockPart(pick.partId)?.let { id ->
                if (u.game.phase == TowerState.Phase.PULL) vm.match.select(id)
            }
        }
    }

    if (spatial) {
        SpatialLayout(listOf(XrPanelSpec("hud", width = 520.dp, height = 760.dp, x = 480.dp, content = {
            Box {
                HudPanel(vm, u, now, compact = false, onPhoneView = { modeState.select(DemoMode.PREVIEW) })
                XrOrbiter(vm)
            }
        }))) {
            DemoStage(DemoMode.XR, models, state = stage, config = config, onPick = onPick)
        }
        return
    }

    DemoStage(
        mode = modeState.mode, models = models, modifier = Modifier.fillMaxSize(), state = stage, config = config,
        onPick = onPick, onSurfaceTap = { vm.match.select(null) },
        onArUnavailable = { modeState.select(DemoMode.PREVIEW) },
    ) {
        PhoneHud(vm, u, now, stage, modeState, renderScale)
    }
}

@Composable
private fun BoxScope.PhoneHud(vm: WobblestackViewModel, u: MatchUi, now: Long, stage: StageState, modeState: com.ardemos.core.xr.DemoModeState, scale: Float) {
    var menu by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    // Risk chip pinned beside the selected block.
    val sel = u.selected
    if (sel != null && u.selectedRisk != null) {
        @Suppress("UNUSED_EXPRESSION") stage.frame
        stage.projector.project(TowerRender.labelPoint(u.game.state, sel, scale))?.let { px ->
            Box(Modifier.offset { IntOffset(px.x.roundToInt() + with(density) { 8.dp.roundToPx() }, px.y.roundToInt() - with(density) { 14.dp.roundToPx() }) }) {
                RiskChip(u.selectedRisk)
            }
        }
    }
    Column(Modifier.fillMaxWidth().safeDrawingPadding().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassIconButton(Icons.Rounded.Menu, "Menu", onClick = { menu = true })
            TurnBanner(u, Modifier.weight(1f))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            StabilityMeter(u.game.margin().toFloat(), Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            ModeSwitcher(modeState)
        }
        CoachMark(coachLine(stage.status, modeState.mode, placeHint = "Tap your table to place the tower"))
        u.message?.let { m ->
            LaunchedEffect(m) { kotlinx.coroutines.delay(2200); vm.match.clearMessage() }
            CoachMark(m)
        }
    }
    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().safeDrawingPadding().padding(14.dp), contentAlignment = Alignment.BottomCenter) {
        ActionArea(vm, u, now)
    }
    Overlays(vm, u)
    if (menu) PauseMenu(vm, onDismiss = { menu = false }, onReplace = { stage.reset(); menu = false })
}

/** Full HUD in one column, used on XR where it lives in a spatial panel. */
@Composable
private fun HudPanel(vm: WobblestackViewModel, u: MatchUi, now: Long, compact: Boolean, onPhoneView: () -> Unit) {
    Box {
        GlassCard(Modifier.fillMaxWidth(), corner = 28.dp, padding = 20.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Wobblestack", style = MaterialTheme.typography.headlineSmall, color = Suite.palette.onGlass, modifier = Modifier.weight(1f))
                GlassIconButton(Icons.Rounded.PhoneAndroid, "Flat view", onClick = onPhoneView)
            }
            Spacer(Modifier.height(10.dp))
            TurnBanner(u, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            StabilityMeter(u.game.margin().toFloat(), Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            Text(
                when {
                    u.game.phase == TowerState.Phase.PULL -> "Pinch a block on the tower to choose it."
                    else -> "Pinch a glowing slot on top, or use the buttons."
                },
                color = Suite.palette.onGlassMuted, style = MaterialTheme.typography.bodyMedium,
            )
            u.selectedRisk?.let { Spacer(Modifier.height(8.dp)); RiskChip(it) }
            Spacer(Modifier.height(14.dp))
            ActionArea(vm, u, now)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Restart", onClick = vm::rematch, icon = Icons.Rounded.Refresh)
                Chip("Resign", onClick = vm::resign, icon = Icons.Rounded.Flag)
                Chip("Menu", onClick = vm::quitToMenu, icon = Icons.Rounded.Home)
            }
        }
        Box(Modifier.matchParentSize()) { Overlays(vm, u) }
    }
}


@Composable
private fun XrOrbiter(vm: WobblestackViewModel) {
    val activity = LocalContext.current as? ComponentActivity
    val scope = rememberCoroutineScope()
    EdgeOrbiter(Edge.Bottom) {
        GlassCard(corner = 40.dp, padding = 10.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Restart", onClick = vm::rematch, icon = Icons.Rounded.Refresh)
                Chip("Home Space", onClick = { activity?.let { a -> scope.launch { runCatching { a.requestHomeSpace() } } } }, icon = Icons.Rounded.Home)
            }
        }
    }
}

@Composable
private fun TurnBanner(u: MatchUi, modifier: Modifier = Modifier) {
    val p = Suite.palette
    val (title, sub) = when {
        u.result != null -> "Game over" to ""
        u.aiThinking || (u.eyeing != null && !u.myTurn) -> "${u.currentName} is thinking" to "Watch the glowing block"
        u.anim != null -> u.currentName to if (u.game.phase == TowerState.Phase.PULL) "Pulling..." else "Placing..."
        u.myTurn && u.game.phase == TowerState.Phase.PULL -> (if (u.mode is MatchMode.PassAndPlay) "${u.currentName}'s turn" else "Your turn") to "Step 1 of 2: pull a block"
        u.myTurn -> (if (u.mode is MatchMode.PassAndPlay) "${u.currentName}'s turn" else "Your turn") to "Step 2 of 2: place it on top"
        else -> "${u.currentName}'s turn" to "Waiting for their move"
    }
    Row(
        modifier.clip(RoundedCornerShape(20.dp)).background(p.glass).border(1.dp, p.glassBorder, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = p.onGlass)
            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelMedium, color = p.onGlassMuted)
        }
        Badge("Turn ${u.game.turnNumber + 1}", p.accent, filled = false)
    }
}

@Composable
private fun StabilityMeter(margin: Float, modifier: Modifier = Modifier) {
    val p = Suite.palette
    val v by animateFloatAsState(margin.coerceIn(0f, 1f), spring(stiffness = 120f), label = "margin")
    val color = when {
        v > 0.66f -> p.success
        v > 0.33f -> p.warning
        else -> p.danger
    }
    Column(modifier) {
        Text("Tower stability", style = MaterialTheme.typography.labelMedium, color = p.onGlassMuted)
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(p.glass).border(1.dp, p.glassBorder, RoundedCornerShape(50))) {
            Box(Modifier.fillMaxWidth(v).height(10.dp).clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), color))))
        }
    }
}

@Composable
private fun RiskChip(r: RiskInfo) {
    val pct = (r.probability * 100).roundToInt().coerceIn(0, 99)
    val (label, color) = when (r.band) {
        RiskBand.SAFE -> "Safe" to Color(TowerColors.SAFE)
        RiskBand.RISKY -> "Risky" to Color(TowerColors.RISKY)
        RiskBand.RECKLESS -> "Reckless" to Color(TowerColors.RECKLESS)
    }
    Badge(if (r.probability >= 1.0) "Certain fall" else "$label $pct%", color)
}

/** Bottom action area: hold-to-pull for a chosen block, or slot buttons for placing. */
@Composable
private fun ActionArea(vm: WobblestackViewModel, u: MatchUi, now: Long) {
    val p = Suite.palette
    when {
        !u.myTurn -> {}
        u.game.phase == TowerState.Phase.PULL && u.selected != null -> HoldToPull(now, onRisk = vm.match::riskAt, onRelease = vm.match::pullSelected)
        u.game.phase == TowerState.Phase.PULL -> GlassCard(corner = 20.dp, padding = 12.dp) {
            Text("Tap a block below the top level to check its risk", color = p.onGlass, style = MaterialTheme.typography.bodyMedium)
        }
        else -> GlassCard(corner = 22.dp, padding = 12.dp) {
            Text("Place it: tap a glowing slot", color = p.onGlass, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val names = listOf("Left", "Middle", "Right")
                for (slot in u.game.legalSlots()) Chip(names[slot], onClick = { vm.match.place(slot) })
            }
        }
    }
}

/**
 * Hold to pull: while pressed, a marker sweeps the bar; releasing near the centre gives a
 * steady pull (lower risk), near the ends a shaky one.
 */
@Composable
private fun HoldToPull(now: Long, onRisk: (Double) -> RiskInfo?, onRelease: (Double) -> Unit) {
    val p = Suite.palette
    var pressStart by remember { mutableLongStateOf(-1L) }
    val pos = if (pressStart < 0) 0.5f else ((1 - cos(2 * PI * (now - pressStart) / 1300.0)) / 2).toFloat()
    val steadiness = 1.0 - abs(pos - 0.5) * 2
    val risk = onRisk(if (pressStart < 0) 0.5 else steadiness)
    GlassCard(Modifier.widthIn(max = 520.dp).fillMaxWidth(), corner = 24.dp, padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (pressStart < 0) "Hold to pull" else "Release in the green!", style = MaterialTheme.typography.titleMedium, color = p.onGlass, modifier = Modifier.weight(1f))
            risk?.let { RiskChip(it) }
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier.fillMaxWidth().height(58.dp).clip(RoundedCornerShape(18.dp))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        pressStart = SystemClock.uptimeMillis()
                        val released = tryAwaitRelease()
                        val t = SystemClock.uptimeMillis() - pressStart
                        val finalPos = ((1 - cos(2 * PI * t / 1300.0)) / 2)
                        pressStart = -1L
                        if (released) onRelease(1.0 - abs(finalPos - 0.5) * 2)
                    })
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Color(TowerColors.RECKLESS), Color(TowerColors.RISKY), Color(TowerColors.SAFE), Color(TowerColors.RISKY), Color(TowerColors.RECKLESS))),
                    cornerRadius = CornerRadius(36f), alpha = 0.85f,
                )
                val x = pos * size.width
                drawRoundRect(Color.White, Offset(x - 7f, 4f), Size(14f, size.height - 8f), CornerRadius(7f))
                drawRoundRect(Color(0xFF1A1206), Offset(x - 3f, 10f), Size(6f, size.height - 20f), CornerRadius(3f))
            }
        }
    }
}

@Composable
private fun BoxScope.Overlays(vm: WobblestackViewModel, u: MatchUi) {
    val p = Suite.palette
    AnimatedVisibility(u.handoverTo != null && u.result == null, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
        GlassCard(Modifier.padding(24.dp).widthIn(max = 420.dp), corner = 28.dp, padding = 24.dp) {
            Text("Pass the device to", color = p.onGlassMuted, style = MaterialTheme.typography.bodyLarge)
            Text(u.handoverTo ?: "", style = MaterialTheme.typography.displaySmall, color = p.accent)
            Spacer(Modifier.height(16.dp))
            GlowButton("I'm ${u.handoverTo} — go", onClick = vm.match::dismissHandover)
        }
    }
    AnimatedVisibility(u.result != null, enter = fadeIn() + scaleIn(initialScale = 0.85f), exit = fadeOut(), modifier = Modifier.align(Alignment.Center)) {
        val r = u.result ?: return@AnimatedVisibility
        GlassCard(Modifier.padding(24.dp).widthIn(max = 440.dp), corner = 30.dp, padding = 26.dp) {
            val headline = when (r.youWon) {
                true -> "You win!"
                false -> "Tower down!"
                null -> if (r.winnerNames.isEmpty()) "Game ended" else "${r.winnerNames.joinToString(" & ")} win${if (r.winnerNames.size == 1) "s" else ""}!"
            }
            Text(headline, style = MaterialTheme.typography.displaySmall.copy(fontSize = 40.sp, fontWeight = FontWeight.Black), color = if (r.youWon == false) p.danger else p.accent, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(if (r.loserSeat >= 0) "${r.loserName} ${r.how}" else r.how, style = MaterialTheme.typography.bodyLarge, color = p.onGlass)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Badge("${r.turnsSurvived} turns", p.accent, filled = false)
                Badge("${r.tallestLevels} levels tall", p.accent2, filled = false)
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlowButton("Rematch", onClick = vm::rematch, icon = Icons.Rounded.Refresh)
                Chip("Menu", onClick = vm::quitToMenu, icon = Icons.Rounded.Home)
            }
        }
    }
}

@Composable
private fun BoxScope.PauseMenu(vm: WobblestackViewModel, onDismiss: () -> Unit, onReplace: () -> Unit) {
    val p = Suite.palette
    val scale by vm.scale.collectAsState()
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onDismiss), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.padding(24.dp).widthIn(max = 420.dp).clickable(enabled = false) {}, corner = 28.dp, padding = 22.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Paused", style = MaterialTheme.typography.headlineSmall, color = p.onGlass, modifier = Modifier.weight(1f))
                GlassIconButton(Icons.Rounded.Close, "Close", onClick = onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            Text("Tower size", color = p.onGlassMuted, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (s in listOf(1f, 2f, 3f)) Chip("${s.toInt()}x", onClick = { vm.setScale(s) }, selected = scale == s)
            }
            Spacer(Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Re-place the tower", onClick = onReplace, icon = Icons.Rounded.CenterFocusStrong)
                Chip("Restart", onClick = { vm.rematch(); onDismiss() }, icon = Icons.Rounded.Refresh)
                Chip("Resign", onClick = { vm.resign(); onDismiss() }, icon = Icons.Rounded.Flag)
                Chip("Quit to menu", onClick = vm::quitToMenu, icon = Icons.Rounded.Home)
            }
        }
    }
}
