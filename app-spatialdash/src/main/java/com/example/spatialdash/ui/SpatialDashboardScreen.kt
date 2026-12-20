package com.example.spatialdash.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.spatialdash.SpatialDashboardViewModel
import com.example.spatialdash.data.TelemetrySnapshot

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpatialDashboardScreen(viewModel: SpatialDashboardViewModel = viewModel()) {
    val snapshot by viewModel.snapshot.collectAsState()

    var showCharts by remember { mutableStateOf(true) }
    var widgets by remember {
        mutableStateOf(
            listOf(
                WidgetState("cpu", "CPU", "🔥"),
                WidgetState("memory", "Memory", "💾"),
                WidgetState("network", "Network", "📡"),
                WidgetState("temperature", "Temp", "🌡")
            )
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Spatial Dashboard") },
                actions = {
                    FilterChip(
                        selected = showCharts,
                        onClick = { showCharts = !showCharts },
                        label = { Text(if (showCharts) "Charts" else "Cards") }
                    )
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Live telemetry — anchored in your space",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (showCharts) {
                SparklineChart(
                    history = snapshot.history,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    label = "CPU % (30s)"
                )
            }

            widgets.forEach { widget ->
                when (widget.id) {
                    "cpu" -> MetricCard(widget, "${snapshot.cpu.toInt()}%", snapshot.cpu / 100f)
                    "memory" -> MetricCard(widget, "${String.format("%.1f", snapshot.memoryGb)} GB", (snapshot.memoryGb / 16f).toFloat())
                    "network" -> MetricCard(widget, "${snapshot.networkMbps.toInt()} Mbps", (snapshot.networkMbps / 900f).toFloat())
                    "temperature" -> MetricCard(widget, "${String.format("%.0f", snapshot.temperatureC)}°C", (snapshot.temperatureC - 30) / 60f)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { viewModel.setRunning(true) }) { Text("Resume") }
                OutlinedButton(onClick = { viewModel.setRunning(false) }) { Text("Pause") }
            }
        }
    }
}

private data class WidgetState(val id: String, val title: String, val icon: String)

@Composable
private fun MetricCard(widget: WidgetState, value: String, progress: Float) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(widget.icon, fontSize = 28.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    widget.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                )
            }
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun SparklineChart(
    history: List<Double>,
    modifier: Modifier = Modifier,
    label: String
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (history.size < 2) return@Canvas
                val stepX = size.width / (history.size - 1)
                val path = Path()
                history.forEachIndexed { i, v ->
                    val x = i * stepX
                    val y = size.height * (1 - (v / 100f).toFloat().coerceIn(0f, 1f))
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = Color(0xFF7CB8FF),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4.dp.toPx())
                )
            }
        }
    }
}