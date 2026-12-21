package com.ardemos.core.xr

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.xr.compose.platform.LocalSpatialCapabilities
import androidx.xr.compose.platform.LocalSpatialConfiguration
import androidx.xr.compose.platform.requestFullSpace
import androidx.xr.compose.platform.requestHomeSpace
import com.ardemos.core.logic.Vec3
import com.google.ar.core.ArCoreApk
import kotlinx.coroutines.delay

/** How the demo is presented. See EXECUTION.md §A. */
enum class DemoMode(val label: String) {
    XR("Spatial"),
    AR("AR"),
    PREVIEW("Preview"),
}

/** Which modes this device supports, and which one is active. */
@Stable
class DemoModeState internal constructor(initial: DemoMode, available: Set<DemoMode>) {
    var mode by mutableStateOf(initial)
    var available by mutableStateOf(available)
        internal set

    fun select(mode: DemoMode) { if (mode in available) this.mode = mode }

    /** Cycles AR <-> Preview on phones (XR devices stay spatial unless the user goes to Home Space). */
    fun toggleArPreview() {
        mode = if (mode == DemoMode.AR) DemoMode.PREVIEW else if (DemoMode.AR in available) DemoMode.AR else DemoMode.PREVIEW
    }
}

private fun arAvailability(context: Context): Boolean? = try {
    val a = ArCoreApk.getInstance().checkAvailability(context)
    if (a.isTransient) null else a.isSupported
} catch (t: Throwable) { false }

/**
 * Picks the presentation mode at runtime: XR on Android XR devices (XREAL Aura, headsets), AR on
 * ARCore phones, Preview anywhere else. [preferPreview] starts phones in Preview (Spotlight does
 * this) while still offering AR.
 */
@Composable
fun rememberDemoModeState(preferPreview: Boolean = false): DemoModeState {
    val context = LocalContext.current
    val hasXr = LocalSpatialConfiguration.current.hasXrSpatialFeature
    val state = remember {
        val ar = !hasXr && arAvailability(context) == true
        val available = buildSet {
            add(DemoMode.PREVIEW)
            if (hasXr) add(DemoMode.XR)
            if (ar) add(DemoMode.AR)
        }
        val initial = when {
            hasXr -> DemoMode.XR
            ar && !preferPreview -> DemoMode.AR
            else -> DemoMode.PREVIEW
        }
        DemoModeState(initial, available)
    }
    // ARCore's availability check can be transient at first launch; poll briefly.
    LaunchedEffect(Unit) {
        if (hasXr) return@LaunchedEffect
        repeat(10) {
            when (arAvailability(context)) {
                true -> {
                    if (DemoMode.AR !in state.available) {
                        state.available = state.available + DemoMode.AR
                        if (!preferPreview && state.mode == DemoMode.PREVIEW) state.mode = DemoMode.AR
                    }
                    return@LaunchedEffect
                }
                false -> return@LaunchedEffect
                null -> delay(400)
            }
        }
    }
    // On XR devices, go to Full Space for 3D content; Home Space when the user picks Preview.
    val activity = context as? ComponentActivity
    LaunchedEffect(state.mode, hasXr) {
        if (!hasXr || activity == null) return@LaunchedEffect
        runCatching { if (state.mode == DemoMode.XR) activity.requestFullSpace() else activity.requestHomeSpace() }
    }
    return state
}

/** True while spatial UI is live (Full Space on an XR device). */
@Composable
fun isSpatial(): Boolean = LocalSpatialCapabilities.current.isSpatialUiEnabled

/**
 * Renders [models] in the active [mode]. Coordinates are stage-local (see [PlacedModel]).
 *
 * - **AR**: scan, tap a surface to anchor the stage (facing the user), then taps pick models.
 * - **Preview**: virtual ground, orbit camera (drag / pinch / twist).
 * - **XR**: glTF entities on a grabbable pad that snaps to real tables and floors; pinch picks.
 *
 * [overlay] is drawn above the 3D view on phones only. On XR, put UI in spatial panels (see
 * [XrPanel]); [overlay] is not shown there.
 */
@Composable
fun DemoStage(
    mode: DemoMode,
    models: List<PlacedModel>,
    modifier: Modifier = Modifier,
    state: StageState = rememberStageState(),
    config: StageConfig = StageConfig(),
    onPick: (StagePick) -> Unit = {},
    onSurfaceTap: (Vec3) -> Unit = {},
    onDrag: ((StageDrag) -> Unit)? = null,
    onTransform: ((StageTransform) -> Unit)? = null,
    onArUnavailable: () -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val callbacks = StageCallbacks(onPick, onSurfaceTap, onDrag, onTransform)
    when (mode) {
        // Before Full Space is granted (or after the user returns to Home Space) the app is a
        // flat panel: show Preview there rather than an empty window.
        DemoMode.XR -> if (isSpatial()) XrStage(models, config, state, callbacks)
            else PreviewStage(models, config, state, callbacks, modifier, overlay)
        DemoMode.AR -> ArStage(models, config, state, callbacks, onArUnavailable, modifier, overlay)
        DemoMode.PREVIEW -> PreviewStage(models, config, state, callbacks, modifier, overlay)
    }
}
