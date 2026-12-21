package com.ardemos.core.xr

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier

enum class DemoMode { XR, AR, PREVIEW }

@Composable
fun rememberDemoMode(): DemoMode {
    return DemoMode.PREVIEW
}

@Composable
fun DemoStage(
    mode: DemoMode,
    modifier: Modifier = Modifier,
    overlay: @Composable (() -> Unit)? = null
) {
    // Stub implementation
}