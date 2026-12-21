package com.ardemos.designstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.ardemos.core.xr.*
import com.ardemos.roomcraft.logic.StarterLayouts
import com.ardemos.roomcraft.logic.LayoutCodec
import kotlinx.coroutines.launch

/**
 * Top bar with app title, undo/redo, item count, save/open, and mode switcher.
 */
@Composable
fun TopBar(
    itemCount: Int,
    canUndo: Boolean,
    canRedo: Boolean,
    modeState: DemoModeState,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showClearConfirm by remember { mutableStateOf(false) }
    
    GlassCard(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // App title
            Text(
                "Roomcraft",
                style = MaterialTheme.typography.titleLarge,
                color = Suite.palette.onGlass,
                fontWeight = FontWeight.Bold
            )
            
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // Undo/Redo
                GlassIconButton(
                    icon = Icons.Rounded.Undo,
                    contentDescription = "Undo",
                    onClick = onUndo,
                    enabled = canUndo
                )
                
                GlassIconButton(
                    icon = Icons.Rounded.Redo,
                    contentDescription = "Redo",
                    onClick = onRedo,
                    enabled = canRedo
                )
                
                // Item count badge
                Badge(
                    text = "$itemCount items",
                    color = Suite.palette.accent
                )
                
                // Save/Open
                GlassIconButton(
                    icon = Icons.Rounded.Save,
                    contentDescription = "Save layout",
                    onClick = onSave
                )
                
                GlassIconButton(
                    icon = Icons.Rounded.FolderOpen,
                    contentDescription = "Open layout",
                    onClick = onOpen
                )
                
                // Clear all
                GlassIconButton(
                    icon = Icons.Rounded.DeleteForever,
                    contentDescription = "Clear all",
                    onClick = { showClearConfirm = true }
                )
            }
        }
        
        Spacer(Modifier.height(12.dp))
        
        // Mode switcher
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModeSwitcher(modeState)
        }
    }
    
    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all items?") },
            text = { Text("This will remove all furniture from the scene.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAll()
                        showClearConfirm = false
                    }
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Save layout dialog.
 */
@Composable
fun SaveLayoutDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var layoutName by remember { mutableStateOf("") }
    
    androidx.xr.compose.spatial.SpatialDialog(onDismissRequest = onDismiss) {
        GlassCard {
            Text(
                "Save Layout",
                style = MaterialTheme.typography.titleLarge,
                color = Suite.palette.onGlass
            )
            
            Spacer(Modifier.height(16.dp))
            
            OutlinedTextField(
                value = layoutName,
                onValueChange = { layoutName = it },
                label = { Text("Layout name") },
                modifier = Modifier.fillMaxWidth()
            )
            
            Spacer(Modifier.height(16.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel")
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = {
                        if (layoutName.isNotBlank()) {
                            onSave(layoutName)
                            onDismiss()
                        }
                    },
                    enabled = layoutName.isNotBlank()
                ) {
                    Text("Save")
                }
            }
        }
    }
}

/**
 * Open layout dialog showing saved layouts.
 */
@Composable
fun OpenLayoutDialog(
    layouts: List<com.ardemos.designstudio.LayoutInfo>,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    androidx.xr.compose.spatial.SpatialDialog(onDismissRequest = onDismiss) {
        GlassCard {
            Text(
                "Open Layout",
                style = MaterialTheme.typography.titleLarge,
                color = Suite.palette.onGlass
            )
            
            Spacer(Modifier.height(16.dp))
            
            if (layouts.isEmpty()) {
                Text(
                    "No saved layouts",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Suite.palette.onGlassMuted
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.heightIn(max = 300.dp)
                ) {
                    for (layout in layouts) {
                        LayoutItem(
                            layout = layout,
                            onOpen = { onOpen(layout.fileName) },
                            onDelete = { onDelete(layout.fileName) }
                        )
                    }
                }
            }
            
            Spacer(Modifier.height(16.dp))
            
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Close")
            }
        }
    }
}

/**
 * Individual layout item in the open dialog.
 */
@Composable
private fun LayoutItem(
    layout: com.ardemos.designstudio.LayoutInfo,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Suite.palette.glass.copy(alpha = 0.5f))
            .clickable(onClick = onOpen)
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                layout.name,
                style = MaterialTheme.typography.bodyLarge,
                color = Suite.palette.onGlass
            )
            Text(
                "${layout.size / 1024} KB",
                style = MaterialTheme.typography.bodySmall,
                color = Suite.palette.onGlassMuted
            )
        }
        
        GlassIconButton(
            icon = Icons.Rounded.Delete,
            contentDescription = "Delete layout",
            onClick = onDelete
        )
    }
}

/**
 * Starter layouts menu.
 */
@Composable
fun StarterLayoutsMenu(
    onLoad: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val layouts = StarterLayouts.all().keys.toList()
    
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            "Starter Layouts",
            style = MaterialTheme.typography.titleMedium,
            color = Suite.palette.onGlass
        )
        
        for (layoutName in layouts) {
            Button(
                onClick = { onLoad(layoutName) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(layoutName)
            }
        }
    }
}