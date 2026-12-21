package com.ardemos.wobblestack.ui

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
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.xr.Backdrop
import com.ardemos.core.xr.Badge
import com.ardemos.core.xr.Chip
import com.ardemos.core.xr.GlassCard
import com.ardemos.core.xr.GlassIconButton
import com.ardemos.core.xr.GlowButton
import com.ardemos.core.xr.PanelTitle
import com.ardemos.core.xr.Suite
import com.ardemos.wobblestack.Screen
import com.ardemos.wobblestack.WobblestackViewModel
import com.ardemos.wobblestack.engine.ai.Difficulty
import com.ardemos.wobblestack.game.MatchMode
import com.ardemos.wobblestack.game.OnlineStatus
import kotlin.math.sin

private val WOOD = listOf(Color(0xFFD9A86E), Color(0xFFC8955C), Color(0xFFE3B985), Color(0xFFBF8A52))

/** Animated hero: a little tower that wobbles while one block slides in and out. */
@Composable
fun WobbleTowerHero(modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "hero")
    val wobble by t.animateFloat(-2.5f, 2.5f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "w")
    val slide by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "s")
    val accent = Suite.palette.accent
    Canvas(modifier) {
        val levels = 9
        val bw = size.width * 0.34f
        val bh = size.height / (levels + 3)
        val baseY = size.height - bh * 0.8f
        val cx = size.width / 2f
        drawRoundRect(accent.copy(alpha = 0.35f), Offset(cx - bw * 0.75f, baseY), Size(bw * 1.5f, bh * 0.35f), CornerRadius(8f))
        rotate(wobble, pivot = Offset(cx, baseY)) {
            for (lv in 0 until levels) {
                val y = baseY - (lv + 1) * bh
                if (lv % 2 == 0) {
                    // Long side facing us: one wide block, with a slider on level 3.
                    val dx = if (lv == 4) (sin(slide * 6.283f) * 0.5f + 0.5f) * bw * 0.55f else 0f
                    drawRoundRect(WOOD[lv % WOOD.size], Offset(cx - bw / 2 + dx, y), Size(bw, bh * 0.92f), CornerRadius(6f))
                } else {
                    // End-on: three block ends side by side.
                    for (s in 0..2) {
                        if (lv == 3 && s == 1) continue
                        val w = bw / 3f
                        drawRoundRect(WOOD[(lv + s) % WOOD.size], Offset(cx - bw / 2 + s * w + 1.5f, y), Size(w - 3f, bh * 0.92f), CornerRadius(5f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeCard(icon: ImageVector, title: String, subtitle: String, badge: String?, onClick: () -> Unit) {
    val p = Suite.palette
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.glass).border(1.dp, p.glassBorder, RoundedCornerShape(24.dp))
            .clickable(onClick = onClick).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(CircleShape).background(Brush.linearGradient(listOf(p.accent, Color(0xFFFF6A3D)))), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color(0xFF1A1206), modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = p.onGlass)
                if (badge != null) { Spacer(Modifier.width(8.dp)); Badge(badge, p.accent, filled = false) }
            }
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted)
        }
    }
}

@Composable
fun HomeScreen(vm: WobblestackViewModel) {
    Backdrop {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WobbleTowerHero(Modifier.fillMaxWidth().height(220.dp))
            Text("Wobblestack", style = MaterialTheme.typography.displaySmall.copy(fontSize = 44.sp), color = Suite.palette.onGlass)
            Text("Pull a block. Stack it on top. Don't be the one who topples it.",
                style = MaterialTheme.typography.bodyLarge, color = Suite.palette.onGlassMuted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Column(Modifier.widthIn(max = 560.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ModeCard(Icons.Rounded.SmartToy, "Play vs Computer", "Three levels, from friendly to ruthless", null) { vm.go(Screen.SOLO_SETUP) }
                ModeCard(Icons.Rounded.Group, "Pass and Play", "2-4 players share one device", null) { vm.go(Screen.PASS_SETUP) }
                ModeCard(Icons.Rounded.Public, "Play Online", "Two devices, one room code", "Beta") { vm.go(Screen.ONLINE_SETUP) }
                ModeCard(Icons.Rounded.MenuBook, "How to Play", "Rules in 30 seconds", null) { vm.go(Screen.HOW_TO) }
            }
        }
    }
}

@Composable
private fun SetupFrame(title: String, subtitle: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Backdrop {
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
                Spacer(Modifier.width(12.dp))
                PanelTitle(title, subtitle)
            }
            Spacer(Modifier.height(20.dp))
            Box(Modifier.widthIn(max = 560.dp)) { GlassCard(Modifier.fillMaxWidth(), corner = 26.dp, padding = 20.dp) { content() } }
        }
    }
}

@Composable
private fun suiteFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = Suite.palette.onGlass, unfocusedTextColor = Suite.palette.onGlass,
    focusedBorderColor = Suite.palette.accent, unfocusedBorderColor = Suite.palette.glassBorder,
    focusedLabelColor = Suite.palette.accent, unfocusedLabelColor = Suite.palette.onGlassMuted, cursorColor = Suite.palette.accent,
)

