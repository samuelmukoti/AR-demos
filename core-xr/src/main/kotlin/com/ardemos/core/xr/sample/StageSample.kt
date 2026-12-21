package com.ardemos.core.xr.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ardemos.core.logic.Model
import com.ardemos.core.logic.PartSpec
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Quats
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.rgb
import com.ardemos.core.xr.CoachMark
import com.ardemos.core.xr.DemoMode
import com.ardemos.core.xr.DemoStage
import com.ardemos.core.xr.GlassCard
import com.ardemos.core.xr.GlassIconButton
import com.ardemos.core.xr.ModeSwitcher
import com.ardemos.core.xr.PlacedModel
import com.ardemos.core.xr.SpatialLayout
import com.ardemos.core.xr.Suite
import com.ardemos.core.xr.SuiteTheme
import com.ardemos.core.xr.XrPanelSpec
import com.ardemos.core.xr.coachLine
import com.ardemos.core.xr.isSpatial
import com.ardemos.core.xr.rememberDemoModeState
import com.ardemos.core.xr.rememberStageState

/** Reference usage of core-xr: one model, picking, mode switching, coach marks, XR panel. */
val SampleModel = Model(
    "sample",
    listOf(
        PartSpec("base", Primitive.CYLINDER, Vec3(0.24f, 0.02f, 0.24f), Pose3(Vec3(0f, 0.01f, 0f)), rgb(0x2A3550)),
        PartSpec("body", Primitive.BOX, Vec3(0.12f, 0.12f, 0.12f), Pose3(Vec3(0f, 0.09f, 0f), Quats.yawDegrees(20f)), rgb(0x7CF7FF)),
        PartSpec("orb", Primitive.SPHERE, Vec3(0.06f, 0.06f, 0.06f), Pose3(Vec3(0f, 0.19f, 0f)), rgb(0xFFB547), emissive = true),
        PartSpec("tip", Primitive.CONE, Vec3(0.05f, 0.08f, 0.05f), Pose3(Vec3(0f, 0.26f, 0f)), rgb(0xFF6FB5)),
    ),
)

@Composable
fun StageSampleScreen(appName: String, accent: Color) {
    SuiteTheme(accent = accent) {
        val modeState = rememberDemoModeState()
        val stage = rememberStageState()
        var picked by remember { mutableStateOf<String?>(null) }
        val models = listOf(PlacedModel("sample", SampleModel, highlightedParts = setOfNotNull(picked)))
        val panel: @Composable () -> Unit = {
            GlassCard(Modifier.width(320.dp)) {
                Text(appName, style = MaterialTheme.typography.headlineSmall, color = Suite.palette.onGlass)
                Text(picked?.let { "Picked: $it" } ?: "Tap a part", color = Suite.palette.onGlassMuted)
                ModeSwitcher(modeState, Modifier.padding(top = 12.dp))
            }
        }
        if (modeState.mode == DemoMode.XR && isSpatial()) {
            SpatialLayout(listOf(XrPanelSpec("info", 360.dp, 240.dp, x = (-420).dp, content = panel))) {
                DemoStage(DemoMode.XR, models, state = stage, onPick = { picked = it.partId })
            }
        } else {
            DemoStage(modeState.mode, models, Modifier.fillMaxSize(), state = stage, onPick = { picked = it.partId }) {
                Column(Modifier.safeDrawingPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    panel()
                    CoachMark(coachLine(stage.status, modeState.mode))
                }
                Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.BottomEnd) {
                    GlassIconButton(Icons.Rounded.Refresh, "Reset", onClick = { stage.reset() })
                }
            }
        }
    }
}
