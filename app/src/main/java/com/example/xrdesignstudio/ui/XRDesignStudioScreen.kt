package com.example.xrdesignstudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.example.xrdesignstudio.ui.components.ObjectLibraryPanel
import com.example.xrdesignstudio.ui.components.SpatialToolbar
import com.example.xrdesignstudio.ui.components.ARViewport
import com.example.xrdesignstudio.ui.components.PlacementIndicator
import com.example.xrdesignstudio.viewmodel.XRDesignStudioViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XRDesignStudioScreen(
    viewModel: XRDesignStudioViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("XR Design Studio") },
                actions = {
                    IconButton(onClick = { viewModel.toggleHandTracking() }) {
                        Icon(
                            imageVector = if (uiState.isHandTrackingEnabled) {
                                Icons.Default.Check
                            } else {
                                Icons.Default.Close
                            },
                            contentDescription = "Toggle Hand Tracking"
                        )
                    }
                    IconButton(onClick = { viewModel.clearScene() }) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Clear Scene"
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // AR Viewport
            ARViewport(
                modifier = Modifier.fillMaxSize(),
                viewModel = viewModel
            )
            
            // Placement Indicator
            if (uiState.isPlacementMode && uiState.canPlace) {
                PlacementIndicator(
                    pose = uiState.currentPlacementPose,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            
            // Spatial Toolbar
            SpatialToolbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                viewModel = viewModel
            )
            
            // Object Library Panel
            ObjectLibraryPanel(
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(16.dp)
                    .width(300.dp),
                viewModel = viewModel
            )
            
            // Status Overlay
            if (uiState.isTracking) {
                TrackingStatusOverlay(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp),
                    isTracking = uiState.isTracking,
                    detectedPlanesCount = uiState.detectedPlanesCount
                )
            }
        }
    }
}

@Composable
fun TrackingStatusOverlay(
    modifier: Modifier = Modifier,
    isTracking: Boolean,
    detectedPlanesCount: Int
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(
            containerColor = if (isTracking) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isTracking) "Tracking Active" else "Tracking Lost",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "• $detectedPlanesCount planes detected",
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}