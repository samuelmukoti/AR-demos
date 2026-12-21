package com.ardemos.spatialdash.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Edit
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rgb
import com.ardemos.core.xr.*
import com.ardemos.orbitdash.logic.*
import com.ardemos.spatialdash.presenter.OrbitDashViewModel

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.offset
import androidx.xr.compose.platform.LocalSpatialConfiguration
import androidx.xr.compose.platform.requestFullSpace
import androidx.xr.compose.platform.requestHomeSpace
import com.ardemos.core.logic.compose
import com.ardemos.core.logic.transformPoint
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun OrbitDashScreen(
    viewModel: OrbitDashViewModel = viewModel()
) {
    val state by viewModel.state.collectAsState()
    val kpis by viewModel.kpis.collectAsState()
    val series by viewModel.selectedSeries.collectAsState()
    val alerts by viewModel.alerts.collectAsState()
    val zones by viewModel.zones.collectAsState()
    val unackCount by viewModel.unacknowledgedCount.collectAsState()
    val kpiStats by viewModel.kpiStats.collectAsState()
    val sparklines by viewModel.sparklines.collectAsState()

    val modeState = rememberDemoModeState()
    val stage = rememberStageState()
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val scope = rememberCoroutineScope()
    val hasXr = LocalSpatialConfiguration.current.hasXrSpatialFeature

    // Layout persistence (M14): load once, save on every change.
    val prefs = remember { context.getSharedPreferences("orbitdash", Context.MODE_PRIVATE) }
    LaunchedEffect(Unit) {
        prefs.getString("layout", null)?.let { json ->
            runCatching { ArcLayoutEngine().deserialize(json) }.getOrNull()?.let(viewModel::setLayout)
        }
    }
    LaunchedEffect(state.layout) {
        runCatching { prefs.edit().putString("layout", ArcLayoutEngine().serialize(state.layout)).apply() }
    }

    CompositionLocalProvider(LocalKpiExtras provides KpiExtras(kpiStats, sparklines)) {
        when {
            modeState.mode == DemoMode.XR && isSpatial() -> XrPresentation(
                state = state, kpis = kpis, series = series, alerts = alerts, zones = zones,
                unackCount = unackCount, viewModel = viewModel,
                onHomeSpace = { activity?.let { a -> scope.launch { runCatching { a.requestHomeSpace() } } } },
            )
            // Aura / XR device in Home Space: a readable 2D dashboard plus the way into the wall.
            hasXr -> Box(Modifier.fillMaxSize()) {
                Dashboard2DView(state, kpis, series, alerts, zones, unackCount, viewModel)
                Box(Modifier.fillMaxSize().safeDrawingPadding().padding(20.dp), contentAlignment = Alignment.BottomCenter) {
                    GlowButton(
                        "Enter the spatial wall",
                        icon = Icons.Rounded.ViewInAr,
                        onClick = {
                            modeState.select(DemoMode.XR)
                            activity?.let { a -> scope.launch { runCatching { a.requestFullSpace() } } }
                        },
                    )
                }
            }
            else -> PhonePresentation(
                modeState = modeState, state = state, kpis = kpis, series = series, alerts = alerts,
                zones = zones, unackCount = unackCount, viewModel = viewModel, stage = stage,
            )
        }
    }
}

