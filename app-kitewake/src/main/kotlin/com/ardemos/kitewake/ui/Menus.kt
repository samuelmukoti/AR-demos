package com.ardemos.kitewake.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.xr.Badge
import com.ardemos.core.xr.Chip
import com.ardemos.core.xr.GlassCard
import com.ardemos.core.xr.GlassIconButton
import com.ardemos.core.xr.GlowButton
import com.ardemos.core.xr.Suite

import com.ardemos.kitewake.KitewakeViewModel
import com.ardemos.kitewake.PlayUi
import com.ardemos.kitewake.R
import com.ardemos.kitewake.Screen
import com.ardemos.kitewake.engine.Mark
import com.ardemos.kitewake.engine.Playlist
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.sin

private val nf: NumberFormat = NumberFormat.getIntegerInstance()

/** Home hero: a swaying ribbon with Pip balancing on one skate. */
@Composable
fun RibbonHero(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "hero")
    val sway by t.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart), label = "sway")
    val wobble by t.animateFloat(-6f, 6f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "wob")
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val phase = sway * 2f * PI.toFloat()
        fun ribbonY(x: Float) = h * 0.68f + sin(x / w * 2.4f * PI.toFloat() + phase) * h * 0.07f
        // Distant mast and blades.
        for ((i, mx) in listOf(0.12f, 0.88f).withIndex()) {
            val x = w * mx; val top = h * 0.18f
            drawLine(Kite.IVORY.copy(alpha = 0.8f), Offset(x, h * 0.9f), Offset(x, top), 5f)
            rotate(phase * 57.3f * (if (i == 0) 1f else -1f), Offset(x, top)) {
                for (k in 0 until 3) rotate(k * 120f, Offset(x, top)) { drawRoundRect(if (k % 2 == 0) Kite.IVORY else Kite.LAVENDER, Offset(x - 4f, top - h * 0.14f), Size(8f, h * 0.14f)) }
            }
        }
        // Three ribbons with luminous seams.
        for (lane in -1..1) {
            val path = Path()
            val off = lane * h * 0.05f
            for (i in 0..60) { val x = w * i / 60f; val y = ribbonY(x) + off; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            drawPath(path, if (lane == 0) Kite.IVORY else Color(0xFFFFC9A8), style = Stroke(h * 0.035f, cap = StrokeCap.Round))
            drawPath(path, Kite.CYAN.copy(alpha = 0.8f), style = Stroke(2.5f))
        }
        // Spools along the ribbon.
        for (k in 0 until 4) {
            val x = w * (0.62f + k * 0.08f); val y = ribbonY(x) - h * 0.07f
            drawRoundRect(Kite.CORAL, Offset(x - 9f, y - 12f), Size(18f, 24f), androidx.compose.ui.geometry.CornerRadius(6f))
            drawRect(Color.White, Offset(x - 11f, y - 3f), Size(22f, 6f))
        }
        // Pip balancing on one skate.
        val px = w * 0.38f; val py = ribbonY(px) - h * 0.03f
        rotate(wobble, Offset(px, py)) {
            val s = h * 0.20f
            drawLine(Kite.CYAN, Offset(px - s * 0.05f, py), Offset(px + s * 0.35f, py - s * 0.02f), 6f, cap = StrokeCap.Round)
            val body = Path().apply { moveTo(px, py - s * 0.15f); lineTo(px + s * 0.2f, py - s * 0.15f); lineTo(px + s * 0.28f, py - s * 0.75f); lineTo(px - s * 0.06f, py - s * 0.7f); close() }
            drawPath(body, Kite.IVORY)
            val wingL = Path().apply { moveTo(px + s * 0.05f, py - s * 0.62f); lineTo(px - s * 0.7f, py - s * 0.95f); lineTo(px - s * 0.1f, py - s * 0.48f); close() }
            val wingR = Path().apply { moveTo(px + s * 0.2f, py - s * 0.62f); lineTo(px + s * 0.95f, py - s * 1.0f); lineTo(px + s * 0.3f, py - s * 0.48f); close() }
            drawPath(wingL, Kite.LAVENDER); drawPath(wingR, Color(0xFFBFE8FF))
            drawLine(Kite.GOLD, Offset(px + s * 0.05f, py - s * 0.62f), Offset(px - s * 0.7f, py - s * 0.95f), 5f)
            drawLine(Kite.GOLD, Offset(px + s * 0.2f, py - s * 0.62f), Offset(px + s * 0.95f, py - s * 1.0f), 5f)
            drawPath(Path().apply { moveTo(px + s * 0.28f, py - s * 0.82f); lineTo(px + s * 0.45f, py - s * 0.76f); lineTo(px + s * 0.27f, py - s * 0.7f); close() }, Kite.GOLD)
            drawCircle(Color(0xFFFFC9A8), s * 0.12f, Offset(px + s * 0.18f, py - s * 0.8f))
            // Forked streamer trailing.
            val tail = sin(phase * 2f) * s * 0.1f
            drawLine(Kite.CORAL, Offset(px, py - s * 0.3f), Offset(px - s * 0.9f, py - s * 0.2f + tail), 7f, cap = StrokeCap.Round)
            drawLine(Kite.GOLD, Offset(px, py - s * 0.26f), Offset(px - s * 0.75f, py - s * 0.05f - tail), 5f, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun PlayCard(icon: ImageVector, title: String, subtitle: String, extra: String?, accent: Color, onClick: () -> Unit) {
    val p = Suite.palette
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.glass).border(1.dp, p.glassBorder, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(54.dp).clip(CircleShape).background(Brush.linearGradient(listOf(accent, Kite.CORAL))), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Kite.INK, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = p.onGlass)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted)
            if (extra != null) Text(extra, style = MaterialTheme.typography.labelLarge, color = p.onGlass, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun HomeScreen(vm: KitewakeViewModel) {
    val home by vm.home.collectAsState()
    val p = Suite.palette
    Box(Modifier.fillMaxSize().background(if (p.isOpticalSeeThrough) Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
        else Brush.verticalGradient(listOf(Color(0xFF203A6B), Color(0xFF4F6FB0), Color(0xFFFFB89A))))) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                GlassIconButton(Icons.Rounded.Settings, stringResource(R.string.settings), onClick = { vm.go(Screen.SETTINGS) })
            }
            RibbonHero(Modifier.fillMaxWidth().widthIn(max = 640.dp).height(220.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall.copy(fontSize = 48.sp), color = p.onGlass)
            Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodyLarge, color = p.onGlassMuted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PlayCard(Icons.Rounded.Air, stringResource(R.string.free_flight), stringResource(R.string.free_flight_sub),
                    if (home.freeBest > 0) "${stringResource(R.string.best)} ${nf.format(home.freeBest)}" else null, Kite.CYAN) { vm.startFree() }
                PlayCard(Icons.Rounded.WbSunny, stringResource(R.string.daily), stringResource(R.string.daily_sub),
                    "${stringResource(R.string.mission)}: ${home.mission.label}" + if (home.dailyBest > 0) " · ${stringResource(R.string.best)} ${nf.format(home.dailyBest)}" else "",
                    Kite.GOLD) { vm.startDaily() }
                PlayCard(Icons.Rounded.School, stringResource(R.string.training), stringResource(R.string.training_sub), null, Kite.MINT) { vm.startTraining() }
            }
            Spacer(Modifier.height(16.dp))
            Text("Swipe, use arrow keys or a gamepad on phones. On Android XR glasses, flick your hand and look at beacons.",
                style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp))
        }
    }
}

