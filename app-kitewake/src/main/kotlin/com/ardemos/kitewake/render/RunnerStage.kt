package com.ardemos.kitewake.render

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ardemos.core.xr.DemoMode
import com.ardemos.kitewake.RunController

/** Placement / tracking status of the phone stage, for coach marks. */
enum class StageStatus { READY, SCANNING, PLACING, LOST, UNAVAILABLE }

/**
 * Dispatches to the renderer for the active mode. Exactly one renderer exists at a time and it is
 * the run's only frame driver. XR (when spatial) is handled by the spatial screen; before Full
 * Space is granted the XR mode shows Preview, so the game never dead-ends.
 */
@Composable
fun RunnerStage(
    mode: DemoMode,
    controller: RunController,
    orbit: CameraOrbit,
    modifier: Modifier = Modifier,
    onProjector: (GameProjector?) -> Unit = {},
    onStatus: (StageStatus) -> Unit = {},
    onArUnavailable: () -> Unit = {},
    placement: ArPlacement = ArPlacement(),
    overlay: @Composable BoxScope.() -> Unit,
) {
    when (mode) {
        DemoMode.AR -> ArStage(controller, modifier, onStatus, onArUnavailable, placement, overlay)
        else -> {
            androidx.compose.runtime.LaunchedEffect(mode) { onStatus(StageStatus.READY) }
            PreviewStage(controller, orbit, modifier, onProjector, overlay)
        }
    }
}
