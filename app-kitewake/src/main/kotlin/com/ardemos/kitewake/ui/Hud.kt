package com.ardemos.kitewake.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.xr.Suite
import com.ardemos.kitewake.engine.Command
import com.ardemos.kitewake.engine.HudSnapshot
import com.ardemos.kitewake.engine.PowerType
import com.ardemos.kitewake.engine.RowKind
import com.ardemos.kitewake.engine.TeachAction
import com.ardemos.kitewake.engine.Upcoming
import java.text.NumberFormat

object Kite {
    val IVORY = Color(0xFFFFF3D6)
    val CYAN = Color(0xFF46F6FF)
    val GOLD = Color(0xFFFFD450)
    val CORAL = Color(0xFFFF6579)
    val MINT = Color(0xFF75FFD0)
    val LAVENDER = Color(0xFFC6ACFF)
    val INK = Color(0xFF1A1630)
}

private val fmt: NumberFormat = NumberFormat.getIntegerInstance()

/** Which input family to name in cues. */
enum class InputLabel { TOUCH, KEYS, HAND, BUTTONS }

fun cueText(teach: TeachAction, input: InputLabel): String = when (teach) {
    TeachAction.STEP_LEFT -> when (input) { InputLabel.TOUCH -> "Swipe left to follow the trail"; InputLabel.KEYS -> "Press ← to follow the trail"; InputLabel.HAND -> "Flick your hand left"; InputLabel.BUTTONS -> "Tap ← to follow the trail" }
    TeachAction.STEP_RIGHT -> when (input) { InputLabel.TOUCH -> "Swipe right past the bobbin"; InputLabel.KEYS -> "Press → past the bobbin"; InputLabel.HAND -> "Flick your hand right"; InputLabel.BUTTONS -> "Tap → past the bobbin" }
    TeachAction.JUMP -> when (input) { InputLabel.TOUCH -> "Swipe up to hop the ripple"; InputLabel.KEYS -> "Press ↑ or Space to hop"; InputLabel.HAND -> "Flick your hand up to hop"; InputLabel.BUTTONS -> "Tap ↑ to hop" }
    TeachAction.SLIDE -> when (input) { InputLabel.TOUCH -> "Swipe down to fold under the comb"; InputLabel.KEYS -> "Press ↓ to fold under"; InputLabel.HAND -> "Flick your hand down to fold"; InputLabel.BUTTONS -> "Tap ↓ to fold under" }
    TeachAction.DODGE -> when (input) { InputLabel.HAND -> "Flick aside late, as the white edge meets the arc"; else -> "Dodge late, as the white edge meets the arc, for a graze" }
    TeachAction.ACTIVATE -> when (input) { InputLabel.HAND -> "Pinch to arm your Shell"; InputLabel.KEYS -> "Press X or Shift to arm your Shell"; else -> "Tap Power to arm your Shell" }
    TeachAction.TURN -> when (input) { InputLabel.HAND -> "Look at a beacon, or flick sideways to branch"; InputLabel.KEYS -> "Press ← or → to pick a branch"; else -> "Swipe left or right to pick a branch" }
}

/** Glyph for an upcoming decision; silhouettes match the obstacles. */
private enum class Glyph(val label: String) { LEFT("LEFT"), RIGHT("RIGHT"), JUMP("JUMP"), FOLD("FOLD"), BRANCH("BRANCH"), POWER("POWER"), CLEAR("CLEAR") }

private fun glyphOf(u: Upcoming): Glyph = when {
    u.teach == TeachAction.ACTIVATE -> Glyph.POWER
    u.kind == RowKind.FORK -> Glyph.BRANCH
    u.kind == RowKind.RIPPLE -> Glyph.JUMP
    u.kind == RowKind.COMB -> Glyph.FOLD
    u.action is Command.Step -> if ((u.action as Command.Step).dir < 0) Glyph.LEFT else Glyph.RIGHT
    else -> Glyph.CLEAR
}