@Composable
private fun XrPresentation(
    state: DashboardState,
    kpis: Map<MetricType, Double>,
    series: List<Sample>,
    alerts: List<Alert>,
    zones: Map<Zone, Double>,
    unackCount: Int,
    viewModel: OrbitDashViewModel,
    onHomeSpace: () -> Unit,
) {
    val visible = state.layout.panels.filter { it.visible }.map { it.type }.toSet()
    fun dp(m: Float) = (m * 1000f).dp // 1 m of layout ≈ 1000 dp on the wall
    val panelSize = state.layout.panels.associate { it.type to (dp(it.width) to dp(it.height)) }
    val specs = buildList {
        if (PanelType.OVERVIEW in visible) add(XrPanelSpec("overview", 520.dp, 440.dp, content = {
            Box {
                OverviewPanel(kpis = kpis, selectedMetric = state.selectedMetric, onMetricSelected = viewModel::selectMetric)
                // The one orbiter (PRODUCT-PLAN 4.2): scenario, speed and the way back to Home Space.
                EdgeOrbiter(Edge.Bottom) {
                    GlassCard(corner = 40.dp, padding = 10.dp) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            for (sc in Scenario.entries) Chip(sc.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
                                onClick = { viewModel.setScenario(sc) }, selected = state.scenario == sc)
                            Chip(if (state.speed == Speed.TEN_X) "10x" else "1x",
                                onClick = { viewModel.setSpeed(if (state.speed == Speed.TEN_X) Speed.ONE_X else Speed.TEN_X) })
                            GlassIconButton(if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, "Pause", onClick = viewModel::togglePause)
                            GlassIconButton(Icons.Rounded.Home, "Home Space", onClick = onHomeSpace)
                        }
                    }
                }
            }
        }))
        if (PanelType.TREND in visible) add(XrPanelSpec("trend", 620.dp, 440.dp, content = {
            TrendPanel(series = series, selectedMetric = state.selectedMetric, windowMinutes = state.windowMinutes,
                onWindowSelected = viewModel::setWindow, onMetricSelected = viewModel::selectMetric)
        }))
        if (PanelType.ALERTS in visible) add(XrPanelSpec("alerts", 500.dp, 480.dp, content = {
            AlertsPanel(alerts = alerts, unackCount = unackCount, onAcknowledge = viewModel::acknowledgeAlert)
        }))
        if (PanelType.ZONES in visible) add(XrPanelSpec("zones", 480.dp, 400.dp, content = {
            ZonesPanel(zones = zones, selectedMetric = state.selectedMetric)
        }))
        if (PanelType.CONTROLS in visible) add(XrPanelSpec("controls", 420.dp, 360.dp, content = {
            ControlsPanel(state = state, onScenarioSelected = viewModel::setScenario, onSpeedSelected = viewModel::setSpeed, onPauseToggled = viewModel::togglePause)
        }))
    }
    @Suppress("UNUSED_VARIABLE") val unused = panelSize
    // Curve tighter for a smaller arc radius; Aura's ~70° field of view fits about three panels at once.
    SpatialPanelRow(panels = specs, curveRadius = dp(state.layout.radius).coerceIn(900.dp, 3000.dp))
}

@Composable
private fun PhonePresentation(
    modeState: DemoModeState,
    state: DashboardState,
    kpis: Map<MetricType, Double>,
    series: List<Sample>,
    alerts: List<Alert>,
    zones: Map<Zone, Double>,
    unackCount: Int,
    viewModel: OrbitDashViewModel,
    stage: StageState
) {
    var show2D by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var selectedPanelId by remember { mutableStateOf<String?>(null) }
    val slabs = tabletopSlabs(state.layout, kpis, unackCount)
    val density = LocalDensity.current

    Box(Modifier.fillMaxSize()) {
        if (show2D) {
            Dashboard2DView(state, kpis, series, alerts, zones, unackCount, viewModel)
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.TopEnd) {
                GlassIconButton(Icons.Rounded.ViewInAr, "3D view", onClick = { show2D = false })
            }
        } else {
            DemoStage(
                mode = modeState.mode,
                models = slabs.map { it.placed },
                modifier = Modifier.fillMaxSize(),
                state = stage,
                config = StageConfig(previewTarget = com.ardemos.core.logic.Vec3(0f, 0.14f, 0f), previewDistance = 0.95f, previewPitchDegrees = 18f, previewYawDegrees = 0f, groundRadius = 0.45f),
                onPick = { pick -> selectedPanelId = pick.modelKey },
                onArUnavailable = { modeState.select(DemoMode.PREVIEW) },
            ) {
                // Labels pinned above each slab (projector gives pixels; re-read every frame).
                @Suppress("UNUSED_EXPRESSION") stage.frame
                for (slab in slabs) {
                    val px = stage.projector.project(slab.labelPoint) ?: continue
                    Box(Modifier.offset { IntOffset(px.x.roundToInt() - with(density) { 60.dp.roundToPx() }, px.y.roundToInt() - with(density) { 26.dp.roundToPx() }) }) {
                        Badge(slab.label, slab.statusColor)
                    }
                }
                Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        ModeSwitcher(modeState)
                        Spacer(Modifier.weight(1f))
                        GlassIconButton(Icons.Rounded.Edit, "Edit layout", onClick = { editing = true })
                        GlassIconButton(Icons.Rounded.Dashboard, "2D dashboard", onClick = { show2D = true })
                    }
                    CoachMark(coachLine(stage.status, modeState.mode, placeHint = "Tap your table to place the mission wall"))
                }
            }
        }

        selectedPanelId?.let { panelId ->
            PanelBottomSheet(panelId, state, kpis, series, alerts, zones, unackCount, viewModel, onDismiss = { selectedPanelId = null })
        }
        if (editing) LayoutEditor(state.layout, onChange = viewModel::setLayout, onReset = viewModel::resetLayout, onDone = { editing = false })
    }
}

