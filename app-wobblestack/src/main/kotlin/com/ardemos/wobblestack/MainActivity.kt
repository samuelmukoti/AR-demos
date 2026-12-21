package com.ardemos.wobblestack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.ardemos.core.xr.DemoMode
import com.ardemos.core.xr.DemoStage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DemoStage(DemoMode.PREVIEW)
        }
    }
}
