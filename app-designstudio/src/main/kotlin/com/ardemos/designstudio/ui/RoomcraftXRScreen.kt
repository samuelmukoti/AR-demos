package com.ardemos.designstudio.ui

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
import androidx.compose.ui.unit.dp
import androidx.xr.compose.spatial.Orbiter
import androidx.xr.compose.spatial.OrbiterPosition
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.width
import com.ardemos.core.xr.*
import com.ardemos.roomcraft.logic.FurnitureCatalog
import com.ardemos.roomcraft.logic.PlacedItem
import com.ardemos.roomcraft.logic.RoomScene
import com.ardemos.designstudio.RoomcraftViewModel
import com.ardemos.designstudio.LayoutInfo

/**
 * XR-specific UI with 2 spatial panels (Catalog on left, Inspector/Layouts on right).
 * DemoStage(XR) renders between them.
 */
@Composable
fun RoomcraftXRScreen(
    viewModel: RoomcraftViewModel,
    stage: StageState,
    modeState: DemoModeState
) {
    val scene by viewModel.scene.collectAsState()
    val selectedCatalogId by viewModel.selectedCatalogId.collectAsState()
    val overlappingIds by viewModel.overlappingIds.collectAsState()
    val layouts by viewModel.layouts.collectAsState()
    
    var showSaveDialog by remember { mutableStateOf(false) }
    var showOpenDialog by remember { mutableStateOf(false) }
    
    // XR layout: catalog panel on left, stage in middle, inspector on right
    SpatialLayout(
        panels = listOf(
            XrPanelSpec(
                key = "catalog",
                width = 400.dp,
                height = 600.dp,
                x = (-480).dp,
                y = 0.dp,
                z = (-200).dp,
                content = {
                    CatalogPanel(
                        selectedCatalogId = selectedCatalogId,
                        onSelect = { viewModel.selectCatalogItem(it) }
                    )
                }
            ),
            XrPanelSpec(
                key = "inspector",
                width = 400.dp,
                height = 600.dp,
                x = 480.dp,
                y = 0.dp,
                z = (-200).dp,
                content = {
                    InspectorLayoutPanel(
                        scene = scene,
                        overlappingIds = overlappingIds,
                        layouts = layouts,
                        onRecolour = { id, color -> viewModel.recolourItem(id, color) },
                        onDuplicate = { id -> viewModel.duplicateItem(id) },
                        onDelete = { id -> viewModel.deleteItem(id) },
                        onResetScale = { id -> viewModel.scaleItem(id, 1.0f) },
                        onSave = { showSaveDialog = true },
                        onOpen = { showOpenDialog = true },
                        onClearAll = { viewModel.clearAll() },
                        onLoadStarter = { name -> viewModel.loadStarterLayout(name) }
                    )
                }
            )
        )
    ) {
        // DemoStage in XR mode - rendered at dollhouse scale on the pad
        DemoStage(
            mode = DemoMode.XR,
            models = scene.items.map { item ->
                val catalogItem = FurnitureCatalog.getItem(item.catalogId)
                if (catalogItem != null) {
                    val model = if (item.mainColor != null) {
                        catalogItem.withColor(item.mainColor!!)
                    } else {
                        catalogItem.model
                    }
                    
                    PlacedModel(
                        key = item.id,
                        model = model,
                        pose = com.ardemos.core.logic.Pose3(item.position),
                        scale = item.scale * 0.25f, // Dollhouse scale for XR pad
                        highlightedParts = if (item.id == scene.selectedId) setOf("all") else emptySet(),
                        pickable = true
                    )
                } else null
            }.filterNotNull(),
            modifier = Modifier.fillMaxSize(),
            state = stage,
            config = StageConfig(
                dragModels = true,
                xrPadRadius = 0.6f,
                xrAnchorToTables = true,
                xrAnchorToFloors = true
            ),
            onPick = { pick ->
                // Pinch picked an item
                viewModel.selectItem(pick.modelKey)
            },
            onSurfaceTap = { point ->
                // Tap on ground - place selected item or add measure point
                val catalogId = selectedCatalogId
                if (catalogId != null) {
                    viewModel.placeItem(catalogId, point)
                }
            },
            onDrag = { drag ->
                // Drag to move selected item
                val selectedId = scene.selectedId
                if (selectedId != null && drag.surfacePoint != null) {
                    val point = drag.surfacePoint!!
                    viewModel.moveItem(selectedId, point)
                }
            }
        )
    }
    
    // Dialogs
    if (showSaveDialog) {
        SaveLayoutDialog(
            onDismiss = { showSaveDialog = false },
            onSave = { name ->
                viewModel.saveLayout(name)
                showSaveDialog = false
            }
        )
    }
    
    if (showOpenDialog) {
        OpenLayoutDialog(
            layouts = layouts,
            onDismiss = { showOpenDialog = false },
            onOpen = { fileName ->
                viewModel.openLayout(fileName)
                showOpenDialog = false
            },
            onDelete = { fileName -> viewModel.deleteLayout(fileName) }
        )
    }
}

/**
 * Catalog panel for XR.
 */
@Composable
private fun CatalogPanel(
    selectedCatalogId: String?,
    onSelect: (String) -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp)
    ) {
        PanelTitle(
            title = "Furniture Catalog",
            subtitle = "Tap to select, then tap floor to place"
        )
        
        Spacer(Modifier.height(16.dp))
        
        // Catalog grid
        CatalogTray(
            selectedCatalogId = selectedCatalogId,
            onSelect = onSelect,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Inspector panel for XR with layouts menu.
 */
@Composable
private fun InspectorLayoutPanel(
    scene: RoomScene,
    overlappingIds: Set<String>,
    layouts: List<LayoutInfo>,
    onRecolour: (String, com.ardemos.core.logic.PartColor) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onResetScale: (String) -> Unit,
    onSave: () -> Unit,
    onOpen: () -> Unit,
    onClearAll: () -> Unit,
    onLoadStarter: (String) -> Unit
) {
    GlassCard(
        modifier = Modifier
            .fillMaxSize()
            .padding(8.dp)
    ) {
        PanelTitle(
            title = "Inspector",
            subtitle = "Edit selected item or load a layout"
        )
        
        Spacer(Modifier.height(16.dp))
        
        // Inspector for selected item
        InspectorPanel(
            scene = scene,
            overlappingIds = overlappingIds,
            onRecolour = onRecolour,
            onDuplicate = onDuplicate,
            onDelete = onDelete,
            onResetScale = onResetScale,
            modifier = Modifier.fillMaxWidth()
        )
        
        Spacer(Modifier.height(16.dp))
        
        Divider(color = Suite.palette.glassBorder)
        
        Spacer(Modifier.height(16.dp))
        
        // Layout actions
        Text(
            "Layouts",
            style = MaterialTheme.typography.titleMedium,
            color = Suite.palette.onGlass
        )
        
        Spacer(Modifier.height(8.dp))
        
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onSave,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Save, null)
                Spacer(Modifier.width(4.dp))
                Text("Save")
            }
            
            Button(
                onClick = onOpen,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.FolderOpen, null)
                Spacer(Modifier.width(4.dp))
                Text("Open")
            }
        }
        
        Spacer(Modifier.height(16.dp))
        
        // Starter layouts
        StarterLayoutsMenu(
            onLoad = onLoadStarter,
            modifier = Modifier.fillMaxWidth()
        )
        
        Spacer(Modifier.height(16.dp))
        
        OutlinedButton(
            onClick = onClearAll,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.DeleteForever, null)
            Spacer(Modifier.width(4.dp))
            Text("Clear All")
        }
    }
}