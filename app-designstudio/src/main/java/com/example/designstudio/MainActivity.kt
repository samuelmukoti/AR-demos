package com.example.designstudio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.designstudio.ui.DesignStudioScreen
import com.example.designstudio.ui.theme.DesignStudioTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DesignStudioTheme {
                DesignStudioScreen(viewModel = viewModel())
            }
        }
    }
}