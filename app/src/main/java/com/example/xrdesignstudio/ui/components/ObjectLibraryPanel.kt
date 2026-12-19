package com.example.xrdesignstudio.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.xrdesignstudio.viewmodel.XRDesignStudioViewModel

@Composable
fun ObjectLibraryPanel(
    modifier: Modifier = Modifier,
    viewModel: XRDesignStudioViewModel
) {
    Card(
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Object Library",
                style = MaterialTheme.typography.titleLarge
            )
            
            Divider()
            
            // Demo objects
            LibraryObjectItem(
                name = "Chair",
                icon = "🪑",
                onClick = {
                    viewModel.placeObject(
                        modelPath = "models/chair.glb",
                        objectId = "chair_${System.currentTimeMillis()}",
                        objectName = "Chair"
                    )
                }
            )
            
            LibraryObjectItem(
                name = "Table",
                icon = "🪑",
                onClick = {
                    viewModel.placeObject(
                        modelPath = "models/table.glb",
                        objectId = "table_${System.currentTimeMillis()}",
                        objectName = "Table"
                    )
                }
            )
            
            LibraryObjectItem(
                name = "Lamp",
                icon = "💡",
                onClick = {
                    viewModel.placeObject(
                        modelPath = "models/lamp.glb",
                        objectId = "lamp_${System.currentTimeMillis()}",
                        objectName = "Lamp"
                    )
                }
            )
            
            LibraryObjectItem(
                name = "Plant",
                icon = "🪴",
                onClick = {
                    viewModel.placeObject(
                        modelPath = "models/plant.glb",
                        objectId = "plant_${System.currentTimeMillis()}",
                        objectName = "Plant"
                    )
                }
            )
            
            LibraryObjectItem(
                name = "Sofa",
                icon = "🛋️",
                onClick = {
                    viewModel.placeObject(
                        modelPath = "models/sofa.glb",
                        objectId = "sofa_${System.currentTimeMillis()}",
                        objectName = "Sofa"
                    )
                }
            )
        }
    }
}

@Composable
fun LibraryObjectItem(
    name: String,
    icon: String,
    onClick: () -> Unit
) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = icon,
                style = MaterialTheme.typography.headlineMedium
            )
            Text(
                text = name,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.align(androidx.compose.ui.Alignment.CenterVertically)
            )
        }
    }
}