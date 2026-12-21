package com.ardemos.kitewake.ui

import androidx.compose.runtime.Composable
import com.ardemos.core.xr.DemoModeState
import com.ardemos.kitewake.KitewakeViewModel

/** Spatial play screen (Android XR Full Space). */
@Composable
fun XrRunScreen(vm: KitewakeViewModel, modeState: DemoModeState) {
    com.ardemos.kitewake.render.XrRunnerStage(vm, modeState)
}
