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
import com.ardemos.core.logic.Quats
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.Redo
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
            ),
            XrPanelSpec(
                key = "controls",
                width = 760.dp,
                height = 120.dp,
                x = 0.dp,
                y = (-360).dp,
                z = (-120).dp,
                content = {
                    XrControlsBar(
                        hasSelection = scene.selectedId != null,
                        canUndo = viewModel.canUndo(),
                        canRedo = viewModel.canRedo(),
                        onRotate = { delta ->
                            scene.items.firstOrNull { it.id == scene.selectedId }?.let { viewModel.rotateItem(it.id, it.yawDegrees + delta) }
                        },
                        onScale = { f ->
                            scene.items.firstOrNull { it.id == scene.selectedId }?.let { viewModel.scaleItem(it.id, it.scale * f) }
                        },
                        onDeselect = { viewModel.selectItem(null); viewModel.selectCatalogItem(null) },
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onPhoneView = { modeState.select(DemoMode.PREVIEW) },
                    )
                }
            ),
        )
    ) {
        // DemoStage in XR mode: the room as a dollhouse on the pad (positions AND sizes scaled).
        DemoStage(
            mode = DemoMode.XR,
            models = scene.items.mapNotNull { item ->
                val catalogItem = FurnitureCatalog.getItem(item.catalogId) ?: return@mapNotNull null
                val model = item.mainColor?.let { catalogItem.withColor(it) } ?: catalogItem.model
                PlacedModel(
                    key = item.id,
                    model = model,
                    pose = com.ardemos.core.logic.Pose3(item.position * XR_DOLLHOUSE, Quats.yawDegrees(item.yawDegrees)),
                    scale = item.scale * XR_DOLLHOUSE,
                    highlightedParts = if (item.id == scene.selectedId) model.parts.map { it.id }.toSet() else emptySet(),
                    highlightColor = if (item.id in overlappingIds) 0xFFFF5C7A.toInt() else 0xFF7CF7FF.toInt(),
                )
            },
            modifier = Modifier.fillMaxSize(),
            state = stage,
            config = StageConfig(xrPadRadius = 0.55f, xrAnchorToTables = true, xrAnchorToFloors = true),
            onPick = { pick -> viewModel.selectItem(pick.modelKey) },
            onSurfaceTap = { padPoint ->
                // A pinch on the pad places the armed catalog item, or moves the selected item there.
                val roomPoint = padPoint / XR_DOLLHOUSE
                val catalogId = selectedCatalogId
                val selected = scene.selectedId
                when {
                    catalogId != null -> viewModel.placeItem(catalogId, roomPoint)
                    selected != null -> viewModel.moveItem(selected, roomPoint)
                }
            },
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
private const val XR_DOLLHOUSE = 0.12f

/** Bottom control strip on XR: rotate, scale, deselect, undo/redo, and back to the flat view. */
@Composable
private fun XrControlsBar(
    hasSelection: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    onRotate: (Float) -> Unit,
    onScale: (Float) -> Unit,
    onDeselect: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onPhoneView: () -> Unit,
) {
    GlassCard(Modifier.fillMaxSize(), corner = 40.dp, padding = 14.dp) {
        Row(
            Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlassIconButton(Icons.Rounded.RotateLeft, "Rotate left", onClick = { onRotate(-15f) }, enabled = hasSelection)
            GlassIconButton(Icons.Rounded.RotateRight, "Rotate right", onClick = { onRotate(15f) }, enabled = hasSelection)
            GlassIconButton(Icons.Rounded.ZoomOut, "Smaller", onClick = { onScale(0.9f) }, enabled = hasSelection)
            GlassIconButton(Icons.Rounded.ZoomIn, "Bigger", onClick = { onScale(1.1f) }, enabled = hasSelection)
            GlassIconButton(Icons.Rounded.Close, "Deselect", onClick = onDeselect)
            GlassIconButton(Icons.AutoMirrored.Rounded.Undo, "Undo", onClick = onUndo, enabled = canUndo)
            GlassIconButton(Icons.AutoMirrored.Rounded.Redo, "Redo", onClick = onRedo, enabled = canRedo)
            Chip("Flat view", onClick = onPhoneView, icon = Icons.Rounded.PhoneAndroid)
        }
    }
}
