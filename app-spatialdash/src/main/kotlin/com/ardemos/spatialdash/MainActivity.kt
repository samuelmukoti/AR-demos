package com.ardemos.spatialdash

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import com.ardemos.core.xr.SuiteTheme
import com.ardemos.spatialdash.ui.OrbitDashScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SuiteTheme(accent = Color(0xFF7CF7FF)) {
                OrbitDashScreen()
            }
        }
    }
}
