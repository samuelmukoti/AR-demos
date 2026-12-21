package com.ardemos.core.xr

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.Orbiter
import androidx.xr.compose.spatial.OrbiterPosition
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.SpatialCurvedRow
import androidx.xr.compose.subspace.layout.SpatialArrangement
import androidx.xr.compose.subspace.layout.SpatialAlignment
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.offset
import androidx.xr.compose.subspace.layout.width

/** Spatial panel description for [SpatialLayout]. Offsets are in dp in front of the user. */
data class XrPanelSpec(
    val key: String,
    val width: Dp = 560.dp,
    val height: Dp = 640.dp,
    /** Horizontal / vertical / depth offset of the panel centre. Negative z is farther away. */
    val x: Dp = 0.dp,
    val y: Dp = 0.dp,
    val z: Dp = 0.dp,
    val content: @Composable () -> Unit,
)

/**
 * Places panels in the user's space on Android XR. Each panel is a real spatial panel (grab bar,
 * resize, follows system input). [stage] renders 3D content (DemoStage in XR mode) alongside.
 * Call only when [isSpatial] is true.
 */
@Composable
fun SpatialLayout(panels: List<XrPanelSpec>, stage: @Composable () -> Unit = {}) {
    stage()
    Subspace {
        for (p in panels) {
            SpatialPanel(
                SubspaceModifier.width(p.width).height(p.height).offset(p.x, p.y, p.z),
            ) { p.content() }
        }
    }
}

/** A row of equally spaced panels, used by Orbit Dash for its curved wall on XR. */
@Composable
fun SpatialPanelRow(panels: List<XrPanelSpec>, curveRadius: Dp = 1400.dp) {
    Subspace {
        SpatialCurvedRow(curveRadius = curveRadius, horizontalArrangement = SpatialArrangement.spacedBy(24.dp)) {
            for (p in panels) SpatialPanel(SubspaceModifier.width(p.width).height(p.height)) { p.content() }
        }
    }
}

/** Floating toolbar attached to the edge of the enclosing spatial panel; inline on phones. */
@Composable
fun EdgeOrbiter(edge: Edge = Edge.Bottom, content: @Composable () -> Unit) {
    val position = when (edge) {
        Edge.Bottom -> OrbiterPosition.BottomCenter()
        Edge.Top -> OrbiterPosition.TopCenter()
        Edge.Start -> OrbiterPosition.CenterStart()
        Edge.End -> OrbiterPosition.CenterEnd()
    }
    Orbiter(position = position, content = content)
}

enum class Edge { Top, Bottom, Start, End }