/** Layout editing (M14): arc radius, per-panel visibility and size, reset. Persisted by the caller. */
@Composable
private fun LayoutEditor(layout: ArcLayout, onChange: (ArcLayout) -> Unit, onReset: () -> Unit, onDone: () -> Unit) {
    val p = Suite.palette
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)).clickable(onClick = onDone), contentAlignment = Alignment.BottomCenter) {
        GlassCard(Modifier.fillMaxWidth().padding(12.dp).clickable(enabled = false) {}, corner = 26.dp) {
            PanelTitle("Edit layout", "Arc radius, panels and sizes") {
                GlassIconButton(Icons.Rounded.Check, "Done", onClick = onDone)
            }
            Spacer(Modifier.height(8.dp))
            Text("Arc radius  ${"%.1f".format(java.util.Locale.ROOT, layout.radius)} m", color = p.onGlassMuted, style = MaterialTheme.typography.labelLarge)
            Slider(value = layout.radius, onValueChange = { onChange(layout.copy(radius = it)) }, valueRange = 1.2f..4f)
            for (panel in layout.panels) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(panel.type.name.lowercase().replaceFirstChar { it.uppercase() }, color = p.onGlass, modifier = Modifier.weight(1f))
                    Chip("Wider", onClick = { onChange(layout.copy(panels = layout.panels.map { if (it.id == panel.id) it.copy(width = (it.width * 1.15f).coerceAtMost(1.2f)) else it })) })
                    Spacer(Modifier.width(6.dp))
                    Chip("Narrower", onClick = { onChange(layout.copy(panels = layout.panels.map { if (it.id == panel.id) it.copy(width = (it.width / 1.15f).coerceAtLeast(0.3f)) else it })) })
                    Spacer(Modifier.width(6.dp))
                    Switch(checked = panel.visible, onCheckedChange = { v -> onChange(layout.copy(panels = layout.panels.map { if (it.id == panel.id) it.copy(visible = v) else it })) })
                }
            }
            Spacer(Modifier.height(8.dp))
            Chip("Reset layout", onClick = onReset, icon = Icons.Rounded.Refresh)
        }
    }
}

@Composable
private fun Dashboard2DView(
    state: DashboardState,
    kpis: Map<MetricType, Double>,
    series: List<Sample>,
    alerts: List<Alert>,
    zones: Map<Zone, Double>,
    unackCount: Int,
    viewModel: OrbitDashViewModel
) {
    val palette = Suite.palette
    
    Column(
        Modifier
            .fillMaxSize()
            .background(if (palette.isOpticalSeeThrough) Color(0xFFF4F7FF) else Color(0xFF0B0F17))
            .safeDrawingPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            "Orbit Dash - Harbour House",
            style = MaterialTheme.typography.headlineSmall,
            color = palette.onGlass
        )

        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 320.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(state.layout.panels.filter { it.visible }) { panel ->
                when (panel.type) {
                    PanelType.OVERVIEW -> OverviewPanel(
                        kpis = kpis,
                        selectedMetric = state.selectedMetric,
                        onMetricSelected = viewModel::selectMetric
                    )
                    PanelType.TREND -> TrendPanel(
                        series = series,
                        selectedMetric = state.selectedMetric,
                        windowMinutes = state.windowMinutes,
                        onWindowSelected = viewModel::setWindow,
                        onMetricSelected = viewModel::selectMetric
                    )
                    PanelType.ALERTS -> AlertsPanel(
                        alerts = alerts,
                        unackCount = unackCount,
                        onAcknowledge = viewModel::acknowledgeAlert
                    )
                    PanelType.ZONES -> ZonesPanel(
                        zones = zones,
                        selectedMetric = state.selectedMetric
                    )
                    PanelType.CONTROLS -> ControlsPanel(
                        state = state,
                        onScenarioSelected = viewModel::setScenario,
                        onSpeedSelected = viewModel::setSpeed,
                        onPauseToggled = viewModel::togglePause
                    )
                }
            }
        }
    }
}

@Composable
private fun PanelBottomSheet(
    panelId: String,
    state: DashboardState,
    kpis: Map<MetricType, Double>,
    series: List<Sample>,
    alerts: List<Alert>,
    zones: Map<Zone, Double>,
    unackCount: Int,
    viewModel: OrbitDashViewModel,
    onDismiss: () -> Unit
) {
    val palette = Suite.palette
    
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(palette.glass)
                .padding(24.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        panelId.replaceFirstChar { it.uppercase() },
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.onGlass,
                        modifier = Modifier.weight(1f)
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.Check,
                        contentDescription = "Close",
                        onClick = onDismiss
                    )
                }

                val panel = state.layout.panels.find { it.id == panelId }
                when (panel?.type) {
                    PanelType.OVERVIEW -> OverviewPanel(
                        kpis = kpis,
                        selectedMetric = state.selectedMetric,
                        onMetricSelected = viewModel::selectMetric
                    )
                    PanelType.TREND -> TrendPanel(
                        series = series,
                        selectedMetric = state.selectedMetric,
                        windowMinutes = state.windowMinutes,
                        onWindowSelected = viewModel::setWindow,
                        onMetricSelected = viewModel::selectMetric
                    )
                    PanelType.ALERTS -> AlertsPanel(
                        alerts = alerts,
                        unackCount = unackCount,
                        onAcknowledge = viewModel::acknowledgeAlert
                    )
                    PanelType.ZONES -> ZonesPanel(
                        zones = zones,
                        selectedMetric = state.selectedMetric
                    )
                    PanelType.CONTROLS -> ControlsPanel(
                        state = state,
                        onScenarioSelected = viewModel::setScenario,
                        onSpeedSelected = viewModel::setSpeed,
                        onPauseToggled = viewModel::togglePause
                    )
                    null -> {}
                }
            }
        }
    }
}