/** Top-left: metres, multiplier, score and active powers. */
@Composable
fun ScoreBlock(h: HudSnapshot, modifier: Modifier = Modifier) {
    val p = Suite.palette
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(p.glass).border(1.dp, p.glassBorder, RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("${fmt.format(h.metres)}", color = p.onGlass, fontSize = 30.sp, fontWeight = FontWeight.Black)
            Text(" m", color = p.onGlassMuted, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 4.dp))
            Spacer(Modifier.width(10.dp))
            val mult = h.multiplier * (if (h.duetTicks > 0) 2 else 1)
            Text("×$mult", color = Kite.INK, fontSize = 15.sp, fontWeight = FontWeight.Black,
                modifier = Modifier.padding(bottom = 4.dp).clip(RoundedCornerShape(50)).background(if (mult >= 3) Kite.GOLD else Kite.CYAN).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Text(fmt.format(h.score), color = p.onGlassMuted, style = MaterialTheme.typography.labelLarge)
        val powers = buildList {
            if (h.shellTicks > 0) add("Shell" to h.shellTicks)
            if (h.draftTicks > 0) add("Draft" to h.draftTicks)
            if (h.duetTicks > 0) add("Duet ×2" to h.duetTicks)
        }
        if (powers.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
            for ((name, t) in powers) Text("$name ${(t + 59) / 60}s", color = Kite.INK, style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Kite.MINT).padding(horizontal = 8.dp, vertical = 2.dp))
        }
    }
}

/** Top-right: three-knot chase gauge. Shape, colour and text all change with danger. */
@Composable
fun ChaseGauge(h: HudSnapshot, modifier: Modifier = Modifier) {
    if (!h.chaseVisible) return
    val p = Suite.palette
    val pulse by rememberInfiniteTransition(label = "knots").animateFloat(0.55f, 1f, infiniteRepeatable(tween(if (h.knots <= 1) 260 else 520), RepeatMode.Reverse), label = "k")
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(p.glass).border(1.dp, p.glassBorder, RoundedCornerShape(20.dp)).padding(horizontal = 12.dp, vertical = 8.dp)
        .semantics { contentDescription = "Chase knots ${h.knots} of 3" }, horizontalAlignment = Alignment.End) {
        Canvas(Modifier.size(width = 96.dp, height = 28.dp)) {
            val r = size.height * 0.34f
            for (i in 0 until 3) {
                val c = Offset(size.width - r - i * (r * 2.6f), size.height / 2)
                val alive = i < h.knots
                if (alive) {
                    drawCircle(Kite.IVORY, r, c)
                    drawCircle(Kite.CORAL, r * 0.55f, c, style = Stroke(r * 0.3f))
                } else {
                    // Torn knot: a broken ring.
                    drawArc(Kite.CORAL.copy(alpha = 0.6f), 30f, 240f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(r * 0.35f, cap = StrokeCap.Round))
                }
            }
        }
        Text(when (h.knots) { 3 -> "Squall far"; 2 -> "Squall near"; else -> "Squall on your tail!" },
            color = if (h.knots <= 1) Kite.CORAL else p.onGlassMuted, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.alpha(if (h.knots <= 1) pulse else 1f))
    }
}

/**
 * The large upcoming-action glyph with a shrinking timing arc. The arc fills gold during the
 * broad safe window (0.60–0.20 s ahead). A second, smaller glyph previews the next decision.
 * Reads controller fields in the draw phase only; [frameTick] invalidates drawing each frame.
 */
