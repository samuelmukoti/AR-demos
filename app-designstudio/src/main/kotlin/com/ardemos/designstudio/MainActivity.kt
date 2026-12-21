package com.ardemos.designstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.graphics.Color
import com.ardemos.core.xr.SuiteTheme
import com.ardemos.core.xr.rememberDemoModeState
import com.ardemos.core.xr.rememberStageState
import com.ardemos.core.xr.isSpatial
import com.ardemos.core.xr.DemoMode
import com.ardemos.designstudio.ui.RoomcraftScreen
import com.ardemos.designstudio.ui.RoomcraftXRScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SuiteTheme(accent = Color(0xFF4CE0A0)) {
                val viewModel = viewModel<RoomcraftViewModel>()
                val modeState = rememberDemoModeState()
                val stage = rememberStageState()
                
                // Route to XR or phone UI
                if (modeState.mode == DemoMode.XR && isSpatial()) {
                    RoomcraftXRScreen(
                        viewModel = viewModel,
                        stage = stage,
                        modeState = modeState
                    )
                } else {
                    RoomcraftScreen(
                        viewModel = viewModel,
                        stage = stage,
                        modeState = modeState
                    )
                }
            }
        }
    }
}
