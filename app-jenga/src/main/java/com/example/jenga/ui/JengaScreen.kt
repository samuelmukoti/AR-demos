package com.example.jenga.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.jenga.JengaViewModel
import com.example.jenga.ai.JengaAi
import com.example.jenga.game.Block
import com.example.jenga.game.GameStatus
import com.example.jenga.game.Orientation
import com.example.jenga.game.Player
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.PlaneFinderConfig
import com.google.ar.core.Session

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JengaScreen(viewModel: JengaViewModel) {
    val state by viewModel.towerState.collectAsState()
    val stability by viewModel.stability.collectAsState()
    val message by viewModel.message.collectAsState()
    val inHand by viewModel.blockInHand.collectAsState()
    val difficulty by viewModel.difficulty.collectAsState()

    var arError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AR Jenga Arena") },
                actions = {
                    TextButton(onClick = { viewModel.restart() }) { Text("New Game") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Status strip
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(message, style = MaterialTheme.typography.titleMedium)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Stability", style = MaterialTheme.typography.labelMedium)
                        LinearProgressIndicator(
                            progress = { stability },
                            modifier = Modifier
                                .weight(1f)
                                .height(8.dp),
                            color = when {
                                stability > 0.6f -> Color(0xFF4CAF50)
                                stability > 0.35f -> Color(0xFFFFC107)
                                else -> Color(0xFFF44336)
                            }
                        )
                        Text(
                            "${(stability * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            // AR viewport
            Box(modifier = Modifier.weight(1f)) {
                TowerArView(
                    modifier = Modifier.fillMaxSize(),
                    blocks = state.blocks,
                    legalBlockIds = state.blocks
                        .filter { state.isLegalMove(it) }
                        .map { it.id }
                        .toSet(),
                    onBlockTap = { id -> viewModel.humanPullBlock(id) },
                    onError = { arError = it }
                )

                if (arError != null) {
                    Text(
                        "AR Error: $arError",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .padding(8.dp)
                    )
                }

                if (state.status != GameStatus.IN_PROGRESS) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Text(
                            text = if (state.status == GameStatus.WON) "🏆 YOU WIN!" else "💥 TOWER FELL",
                            style = MaterialTheme.typography.headlineMedium,
                            modifier = Modifier.padding(24.dp)
                        )
                    }
                }
            }

            // Bottom controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (inHand != null && state.currentPlayer == Player.HUMAN) {
                    Text("Place your block on top:", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SlotButton("Left") { viewModel.humanPlaceOnTop(0) }
                        SlotButton("Center") { viewModel.humanPlaceOnTop(1) }
                        SlotButton("Right") { viewModel.humanPlaceOnTop(2) }
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("AI:", style = MaterialTheme.typography.labelMedium)
                    JengaAi.Difficulty.entries.forEach { d ->
                        FilterChip(
                            selected = d == difficulty,
                            onClick = { viewModel.setDifficulty(d) },
                            label = { Text(d.name.lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Blocks left: ${state.remainingBlocks.size}",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotButton(label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) { Text(label) }
}

/**
 * Renders the Jenga tower as colored boxes in AR space.
 * Tap a block to pull it. Legal blocks glow; illegal ones are dimmed.
 */
@Composable
private fun TowerArView(
    modifier: Modifier = Modifier,
    blocks: List<Block>,
    legalBlockIds: Set<Int>,
    onBlockTap: (Int) -> Unit,
    onError: (String) -> Unit
) {
    // MVP rendering: a tap-driven schematic 2.5D board that maps to the
    // 3D tower model. Full Filament node-per-block rendering is the
    // Phase-2 upgrade (see DEVELOPMENT.md).
    val levels = blocks.groupBy { it.level }.toSortedMap()

    AndroidView(
        modifier = modifier,
        factory = { context ->
            try {
                ArCoreApk.getInstance().requestInstall(context, true)
                Session(context, Config().apply {
                    planeFinderConfig = PlaneFinderConfig.Builder()
                        .setHorizontalPlaneFindingMode(PlaneFinderConfig.Mode.HORIZONTAL)
                        .build()
                }).also { it.resume() }
                android.view.View(context) // AR session created; rendering overlay is Compose
            } catch (e: Exception) {
                onError(e.message ?: "AR unavailable")
                android.view.View(context)
            }
        }
    )

    // Tower board (rendered over the camera feed in a full impl)
    Column(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.25f))
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        levels.entries.reversed().forEach { (level, levelBlocks) ->
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                levelBlocks.forEach { block ->
                    val isLegal = block.id in legalBlockIds
                    val isRemoved = block.isRemoved
                    val isOnTop = block.isPlacedOnTop

                    Box(
                        modifier = Modifier
                            .width(if (block.orientation == Orientation.X) 72.dp else 20.dp)
                            .height(if (block.orientation == Orientation.X) 20.dp else 72.dp)
                            .background(
                                when {
                                    isRemoved -> Color.Transparent
                                    isOnTop -> Color(0xFF4DD0C4)
                                    isLegal -> Color(0xFFD7A86E)
                                    else -> Color(0xFF5D4037)
                                }
                            )
                            .clickable(enabled = isLegal && !isOnTop) {
                                onBlockTap(block.id)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isRemoved) {
                            Text("✕", color = Color.Gray)
                        }
                    }
                }
            }
        }
    }
}