@Composable
fun UpcomingCue(upcoming: () -> Upcoming?, next: () -> Upcoming?, frameTick: () -> Long, larger: Boolean, modifier: Modifier = Modifier) {
    val big = if (larger) 132.dp else 108.dp
    Row(modifier, verticalAlignment = Alignment.Bottom) {
        Canvas(Modifier.size(big)) {
            frameTick()
            val u = upcoming() ?: return@Canvas
            if (u.secondsAhead > SHOW_S) return@Canvas
            drawCue(u, 1f, true)
        }
        Spacer(Modifier.width(6.dp))
        Canvas(Modifier.size(big * 0.5f)) {
            frameTick()
            val u = upcoming() ?: return@Canvas
            val n = next() ?: return@Canvas
            if (u.secondsAhead > SHOW_S || n.secondsAhead > SHOW_S + 1.5f) return@Canvas
            drawCue(n, 0.6f, false)
        }
    }
}

private const val SHOW_S = 1.6f

private fun DrawScope.drawCue(u: Upcoming, alpha: Float, arc: Boolean) {
    val g = glyphOf(u)
    if (g == Glyph.CLEAR) return
    val c = center
    val r = size.minDimension * 0.46f
    val window = u.secondsAhead in 0.20f..0.60f
    // Backing disc for contrast on sky, camera and glasses.
    drawCircle(Color.White.copy(alpha = 0.82f * alpha), r * 0.92f, c)
    if (arc) {
        val frac = (u.secondsAhead / 1.25f).coerceIn(0f, 1f)
        drawArc(Kite.INK.copy(alpha = 0.18f), -90f, 360f, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2), style = Stroke(r * 0.1f))
        drawArc(if (window) Kite.GOLD else Kite.CYAN, -90f, 360f * frac, false, Offset(c.x - r, c.y - r), Size(r * 2, r * 2),
            style = Stroke(if (window) r * 0.18f else r * 0.1f, cap = StrokeCap.Round))
    }
    val s = r * 0.62f
    when (g) {
        Glyph.LEFT, Glyph.RIGHT -> {
            // Three-lane silhouette: striped bobbins on blocked lanes, arrow to the open one.
            val blocked = when (u.kind) { RowKind.TWIN -> listOf(-1, 1); else -> listOf(u.lane) }
            for (l in -1..1) {
                val x = c.x + l * s * 0.62f
                if (l in blocked) {
                    drawRoundRect(Kite.CORAL, Offset(x - s * 0.2f, c.y - s * 0.75f), Size(s * 0.4f, s * 1.2f), CornerRadius(s * 0.1f))
                    drawLine(Color.White, Offset(x - s * 0.18f, c.y - s * 0.1f), Offset(x + s * 0.18f, c.y - s * 0.35f), s * 0.07f)
                    drawLine(Color.White, Offset(x - s * 0.18f, c.y + s * 0.2f), Offset(x + s * 0.18f, c.y - s * 0.05f), s * 0.07f)
                }
            }
            val dir = if (g == Glyph.LEFT) -1f else 1f
            val y = c.y + s * 0.72f
            val path = Path().apply {
                moveTo(c.x - dir * s * 0.55f, y); lineTo(c.x + dir * s * 0.45f, y)
                moveTo(c.x + dir * s * 0.2f, y - s * 0.22f); lineTo(c.x + dir * s * 0.5f, y); lineTo(c.x + dir * s * 0.2f, y + s * 0.22f)
            }
            drawPath(path, Kite.INK, style = Stroke(s * 0.14f, cap = StrokeCap.Round))
        }
        Glyph.JUMP -> {
            // Low ripple with paired wedges, chevron up.
            drawRoundRect(Kite.LAVENDER, Offset(c.x - s, c.y + s * 0.45f), Size(s * 2, s * 0.32f), CornerRadius(s * 0.08f))
            drawLine(Kite.CYAN, Offset(c.x - s, c.y + s * 0.45f), Offset(c.x + s, c.y + s * 0.45f), s * 0.08f)
            chevron(c.x, c.y - s * 0.05f, s * 0.55f, up = true)
        }
        Glyph.FOLD -> {
            // Hanging comb with teeth, chevron down.
            drawRect(Kite.MINT, Offset(c.x - s, c.y - s * 0.85f), Size(s * 2, s * 0.22f))
            for (i in 0 until 5) drawRect(Kite.MINT, Offset(c.x - s * 0.9f + i * s * 0.42f, c.y - s * 0.65f), Size(s * 0.12f, s * 0.42f))
            drawLine(Kite.CORAL, Offset(c.x - s, c.y - s * 0.2f), Offset(c.x + s, c.y - s * 0.2f), s * 0.08f)
            chevron(c.x, c.y + s * 0.4f, s * 0.55f, up = false)
        }
        Glyph.BRANCH -> {
            val path = Path().apply { moveTo(c.x, c.y + s * 0.9f); lineTo(c.x, c.y + s * 0.1f); lineTo(c.x - s * 0.75f, c.y - s * 0.65f); moveTo(c.x, c.y + s * 0.1f); lineTo(c.x + s * 0.75f, c.y - s * 0.65f) }
            drawPath(path, Kite.INK, style = Stroke(s * 0.16f, cap = StrokeCap.Round))
            val goldX = c.x + u.goldSide * s * 0.75f; val mintX = c.x - u.goldSide * s * 0.75f
            val d = s * 0.26f
            drawPath(Path().apply { moveTo(goldX, c.y - s * 0.65f - d); lineTo(goldX + d, c.y - s * 0.65f); lineTo(goldX, c.y - s * 0.65f + d); lineTo(goldX - d, c.y - s * 0.65f); close() }, Kite.GOLD)
            drawCircle(Kite.MINT, d * 0.9f, Offset(mintX, c.y - s * 0.65f))
            drawCircle(Kite.INK, d * 0.35f, Offset(mintX, c.y - s * 0.65f), style = Stroke(d * 0.2f))
        }
        Glyph.POWER -> {
            drawCircle(Kite.MINT, s * 0.6f, c)
            drawCircle(Kite.LAVENDER, s * 0.75f, c, style = Stroke(s * 0.12f))
        }
        Glyph.CLEAR -> {}
    }
}

