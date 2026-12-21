package com.ardemos.spatialdash.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.xr.*
import com.ardemos.orbitdash.logic.*
import kotlin.math.roundToInt

/** Live per-metric stats and sparkline samples, provided once at the screen root. */
data class KpiExtras(
    val stats: Map<MetricType, WindowStats?> = emptyMap(),
    val sparklines: Map<MetricType, List<Sample>> = emptyMap(),
)
val LocalKpiExtras = androidx.compose.runtime.staticCompositionLocalOf { KpiExtras() }

@Composable
fun OverviewPanel(
    kpis: Map<MetricType, Double>,
    selectedMetric: MetricType,
    onMetricSelected: (MetricType) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    GlassCard(modifier) {
        PanelTitle("Overview", "Live KPIs")
        Spacer(Modifier.height(12.dp))
        
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            MetricType.entries.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { metric ->
                        KpiTile(
                            metric = metric,
                            value = kpis[metric] ?: 0.0,
                            isSelected = metric == selectedMetric,
                            onClick = { onMetricSelected(metric) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun KpiTile(
    metric: MetricType,
    value: Double,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    val animatedValue by animateFloatAsState(
        targetValue = value.toFloat(),
        label = "kpi_value"
    )
    val extras = LocalKpiExtras.current
    val trend = extras.stats[metric]?.trend ?: Trend.FLAT
    val trendColor = when (trend) {
        Trend.UP -> palette.success
        Trend.DOWN -> palette.danger
        Trend.FLAT -> palette.onGlassMuted
    }

    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (isSelected) palette.accent.copy(alpha = 0.15f) else Color.Transparent)
            .border(
                1.dp,
                if (isSelected) palette.accent else palette.glassBorder,
                RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(12.dp)
    ) {
        Column {
            Text(
                metric.label,
                color = palette.onGlassMuted,
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                Formatter.format(animatedValue.toDouble(), metric),
                color = palette.onGlass,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    when (trend) {
                        Trend.UP -> Icons.Rounded.ArrowUpward
                        Trend.DOWN -> Icons.Rounded.ArrowDownward
                        Trend.FLAT -> Icons.Rounded.TrendingFlat
                    },
                    null,
                    tint = trendColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Sparkline(
                    samples = extras.sparklines[metric].orEmpty(),
                    color = palette.accent,
                    modifier = Modifier.weight(1f).height(20.dp)
                )
            }
        }
    }
}

@Composable
private fun Sparkline(
    samples: List<Sample>,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        if (samples.size < 2) return@Canvas
        val min = samples.minOf { it.value }; val max = samples.maxOf { it.value }
        val span = (max - min).takeIf { it > 1e-9 } ?: 1.0
        val t0 = samples.first().timestampMs; val tSpan = (samples.last().timestampMs - t0).coerceAtLeast(1L).toFloat()
        val path = Path()
        samples.forEachIndexed { i, smp ->
            val x = (smp.timestampMs - t0) / tSpan * size.width
            val y = size.height * (1f - ((smp.value - min) / span).toFloat())
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path = path, color = color, style = Stroke(width = 2.dp.toPx()))
    }
}

@Composable
fun TrendPanel(
    series: List<Sample>,
    selectedMetric: MetricType,
    windowMinutes: Int,
    onWindowSelected: (Int) -> Unit,
    onMetricSelected: (MetricType) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    GlassCard(modifier) {
        PanelTitle(
            "Trend",
            "${selectedMetric.label} - $windowMinutes min"
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricType.entries.forEach { metric ->
                    Chip(
                        metric.label,
                        onClick = { onMetricSelected(metric) },
                        selected = metric == selectedMetric
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 5, 15).forEach { minutes ->
                Chip(
                    "$minutes min",
                    onClick = { onWindowSelected(minutes) },
                    selected = minutes == windowMinutes
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        
        if (series.isNotEmpty()) {
            LineChart(
                samples = series,
                color = palette.accent,
                modifier = Modifier.fillMaxWidth().height(180.dp)
            )
        } else {
            Box(
                Modifier.fillMaxWidth().height(180.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("No data", color = palette.onGlassMuted)
            }
        }
    }
}

@Composable
private fun LineChart(
    samples: List<Sample>,
    color: Color,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    val values = samples.map { it.value.toFloat() }
    val minValue = values.min()
    val maxValue = values.max()
    val avgValue = values.average().toFloat()
    
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val padding = 40.dp.toPx()
        val chartWidth = width - padding * 2
        val chartHeight = height - padding * 2
        
        val range = (maxValue - minValue).takeIf { it > 1e-6f } ?: 1f
        val step = chartWidth / (values.size - 1).coerceAtLeast(1)
        
        // Gradient fill
        val fillPath = Path()
        values.forEachIndexed { i, value ->
            val x = padding + i * step
            val y = padding + chartHeight - ((value - minValue) / range * chartHeight)
            if (i == 0) fillPath.moveTo(x, y) else fillPath.lineTo(x, y)
        }
        fillPath.lineTo(padding + chartWidth, padding + chartHeight)
        fillPath.lineTo(padding, padding + chartHeight)
        fillPath.close()
        
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(color.copy(alpha = 0.3f), Color.Transparent)
            )
        )
        
        // Line
        val linePath = Path()
        values.forEachIndexed { i, value ->
            val x = padding + i * step
            val y = padding + chartHeight - ((value - minValue) / range * chartHeight)
            if (i == 0) linePath.moveTo(x, y) else linePath.lineTo(x, y)
        }
        
        drawPath(
            path = linePath,
            color = color,
            style = Stroke(width = 2.dp.toPx())
        )
        
        // Min/Avg/Max guides
        drawLine(
            color = palette.danger.copy(alpha = 0.3f),
            start = Offset(padding, padding + chartHeight - ((minValue - minValue) / range * chartHeight)),
            end = Offset(padding + chartWidth, padding + chartHeight - ((minValue - minValue) / range * chartHeight)),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = palette.onGlassMuted.copy(alpha = 0.3f),
            start = Offset(padding, padding + chartHeight - ((avgValue - minValue) / range * chartHeight)),
            end = Offset(padding + chartWidth, padding + chartHeight - ((avgValue - minValue) / range * chartHeight)),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = palette.success.copy(alpha = 0.3f),
            start = Offset(padding, padding + chartHeight - ((maxValue - minValue) / range * chartHeight)),
            end = Offset(padding + chartWidth, padding + chartHeight - ((maxValue - minValue) / range * chartHeight)),
            strokeWidth = 1.dp.toPx()
        )
    }
}

@Composable
fun AlertsPanel(
    alerts: List<Alert>,
    unackCount: Int,
    onAcknowledge: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    GlassCard(modifier) {
        PanelTitle(
            "Alerts",
            "$unackCount unacknowledged"
        ) {
            if (unackCount > 0) {
                Badge("$unackCount", palette.danger)
            }
        }
        Spacer(Modifier.height(12.dp))
        
        if (alerts.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().height(200.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("No alerts", color = palette.onGlassMuted)
            }
        } else {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 300.dp)
            ) {
                alerts.take(10).forEach { alert ->
                    AlertRow(
                        alert = alert,
                        onAcknowledge = { onAcknowledge(alert.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertRow(
    alert: Alert,
    onAcknowledge: () -> Unit
) {
    val palette = Suite.palette
    val severityColor = when (alert.severity) {
        Severity.CRITICAL -> palette.danger
        Severity.WARNING -> palette.warning
        Severity.INFO -> palette.success
    }
    val alpha by animateFloatAsState(
        targetValue = if (alert.acknowledged) 0.5f else 1f,
        label = "alert_alpha"
    )
    
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(severityColor.copy(alpha = 0.1f))
            .border(1.dp, severityColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
            .clickable(enabled = !alert.acknowledged, onClick = onAcknowledge)
            .padding(12.dp)
            .alpha(alpha),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(severityColor)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                alert.message,
                color = palette.onGlass,
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 13.sp
            )
            Text(
                "${alert.metricType.label} - ${alert.zone.label}",
                color = palette.onGlassMuted,
                style = MaterialTheme.typography.labelSmall
            )
        }
        if (!alert.acknowledged) {
            Text(
                "Tap to acknowledge",
                color = palette.accent,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
fun ZonesPanel(
    zones: Map<Zone, Double>,
    selectedMetric: MetricType,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    GlassCard(modifier) {
        PanelTitle("Zones", selectedMetric.label)
        Spacer(Modifier.height(12.dp))
        
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Zone.entries.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { zone ->
                        ZoneTile(
                            zone = zone,
                            value = zones[zone] ?: 0.0,
                            metric = selectedMetric,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun ZoneTile(
    zone: Zone,
    value: Double,
    metric: MetricType,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    
    // Use same thresholds as Dashboard.checkAlerts
    val (warningThreshold, criticalThreshold, lowIsBad) = when (metric) {
        MetricType.ENERGY -> Triple(200.0, 250.0, false)
        MetricType.CLIMATE -> Triple(28.0, 35.0, false)
        MetricType.NETWORK -> Triple(100.0, 10.0, true)
        MetricType.OCCUPANCY -> Triple(60.0, 80.0, false)
    }
    
    val effectiveValue = if (lowIsBad) -value else value
    val effectiveWarning = if (lowIsBad) -warningThreshold else warningThreshold
    val effectiveCritical = if (lowIsBad) -criticalThreshold else criticalThreshold
    
    val status = when {
        effectiveValue >= effectiveCritical -> "Critical"
        effectiveValue >= effectiveWarning -> "Warning"
        else -> "Normal"
    }
    
    val statusColor = when (status) {
        "Critical" -> palette.danger
        "Warning" -> palette.warning
        else -> palette.success
    }
    
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(statusColor.copy(alpha = 0.1f))
            .border(1.dp, statusColor.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Column {
            Text(
                zone.label,
                color = palette.onGlass,
                style = MaterialTheme.typography.labelLarge
            )
            Spacer(Modifier.height(4.dp))
            Text(
                Formatter.format(value, metric),
                color = palette.onGlass,
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(6.dp))
            Badge(status, statusColor)
        }
    }
}

@Composable
fun ControlsPanel(
    state: DashboardState,
    onScenarioSelected: (Scenario) -> Unit,
    onSpeedSelected: (Speed) -> Unit,
    onPauseToggled: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = Suite.palette
    GlassCard(modifier) {
        PanelTitle("Controls")
        Spacer(Modifier.height(12.dp))
        
        Text(
            "Scenario",
            color = palette.onGlassMuted,
            style = MaterialTheme.typography.labelMedium
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Scenario.entries.forEach { scenario ->
                Chip(
                    scenario.label,
                    onClick = { onScenarioSelected(scenario) },
                    selected = scenario == state.scenario
                )
            }
        }
        
        Spacer(Modifier.height(16.dp))
        
        Text(
            "Speed",
            color = palette.onGlassMuted,
            style = MaterialTheme.typography.labelMedium
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Speed.entries.forEach { speed ->
                Chip(
                    "${speed.multiplier}x",
                    onClick = { onSpeedSelected(speed) },
                    selected = speed == state.speed
                )
            }
        }
        
        Spacer(Modifier.height(16.dp))
        
        GlowButton(
            text = if (state.paused) "Resume" else "Pause",
            onClick = onPauseToggled,
            icon = if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause
        )
    }
}