private class Slab(val placed: PlacedModel, val label: String, val labelPoint: com.ardemos.core.logic.Vec3, val statusColor: Color)

/**
 * The phone presentation: the room-scale arc, shrunk onto the table (1:8), as world-anchored slabs
 * with an emissive status edge and live bar columns that follow the KPIs (M11, M14).
 */
private fun tabletopSlabs(layout: ArcLayout, kpis: Map<MetricType, Double>, unackCount: Int): List<Slab> {
    val s = 0.125f
    val poses = ArcLayoutEngine().calculateLayout(layout)
    val centre = com.ardemos.core.logic.Vec3(layout.centerX, layout.centerY, layout.centerZ)
    // Arc panels face its centre; on the table the viewer stands in front, so shift the arc back.
    val shift = com.ardemos.core.logic.Vec3(0f, 0f, layout.radius * s * 0.55f)
    return poses.mapNotNull { pp ->
        val panel = layout.panels.find { it.id == pp.panelId }?.takeIf { it.visible } ?: return@mapNotNull null
        val local = pp.pose.translation - centre
        val pos = com.ardemos.core.logic.Vec3(local.x * s, 0.16f + local.y * s, local.z * s) + shift
        val w = panel.width * s * 1.6f; val h = panel.height * s * 1.6f
        val (accent, label) = when (panel.type) {
            PanelType.OVERVIEW -> 0x7CF7FF to "Overview"
            PanelType.TREND -> 0xB18CFF to "Trend"
            PanelType.ALERTS -> (if (unackCount > 0) 0xFF5C7A else 0x4CE0A0) to (if (unackCount > 0) "Alerts  $unackCount" else "Alerts  clear")
            PanelType.ZONES -> 0x4CE0A0 to "Zones"
            PanelType.CONTROLS -> 0xFFC25C to "Controls"
        }
        val parts = mutableListOf(
            PartSpec("slab", Primitive.BOX, com.ardemos.core.logic.Vec3(w, h, 0.008f), Pose3(), rgb(0xDCE6FF)),
            PartSpec("edge", Primitive.BOX, com.ardemos.core.logic.Vec3(w, 0.006f, 0.010f), Pose3(com.ardemos.core.logic.Vec3(0f, -h / 2f, 0f)), rgb(accent), emissive = true),
            PartSpec("stand", Primitive.CYLINDER, com.ardemos.core.logic.Vec3(0.008f, pos.y - h / 2f, 0.008f), Pose3(com.ardemos.core.logic.Vec3(0f, -h / 2f - (pos.y - h / 2f) / 2f, 0f)), rgb(0x9AA6C2)),
        )
        if (panel.type == PanelType.OVERVIEW) {
            // Four live bars, one per KPI, normalised to the metric range.
            MetricType.entries.forEachIndexed { i, m ->
                val v = kpis[m] ?: 0.0
                val f = ((v - m.minRange) / (m.maxRange - m.minRange)).toFloat().coerceIn(0.05f, 1f)
                val bh = h * 0.7f * f
                val bx = -w * 0.3f + i * (w * 0.2f)
                parts += PartSpec("bar$i", Primitive.BOX, com.ardemos.core.logic.Vec3(w * 0.12f, bh, 0.012f),
                    Pose3(com.ardemos.core.logic.Vec3(bx, -h * 0.4f + bh / 2f, 0.01f)), rgb(listOf(0xFFB547, 0x7CF7FF, 0xB18CFF, 0x4CE0A0)[i]), emissive = true)
            }
        }
        val pose = Pose3(pos, pp.pose.rotation)
        Slab(
            placed = PlacedModel(panel.id, Model(panel.id, parts), pose),
            label = label,
            labelPoint = pose.transformPoint(com.ardemos.core.logic.Vec3(0f, h / 2f + 0.02f, 0f)),
            statusColor = Color(0xFF000000.toInt() or accent),
        )
    }
}