@Composable
fun SettingsScreen(vm: KitewakeViewModel) {
    val s by vm.settings.collectAsState()
    val p = Suite.palette
    Box(Modifier.fillMaxSize().background(if (p.isOpticalSeeThrough) Color.Transparent else Color(0xFF1C2747))) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.widthIn(max = 560.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = { vm.go(Screen.HOME) })
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.settings), style = MaterialTheme.typography.headlineSmall, color = p.onGlass)
            }
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                SettingRow(stringResource(R.string.setting_mute), s.mute) { v -> vm.updateSettings { it.copy(mute = v) } }
                SettingRow(stringResource(R.string.setting_haptics), s.haptics) { v -> vm.updateSettings { it.copy(haptics = v) } }
                SettingRow(stringResource(R.string.setting_larger_cues), s.largerCues) { v -> vm.updateSettings { it.copy(largerCues = v) } }
                SettingRow(stringResource(R.string.setting_reduced_motion), s.reducedMotion) { v -> vm.updateSettings { it.copy(reducedMotion = v) } }
                SettingRow(stringResource(R.string.setting_left_handed), s.leftHanded) { v -> vm.updateSettings { it.copy(leftHanded = v) } }
                SettingRow(stringResource(R.string.setting_buttons), s.buttons) { v -> vm.updateSettings { it.copy(buttons = v) } }
                SettingRow(stringResource(R.string.setting_tilt), s.tilt) { v -> vm.updateSettings { it.copy(tilt = v) } }
                SettingRow(stringResource(R.string.setting_ghost), s.showGhost) { v -> vm.updateSettings { it.copy(showGhost = v) } }
                SettingRow(stringResource(R.string.setting_seated), s.seated) { v -> vm.updateSettings { it.copy(seated = v) } }
            }
            Spacer(Modifier.height(12.dp))
            GlassCard(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                Text("Android XR glasses", style = MaterialTheme.typography.titleMedium, color = p.onGlass)
                Text("Each is asked for separately, only on XR devices.", style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted)
                SettingRow("Hand steering", s.xrHands) { v -> vm.updateSettings { it.copy(xrHands = v) } }
                SettingRow("Look to branch (eyes, or head aim)", s.xrLook) { v -> vm.updateSettings { it.copy(xrLook = v) } }
                SettingRow("Snap course to a table", s.xrSnap) { v -> vm.updateSettings { it.copy(xrSnap = v) } }
            }
            Spacer(Modifier.height(12.dp))
            Chip("Replay training", onClick = { vm.startTraining() })
        }
    }
}

