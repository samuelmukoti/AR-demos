package com.example.xrdesignstudio.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.xrdesignstudio.viewmodel.XRDesignStudioViewModel

@Composable
fun SpatialToolbar(
    modifier: Modifier = Modifier,
    viewModel: XRDesignStudioViewModel
) {
    Card(
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Placement mode toggle
            FilledIconButton(
                onClick = { viewModel.togglePlacementMode() }
            ) {
                Icon(
                    imageVector = Icons.Default.LocationOn,
                    contentDescription = "Toggle Placement Mode"
                )
            }
            
            // Add object
            FilledIconButton(
                onClick = { /* Show object picker */ }
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Object"
                )
            }
            
            // Delete selected
            FilledIconButton(
                onClick = { viewModel.deleteSelectedElement() },
                enabled = viewModel.uiState.value.selectedElement != null
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete Selected"
                )
            }
        }
    }
}