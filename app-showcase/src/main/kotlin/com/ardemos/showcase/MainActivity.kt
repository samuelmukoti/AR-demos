package com.ardemos.showcase

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ardemos.core.xr.SuiteTheme
import com.ardemos.spotlight.logic.Product

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val accent = androidx.compose.ui.graphics.Color(0xFFFF6FB5)
            
            SuiteTheme(accent = accent) {
                val viewModel: SpotlightViewModel = viewModel()
                val uiState by viewModel.uiState.collectAsState()
                
                // M20: Add system Back handling
                BackHandler(enabled = uiState.screen != SpotlightUiState.Screen.CAROUSEL) {
                    when (uiState.screen) {
                        SpotlightUiState.Screen.VIEWER,
                        SpotlightUiState.Screen.BAG -> {
                            viewModel.navigateToScreen(SpotlightUiState.Screen.CAROUSEL)
                        }
                        SpotlightUiState.Screen.COMPARE -> {
                            viewModel.navigateToScreen(SpotlightUiState.Screen.VIEWER)
                        }
                        else -> { /* Already at carousel, do nothing */ }
                    }
                }
                
                when (uiState.screen) {
                    SpotlightUiState.Screen.CAROUSEL -> {
                        CarouselScreen(
                            viewModel = viewModel,
                            onProductSelected = { product ->
                                viewModel.navigateToScreen(SpotlightUiState.Screen.VIEWER)
                            }
                        )
                    }
                    
                    SpotlightUiState.Screen.VIEWER -> {
                        ViewerScreen(
                            viewModel = viewModel,
                            onBack = { viewModel.navigateToScreen(SpotlightUiState.Screen.CAROUSEL) },
                            onShowBag = { viewModel.navigateToScreen(SpotlightUiState.Screen.BAG) }
                        )
                    }
                    
                    SpotlightUiState.Screen.COMPARE -> {
                        CompareScreen(
                            viewModel = viewModel,
                            onBack = { viewModel.navigateToScreen(SpotlightUiState.Screen.VIEWER) }
                        )
                    }
                    
                    SpotlightUiState.Screen.BAG -> {
                        BagScreen(
                            viewModel = viewModel,
                            onBack = { viewModel.navigateToScreen(SpotlightUiState.Screen.VIEWER) }
                        )
                    }
                }
            }
        }
    }
}