@Composable
private fun SettingRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val p = Suite.palette
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = p.onGlass, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Kite.GOLD, checkedThumbColor = Kite.INK))
    }
}

/** Results: points breakdown, best delta, longest chain, mission stamp and the woven pennant. */
@Composable
fun ResultsCard(vm: KitewakeViewModel, ui: PlayUi, modifier: Modifier = Modifier) {
    val r = ui.result ?: return
    val p = Suite.palette
    GlassCard(modifier.padding(20.dp).widthIn(max = 480.dp).verticalScroll(rememberScrollState()), corner = 30.dp, padding = 22.dp) {
        Text(stringResource(R.string.caught), style = MaterialTheme.typography.titleMedium, color = Kite.CORAL)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(nf.format(r.score), style = MaterialTheme.typography.displaySmall.copy(fontSize = 46.sp, fontWeight = FontWeight.Black), color = p.onGlass)
            Spacer(Modifier.width(10.dp))
            if (ui.newBest) Badge(stringResource(R.string.new_best), Kite.GOLD)
            else if (r.ranked && ui.previousBest > 0) Badge("${if (r.score >= ui.previousBest) "+" else "−"}${nf.format(kotlin.math.abs(r.score - ui.previousBest))} vs best", p.accent, filled = false)
        }
        Text("${nf.format(r.metres)} m · ${r.spools} spools · ${r.grazes} grazes · ${r.cleanForks} clean forks", style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted)
        if (!r.ranked) Text(stringResource(R.string.unranked), style = MaterialTheme.typography.labelLarge, color = p.onGlassMuted)
        Spacer(Modifier.height(12.dp))
        Pennant(r.marks, r.missionDone, Modifier.fillMaxWidth().height(86.dp))
        Spacer(Modifier.height(12.dp))
        val b = r.breakdown
        for ((label, v) in listOf("Distance" to b.distance, "Spools" to b.spools, "Clean gates" to b.obstacles, "Turns" to b.turns, "Grazes" to b.grazes, "Bonus" to b.bonus)) {
            if (v == 0L) continue
            Row(Modifier.fillMaxWidth()) {
                Text(label, color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(nf.format(v), color = p.onGlass, style = MaterialTheme.typography.labelLarge)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Text(stringResource(R.string.longest_chain), color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("${r.longestChain}", color = p.onGlass, style = MaterialTheme.typography.labelLarge)
        }
        r.mission?.let { m ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(m.label, color = p.onGlassMuted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text(if (r.missionDone) stringResource(R.string.mission_done) else "Not yet", color = if (r.missionDone) Kite.GOLD else p.onGlassMuted, style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GlowButton(stringResource(R.string.retry), onClick = vm::retry, icon = Icons.Rounded.Refresh)
            if (r.playlist != Playlist.DAILY) Chip(stringResource(R.string.new_wind), onClick = vm::newWind, icon = Icons.Rounded.Air)
            Chip(stringResource(R.string.home), onClick = vm::quitToHome, icon = Icons.Rounded.Home)
        }
    }
}

/**
 * The woven pennant: the last 16 marks of the run in order. A diagonal stitch per branch (its
 * slant shows the side), a diamond per graze and a torn edge per hit. A gold stamp if the mission
 * was done.
 */
@Composable
fun Pennant(marks: List<Mark>, stamped: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width; val h = size.height
        val shape = Path().apply { moveTo(0f, 0f); lineTo(w * 0.92f, h * 0.18f); lineTo(w, h * 0.5f); lineTo(w * 0.92f, h * 0.82f); lineTo(0f, h); close() }
        drawPath(shape, Kite.IVORY)
        clipPath(shape) {
            // Woven base: alternating warm/cool weft.
            var x = 0f; var i = 0
            while (x < w) { drawRect(if (i % 2 == 0) Color(0xFFFFE6C0) else Color(0xFFE3EEFF), Offset(x, 0f), Size(w / 32f, h)); x += w / 32f; i++ }
            val n = 16
            val cell = (w * 0.9f) / n
            for ((k, m) in marks.takeLast(n).withIndex()) {
                val cx = cell * (k + 0.5f) + w * 0.02f
                drawMark(m, cx, h / 2, cell, h)
            }
        }
        drawPath(shape, Kite.INK.copy(alpha = 0.25f), style = Stroke(2f))
        if (stamped) {
            translate(w * 0.86f - h * 0.32f, h * 0.18f) {
                drawCircle(Kite.GOLD, h * 0.32f, Offset(h * 0.32f, h * 0.32f))
                drawCircle(Kite.INK, h * 0.24f, Offset(h * 0.32f, h * 0.32f), style = Stroke(3f))
                drawPath(Path().apply { moveTo(h * 0.18f, h * 0.33f); lineTo(h * 0.29f, h * 0.44f); lineTo(h * 0.48f, h * 0.22f) }, Kite.INK, style = Stroke(5f, cap = StrokeCap.Round))
            }
        }
    }
}

private fun DrawScope.drawMark(m: Mark, cx: Float, cy: Float, cell: Float, h: Float) {
    when (m) {
        Mark.BRANCH_LEFT, Mark.BRANCH_RIGHT -> {
            val d = if (m == Mark.BRANCH_LEFT) -1f else 1f
            drawLine(Kite.LAVENDER, Offset(cx - d * cell * 0.35f, cy + h * 0.3f), Offset(cx + d * cell * 0.35f, cy - h * 0.3f), cell * 0.28f, cap = StrokeCap.Round)
            drawLine(Kite.CYAN, Offset(cx - d * cell * 0.35f, cy + h * 0.3f), Offset(cx + d * cell * 0.35f, cy - h * 0.3f), cell * 0.08f)
        }
        Mark.GRAZE -> {
            val r = cell * 0.4f
            drawPath(Path().apply { moveTo(cx, cy - r); lineTo(cx + r * 0.7f, cy); lineTo(cx, cy + r); lineTo(cx - r * 0.7f, cy); close() }, Kite.GOLD)
        }
        Mark.HIT -> {
            // Torn edge: a jagged coral tear through the weave.
            val p = Path().apply {
                moveTo(cx - cell * 0.3f, cy - h * 0.42f)
                var y = cy - h * 0.42f; var left = true
                while (y < cy + h * 0.42f) { y += h * 0.12f; lineTo(cx + (if (left) -1 else 1) * cell * 0.3f, y); left = !left }
            }
            drawPath(p, Kite.CORAL, style = Stroke(cell * 0.18f, cap = StrokeCap.Round))
        }
    }
}