@Composable
fun SoloSetupScreen(vm: WobblestackViewModel) {
    var difficulty by remember { mutableStateOf(Difficulty.MEDIUM) }
    var name by remember { mutableStateOf(vm.playerName) }
    val blurb = mapOf(
        Difficulty.EASY to "Plays loose and sometimes takes silly risks.",
        Difficulty.MEDIUM to "Steady hands; always takes the safest block.",
        Difficulty.HARD to "Thinks ahead and leaves you the worst tower it can.",
    )
    SetupFrame("Play vs Computer", "Choose your opponent", onBack = { vm.go(Screen.HOME) }) {
        OutlinedTextField(name, { name = it.take(20) }, label = { Text("Your name") }, singleLine = true, colors = suiteFieldColors(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (d in Difficulty.entries) Chip(d.name.lowercase().replaceFirstChar { it.uppercase() }, onClick = { difficulty = d }, selected = d == difficulty)
        }
        Spacer(Modifier.height(10.dp))
        Text(blurb[difficulty]!!, color = Suite.palette.onGlassMuted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(20.dp))
        GlowButton("Start", onClick = { vm.playerName = name; vm.startSolo(difficulty) })
    }
}

@Composable
fun PassSetupScreen(vm: WobblestackViewModel) {
    val names = remember { mutableStateListOf<String>().apply { addAll(vm.passNames.take(4).let { it + List(4 - it.size) { "" } }) } }
    var count by remember { mutableStateOf(2) }
    SetupFrame("Pass and Play", "One device, 2-4 players", onBack = { vm.go(Screen.HOME) }) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (n in 2..4) Chip("$n players", onClick = { count = n }, selected = n == count)
        }
        Spacer(Modifier.height(16.dp))
        for (i in 0 until count) {
            OutlinedTextField(names[i], { names[i] = it.take(16) }, label = { Text("Player ${i + 1}") }, singleLine = true,
                colors = suiteFieldColors(), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
        Spacer(Modifier.height(12.dp))
        GlowButton("Start", onClick = { vm.startPass((0 until count).map { names[it].ifBlank { "Player ${it + 1}" } }) })
    }
}

@Composable
fun OnlineSetupScreen(vm: WobblestackViewModel) {
    val status by vm.online.status.collectAsState()
    val ui by vm.match.ui.collectAsState()
    var name by remember { mutableStateOf(vm.playerName) }
    var relay by remember { mutableStateOf(vm.relayUrl) }
    var code by remember { mutableStateOf("") }
    // As soon as the session's game starts, go to the table.
    LaunchedEffect(status, ui?.mode) {
        if (status is OnlineStatus.Playing && ui?.mode is MatchMode.Online) vm.go(Screen.GAME)
    }
    val p = Suite.palette
    SetupFrame("Play Online", "Beta: two devices through your own relay", onBack = { vm.online.close(); vm.go(Screen.HOME) }) {
        OutlinedTextField(name, { name = it.take(20) }, label = { Text("Your name") }, singleLine = true, colors = suiteFieldColors(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(relay, { relay = it }, label = { Text("Relay address") }, singleLine = true, colors = suiteFieldColors(), modifier = Modifier.fillMaxWidth())
        Text("Run the relay on a computer: scripts/verify.sh :relay-server:run, then use ws://<its LAN IP>:8080/v1",
            style = MaterialTheme.typography.labelMedium, color = p.onGlassMuted, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(16.dp))
        when (val s = status) {
            is OnlineStatus.WaitingForGuest -> {
                Text("Room code", color = p.onGlassMuted, style = MaterialTheme.typography.labelLarge)
                Text(s.code, style = MaterialTheme.typography.displaySmall.copy(fontSize = 56.sp, letterSpacing = 10.sp, fontWeight = FontWeight.Black), color = p.accent)
                Text("Read it to your friend. The game starts when they join.", color = p.onGlassMuted)
            }
            OnlineStatus.Connecting -> Text("Connecting to the relay...", color = p.onGlass)
            is OnlineStatus.Joining -> Text("Joining room ${s.code}...", color = p.onGlass)
            is OnlineStatus.Playing -> Text("Playing against ${s.opponent}", color = p.success)
            is OnlineStatus.Failed -> Text(s.message, color = p.danger)
            OnlineStatus.Idle -> {}
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            GlowButton("Create room", onClick = { vm.playerName = name; vm.relayUrl = relay; vm.hostOnline() })
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(code, { code = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(5) }, label = { Text("Friend's room code") },
            singleLine = true, colors = suiteFieldColors(), modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Chip("Join room", onClick = { vm.playerName = name; vm.relayUrl = relay; vm.joinOnline(code) }, selected = code.length == 5)
    }
}

@Composable
fun HowToScreen(vm: WobblestackViewModel) {
    val steps = listOf(
        "Place the tower" to "In AR, scan your table and tap it. In Preview it stands on a virtual stage. On Android XR, pinch the glowing pad and drop it on a table.",
        "Pull a block" to "On your turn, tap any block below the top complete level. Its chip shows the risk: Safe, Risky or Reckless.",
        "Steady hands" to "Hold Pull: a marker sweeps the bar. Let go near the centre for the steadiest pull. Edges are shaky.",
        "Stack it on top" to "The glowing slots on top are free. Tap one to place your block. Then it is the next player's turn.",
        "Don't topple it" to "Middle blocks are safe but use up a level. Edge blocks give more pulls but weaken the tower. Whoever topples it loses.",
    )
    SetupFrame("How to Play", "Five things to know", onBack = { vm.go(Screen.HOME) }) {
        for ((i, s) in steps.withIndex()) {
            Row(Modifier.padding(bottom = 14.dp)) {
                Box(Modifier.size(30.dp).clip(CircleShape).background(Suite.palette.accent), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", color = Color(0xFF1A1206), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(s.first, style = MaterialTheme.typography.titleMedium, color = Suite.palette.onGlass)
                    Text(s.second, style = MaterialTheme.typography.bodyMedium, color = Suite.palette.onGlassMuted)
                }
            }
        }
    }
}