private fun DrawScope.chevron(x: Float, y: Float, s: Float, up: Boolean) {
    val d = if (up) -1f else 1f
    val path = Path().apply { moveTo(x - s, y - d * s * 0.4f); lineTo(x, y + d * s * 0.45f); lineTo(x + s, y - d * s * 0.4f) }
    drawPath(path, Kite.INK, style = Stroke(s * 0.3f, cap = StrokeCap.Round))
}

/** Text label under the glyph (shape, sound and text for every warning). */
@Composable
fun UpcomingLabel(text: String?, modifier: Modifier = Modifier) {
    if (text == null) return
    Text(text, color = Kite.INK, fontWeight = FontWeight.Black, fontSize = 14.sp, letterSpacing = 1.5.sp,
        modifier = modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.85f)).padding(horizontal = 12.dp, vertical = 3.dp))
}

fun upcomingLabel(u: Upcoming?): String? {
    if (u == null || u.secondsAhead > SHOW_S) return null
    val g = glyphOf(u)
    return if (g == Glyph.CLEAR) null else g.label
}

/** Round control button (56 dp by default). [pulse] highlights it while training waits. */
@Composable
fun ControlButton(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, size: Dp = 56.dp, pulse: Boolean = false, tint: Color = Kite.IVORY) {
    val p = Suite.palette
    val s by rememberInfiniteTransition(label = "pulse").animateFloat(1f, if (pulse) 1.15f else 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "s")
    Box(
        modifier.scale(s).size(size).clip(CircleShape).background(if (pulse) Kite.GOLD else p.glass)
            .border(2.dp, if (pulse) Color.White else p.glassBorder, CircleShape).clickable(onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = if (pulse) Kite.INK else p.onGlass, modifier = Modifier.size(size * 0.5f))
    }
}

