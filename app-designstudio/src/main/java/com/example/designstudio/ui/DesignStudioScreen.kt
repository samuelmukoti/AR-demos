package com.example.designstudio.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.designstudio.CatalogItem
import com.example.designstudio.DesignStudioViewModel
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.sceneform.AnchorNode
import com.google.ar.sceneform.ArSceneView
import com.google.ar.sceneform.rendering.ModelRenderable

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DesignStudioScreen(viewModel: DesignStudioViewModel) {
    val catalog by viewModel.selectedCatalogItem.collectAsState()
    val placed by viewModel.placedObjects.collectAsState()
    val selected by viewModel.selectedPlaced.collectAsState()

    var arReady by remember { mutableStateOf(false) }
    var arError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("XR Design Studio") })
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            ArView(
                modifier = Modifier.fillMaxSize(),
                onSessionReady = { arReady = true },
                onError = { arError = it },
                onPlaceAt = { pose -> viewModel.placeAt(pose) }
            )

            if (arError != null) {
                Text(
                    text = "AR Error: $arError",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (selected != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(onClick = { viewModel.rotateSelected(-15f) }) { Text("⟲ 15°") }
                        FilledTonalButton(onClick = { viewModel.rotateSelected(15f) }) { Text("⟳ 15°") }
                        FilledTonalButton(onClick = { viewModel.scaleSelected(0.8f) }) { Text("−") }
                        FilledTonalButton(onClick = { viewModel.scaleSelected(1.25f) }) { Text("+") }
                        FilledTonalButton(
                            onClick = { viewModel.deleteSelected() },
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) { Text("Delete") }
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DesignStudioViewModel.DEFAULT_CATALOG) { item ->
                        CatalogCard(
                            item = item,
                            isSelected = item.id == catalog.id,
                            onClick = { viewModel.selectCatalogItem(item) }
                        )
                    }
                }
            }

            Text(
                text = "${placed.size} objects placed",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(8.dp)
            )
        }
    }
}

@Composable
private fun CatalogCard(
    item: CatalogItem,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected)
                MaterialTheme.colorScheme.primaryContainer
            else
                MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(12.dp)
        ) {
            Text(item.emoji, style = MaterialTheme.typography.headlineSmall)
            Text(item.displayName, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun ArView(
    modifier: Modifier = Modifier,
    onSessionReady: () -> Unit,
    onError: (String) -> Unit,
    onPlaceAt: (com.google.ar.core.Pose) -> Unit
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            val view = ArSceneView(context)
            try {
                val installStatus = ArCoreApk.getInstance()
                    .requestInstall(context, true)
                if (installStatus == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    onError("ARCore installation requested — relaunch after install")
                    return@AndroidView view
                }
                val session = Session(context, Config().apply {
                    planeFinderConfig = com.google.ar.core.PlaneFinderConfig.Builder()
                        .setHorizontalPlaneFindingMode(com.google.ar.core.PlaneFinderConfig.Mode.HORIZONTAL)
                        .build()
                })
                session.resume()
                onSessionReady()
                view.session = session
            } catch (e: Exception) {
                onError(e.message ?: "Unknown AR error")
            }
            view
        }
    )
}