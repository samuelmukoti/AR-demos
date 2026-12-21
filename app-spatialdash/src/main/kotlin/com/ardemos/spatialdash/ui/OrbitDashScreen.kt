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
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rgb
import com.ardemos.core.xr.*
import com.ardemos.orbitdash.logic.*
import com.ardemos.spatialdash.presenter.OrbitDashViewModel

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

    val modeState = rememberDemoModeState()
    val stage = rememberStageState()

    if (modeState.mode == DemoMode.XR && isSpatial()) {
        XrPresentation(
            state = state,
            kpis = kpis,
            series = series,
            alerts = alerts,
            zones = zones,
            unackCount = unackCount,
            viewModel = viewModel,
            stage = stage
        )
    } else {
        PhonePresentation(
            modeState = modeState,
            state = state,
            kpis = kpis,
            series = series,
            alerts = alerts,
            zones = zones,
            unackCount = unackCount,
            viewModel = viewModel,
            stage = stage
        )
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
    stage: StageState
) {
    val panelSpecs = listOf(
        XrPanelSpec(
            key = "overview",
            width = 480.dp,
            height = 400.dp,
            content = {
                OverviewPanel(
                    kpis = kpis,
                    selectedMetric = state.selectedMetric,
                    onMetricSelected = viewModel::selectMetric
                )
            }
        ),
        XrPanelSpec(
            key = "trend",
            width = 560.dp,
            height = 400.dp,
            content = {
                TrendPanel(
                    series = series,
                    selectedMetric = state.selectedMetric,
                    windowMinutes = state.windowMinutes,
                    onWindowSelected = viewModel::setWindow,
                    onMetricSelected = viewModel::selectMetric
                )
            }
        ),
        XrPanelSpec(
            key = "alerts",
            width = 480.dp,
            height = 480.dp,
            content = {
                AlertsPanel(
                    alerts = alerts,
                    unackCount = unackCount,
                    onAcknowledge = viewModel::acknowledgeAlert
                )
            }
        ),
        XrPanelSpec(
            key = "zones",
            width = 480.dp,
            height = 360.dp,
            content = {
                ZonesPanel(
                    zones = zones,
                    selectedMetric = state.selectedMetric
                )
            }
        ),
        XrPanelSpec(
            key = "controls",
            width = 400.dp,
            height = 320.dp,
            content = {
                ControlsPanel(
                    state = state,
                    onScenarioSelected = viewModel::setScenario,
                    onSpeedSelected = viewModel::setSpeed,
                    onPauseToggled = viewModel::togglePause
                )
            }
        )
    )

    Box(Modifier.fillMaxSize()) {
        SpatialPanelRow(
            panels = panelSpecs,
            curveRadius = 1400.dp
        )
    }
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
    var selectedPanelId by remember { mutableStateOf<String?>(null) }

    val models = remember(state.layout) {
        createSlabModels(state.layout)
    }

    SuiteTheme(accent = Color(0xFF7CF7FF)) {
        Box(Modifier.fillMaxSize()) {
            if (show2D) {
                Dashboard2DView(
                    state = state,
                    kpis = kpis,
                    series = series,
                    alerts = alerts,
                    zones = zones,
                    unackCount = unackCount,
                    viewModel = viewModel
                )
            } else {
                DemoStage(
                    mode = modeState.mode,
                    models = models,
                    modifier = Modifier.fillMaxSize(),
                    state = stage,
                    onPick = { pick ->
                        selectedPanelId = pick.partId
                    }
                ) {
                    Column(
                        Modifier
                            .safeDrawingPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModeSwitcher(modeState)
                            Spacer(Modifier.weight(1f))
                            GlassIconButton(
                                icon = if (show2D) Icons.Rounded.ViewInAr else Icons.Rounded.Dashboard,
                                contentDescription = "Toggle view",
                                onClick = { show2D = !show2D }
                            )
                        }
                        CoachMark(coachLine(stage.status, modeState.mode))
                    }

                    Box(
                        Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .padding(16.dp),
                        contentAlignment = Alignment.BottomEnd
                    ) {
                        GlassIconButton(
                            icon = Icons.Rounded.Refresh,
                            contentDescription = "Reset layout",
                            onClick = { viewModel.resetLayout() }
                        )
                    }
                }
            }

            selectedPanelId?.let { panelId ->
                PanelBottomSheet(
                    panelId = panelId,
                    state = state,
                    kpis = kpis,
                    series = series,
                    alerts = alerts,
                    zones = zones,
                    unackCount = unackCount,
                    viewModel = viewModel,
                    onDismiss = { selectedPanelId = null }
                )
            }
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
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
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

private fun createSlabModels(layout: ArcLayout): List<PlacedModel> {
    val engine = ArcLayoutEngine()
    val poses = engine.calculateLayout(layout)
    
    return poses.map { panelPose ->
        val panel = layout.panels.find { it.id == panelPose.panelId }
        val baseColor = when (panel?.type) {
            PanelType.OVERVIEW -> rgb(0x7CF7FF)
            PanelType.TREND -> rgb(0xB18CFF)
            PanelType.ALERTS -> rgb(0xFF5C7A)
            PanelType.ZONES -> rgb(0x4CE0A0)
            PanelType.CONTROLS -> rgb(0xFFC25C)
            null -> rgb(0x2A3550)
        }
        
        Model(
            id = panelPose.panelId,
            parts = listOf(
                PartSpec(
                    id = "slab",
                    primitive = Primitive.BOX,
                    size = Vec3(0.6f, 0.4f, 0.02f),
                    localPose = panelPose.pose,
                    color = baseColor
                )
            )
        ).let { PlacedModel(panelPose.panelId, it) }
    }
}