/** Held power slot. */
@Composable
fun PowerButton(held: PowerType?, onClick: () -> Unit, pulse: Boolean, modifier: Modifier = Modifier) {
    val p = Suite.palette
    val color = when (held) { PowerType.SHELL -> Kite.MINT; PowerType.DRAFT -> Kite.CYAN; PowerType.DUET -> Kite.GOLD; null -> p.glass }
    val s by rememberInfiniteTransition(label = "pw").animateFloat(1f, if (pulse) 1.15f else 1f, infiniteRepeatable(tween(420), RepeatMode.Reverse), label = "s")
    Column(modifier.scale(s), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(color).border(2.dp, if (held != null) Color.White else p.glassBorder, CircleShape)
                .clickable(enabled = held != null, onClick = onClick).semantics { contentDescription = "Power ${held?.name ?: "empty"}" },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(34.dp)) {
                val c = center; val r = size.minDimension / 2
                when (held) {
                    PowerType.SHELL -> { drawCircle(Kite.INK, r * 0.8f, c, style = Stroke(r * 0.18f)); drawCircle(Kite.INK, r * 0.3f, c) }
                    PowerType.DRAFT -> for (i in 0 until 3) drawArc(Kite.INK, i * 120f, 80f, false, Offset(c.x - r * (0.4f + i * 0.25f), c.y - r * (0.4f + i * 0.25f)), Size(r * (0.8f + i * 0.5f), r * (0.8f + i * 0.5f)), style = Stroke(r * 0.15f, cap = StrokeCap.Round))
                    PowerType.DUET -> { drawCircle(Kite.INK, r * 0.32f, Offset(c.x - r * 0.38f, c.y)); drawCircle(Kite.INK, r * 0.32f, Offset(c.x + r * 0.38f, c.y)) }
                    null -> drawCircle(p.onGlassMuted, r * 0.5f, c, style = Stroke(r * 0.1f))
                }
            }
        }
        Text(held?.let { it.name.lowercase().replaceFirstChar { c -> c.uppercase() } } ?: "Power", color = p.onGlass, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(50)).background(p.glass).padding(horizontal = 6.dp))
    }
}

/** Mirrored directional pad (56 dp each). */
@Composable
fun ArrowPad(onCommand: (Command) -> Unit, pulse: TeachAction?, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        ControlButton(Icons.Rounded.KeyboardArrowUp, "Jump", { onCommand(Command.Jump) }, pulse = pulse == TeachAction.JUMP)
        Row(horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            ControlButton(Icons.AutoMirrored.Rounded.ArrowBack, "Left", { onCommand(Command.Step(-1)) }, pulse = pulse == TeachAction.STEP_LEFT || pulse == TeachAction.TURN || pulse == TeachAction.DODGE)
            ControlButton(Icons.AutoMirrored.Rounded.ArrowForward, "Right", { onCommand(Command.Step(1)) }, pulse = pulse == TeachAction.STEP_RIGHT || pulse == TeachAction.TURN)
        }
        ControlButton(Icons.Rounded.KeyboardArrowDown, "Fold", { onCommand(Command.Slide) }, pulse = pulse == TeachAction.SLIDE)
    }
}

@Composable
fun PauseButton(onClick: () -> Unit, modifier: Modifier = Modifier) = ControlButton(Icons.Rounded.Pause, "Pause", onClick, modifier)

@Composable
fun Countdown(n: Int, modifier: Modifier = Modifier) {
    if (n <= 0) return
    val s by rememberInfiniteTransition(label = "cd").animateFloat(1.25f, 0.95f, infiniteRepeatable(tween(700), RepeatMode.Restart), label = "c")
    Box(modifier.size(140.dp).scale(s).clip(CircleShape).background(Color.White.copy(alpha = 0.88f)).border(4.dp, Kite.GOLD, CircleShape), contentAlignment = Alignment.Center) {
        Text("$n", color = Kite.INK, fontSize = 72.sp, fontWeight = FontWeight.Black)
    }
}
