package com.ardemos.designstudio.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.Quats
import com.ardemos.core.xr.*
import com.ardemos.roomcraft.logic.FurnitureCatalog
import com.ardemos.roomcraft.logic.Measuring
import com.ardemos.roomcraft.logic.PlacedItem
import com.ardemos.roomcraft.logic.RoomScene
import com.ardemos.designstudio.RoomcraftViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Main phone UI for Roomcraft (AR and Preview modes).
 */
@Composable
fun RoomcraftScreen(
    viewModel: RoomcraftViewModel,
    stage: StageState,
    modeState: DemoModeState
) {
    val scene by viewModel.scene.collectAsState()
    val selectedCatalogId by viewModel.selectedCatalogId.collectAsState()
    val measureMode by viewModel.measureMode.collectAsState()
    val measurePoints by viewModel.measurePoints.collectAsState()
    val snappingEnabled by viewModel.snappingEnabled.collectAsState()
    val overlappingIds by viewModel.overlappingIds.collectAsState()
    val layouts by viewModel.layouts.collectAsState()
    
    var showSaveDialog by remember { mutableStateOf(false) }
    var showOpenDialog by remember { mutableStateOf(false) }
    var showStarterMenu by remember { mutableStateOf(false) }
    
    // Coach line
    val coachText = coachLine(stage.status, modeState.mode)
    
    // Build models for DemoStage
    val models = scene.items.mapNotNull { item ->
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
                pose = com.ardemos.core.logic.Pose3(
                    translation = item.position,
                    rotation = com.ardemos.core.logic.Quats.yawDegrees(item.yawDegrees)
                ),
                scale = item.scale,
                highlightedParts = if (item.id == scene.selectedId) 
                    catalogItem.model.parts.map { it.id }.toSet() 
                else emptySet(),
                pickable = true
            )
        } else null
    }
    
    // Add ghost preview if catalog item is selected
    val ghostModel = selectedCatalogId?.let { catalogId ->
        val catalogItem = FurnitureCatalog.getItem(catalogId)
        if (catalogItem != null) {
            PlacedModel(
                key = "__ghost__",
                model = catalogItem.model,
                pose = com.ardemos.core.logic.Pose3(Vec3(0f, 0f, 0f)), // Will be updated
                scale = 1.0f,
                visible = false, // Hidden until we have a position
                pickable = false
            )
        } else null
    }
    
    // Accumulate twist rotation across events (B4: snapping with accumulated raw yaw)
    var twistAccum by remember { mutableStateOf(0f) }
    var twistBase by remember { mutableStateOf(0f) }
    var isTransforming by remember { mutableStateOf(false) }
    
    DemoStage(
        mode = modeState.mode,
        models = models + listOfNotNull(ghostModel),
        modifier = Modifier.fillMaxSize(),
        state = stage,
        config = StageConfig(
            dragModels = true,
            groundRadius = 2.5f,
            previewDistance = 4.5f,
            previewTarget = Vec3(0f, 0.4f, 0f)
        ),
        onPick = { pick ->
            if (measureMode) {
                // In measure mode, add point
                viewModel.addMeasurePoint(pick.point)
            } else {
                // Select the picked item
                viewModel.selectItem(pick.modelKey)
            }
        },
        onSurfaceTap = { point ->
            if (measureMode) {
                viewModel.addMeasurePoint(point)
            } else if (selectedCatalogId != null) {
                // Place the selected catalog item
                viewModel.placeItem(selectedCatalogId!!, point)
            } else {
                // Deselect
                viewModel.selectItem(null)
            }
        },
        onDrag = { drag ->
            // Drag to move the item under the finger (M2), not the selected item
            when (drag.phase) {
                com.ardemos.core.xr.DragPhase.START -> {
                    // Commit any pending transform gesture first
                    if (isTransforming) {
                        viewModel.commitGesture()
                        isTransforming = false
                    }
                    val pickedId = drag.pick?.modelKey
                    if (pickedId != null && !pickedId.startsWith("__")) {
                        viewModel.selectItem(pickedId)
                        viewModel.beginGesture()
                    }
                }
                com.ardemos.core.xr.DragPhase.MOVE -> {
                    val pickedId = drag.pick?.modelKey
                    val surfacePoint = drag.surfacePoint
                    if (pickedId != null && !pickedId.startsWith("__") && surfacePoint != null) {
                        viewModel.moveItemInGesture(pickedId, surfacePoint)
                    }
                }
                com.ardemos.core.xr.DragPhase.END -> {
                    viewModel.commitGesture()
                }
            }
        },
        onArUnavailable = { modeState.select(com.ardemos.core.xr.DemoMode.PREVIEW) },
        // Twist/pinch edit the selection; with nothing selected they orbit and zoom the Preview camera.
        onTransform = if (scene.selectedId == null) null else { transform ->
            // Two-finger gesture: rotate and scale selected item
            // B4: accumulate raw yaw, snap only on output
            val selectedId = scene.selectedId
            if (selectedId != null) {
                val item = scene.items.find { it.id == selectedId }
                if (item != null) {
                    if (!isTransforming) {
                        // First event of gesture: capture base and begin gesture
                        twistBase = item.yawDegrees
                        twistAccum = 0f
                        isTransforming = true
                        viewModel.beginGesture()
                    }
                    
                    // Accumulate raw rotation delta
                    twistAccum += transform.rotationDegrees
                    
                    // Apply rotation with accumulated yaw (snapping happens in ViewModel)
                    viewModel.rotateItemInGesture(selectedId, twistBase + twistAccum)
                    
                    // Apply scale
                    val newScale = item.scale * transform.zoom
                    viewModel.scaleItemInGesture(selectedId, newScale)
                }
            }
        },
        overlay = {
            // 2D overlay on top of 3D stage
            
            // Top bar
            TopBar(
                itemCount = scene.items.size,
                canUndo = viewModel.canUndo(),
                canRedo = viewModel.canRedo(),
                modeState = modeState,
                onUndo = { viewModel.undo() },
                onRedo = { viewModel.redo() },
                onSave = { showSaveDialog = true },
                onOpen = { showOpenDialog = true },
                onClearAll = { viewModel.clearAll() },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(16.dp)
            )
            
            // Coach mark
            CoachMark(
                text = coachText,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .safeDrawingPadding()
                    .padding(top = 120.dp)
            )
            
            // Dimension tag for selected item
            if (scene.selectedId != null) {
                val selectedItem = scene.items.find { it.id == scene.selectedId }
                if (selectedItem != null) {
                    DimensionTag(
                        item = selectedItem,
                        projector = stage.projector,
                        frame = stage.frame,
                        isOverlapping = selectedItem.id in overlappingIds,
                        modifier = Modifier.align(Alignment.TopStart)
                    )
                }
            }
            
            // Measure line and distance
            if (measureMode && measurePoints.size >= 2) {
                MeasureOverlay(
                    points = measurePoints,
                    projector = stage.projector,
                    frame = stage.frame,
                    modifier = Modifier.align(Alignment.TopStart)
                )
            }
            
            // Catalog tray at bottom
            CatalogTray(
                selectedCatalogId = selectedCatalogId,
                onSelect = { viewModel.selectCatalogItem(it) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(bottom = 16.dp)
            )
            
            // Inspector panel (floating)
            InspectorPanel(
                scene = scene,
                overlappingIds = overlappingIds,
                onRecolour = { id, color -> viewModel.recolourItem(id, color) },
                onDuplicate = { id -> viewModel.duplicateItem(id) },
                onDelete = { id -> viewModel.deleteItem(id) },
                onResetScale = { id -> viewModel.scaleItem(id, 1.0f) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .safeDrawingPadding()
                    .padding(16.dp)
                    .widthIn(max = 360.dp)
            )
            
            // Floating action buttons
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .safeDrawingPadding()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Snapping toggle
                GlassIconButton(
                    icon = if (snappingEnabled) Icons.Rounded.GridOn else Icons.Rounded.GridOff,
                    contentDescription = "Toggle snapping",
                    onClick = { viewModel.toggleSnapping() },
                    active = snappingEnabled
                )
                
                // Measure mode toggle
                GlassIconButton(
                    icon = if (measureMode) Icons.Rounded.Straighten else Icons.Rounded.ArrowOutward,
                    contentDescription = "Toggle measure mode",
                    onClick = { viewModel.toggleMeasureMode() },
                    active = measureMode
                )
                
                // Starter layouts
                GlassIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    contentDescription = "Starter layouts",
                    onClick = { showStarterMenu = true }
                )
                
                // Reset stage
                GlassIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Reset view",
                    onClick = { stage.reset() }
                )
            }
        }
    )
    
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
    
    if (showStarterMenu) {
        AlertDialog(
            onDismissRequest = { showStarterMenu = false },
            title = { Text("Starter Layouts") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (layoutName in com.ardemos.roomcraft.logic.StarterLayouts.all().keys) {
                        Button(
                            onClick = {
                                viewModel.loadStarterLayout(layoutName)
                                showStarterMenu = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(layoutName)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showStarterMenu = false }) {
                    Text("Close")
                }
            }
        )
    }
}

/**
 * Dimension tag pinned to the selected item using stage projector.
 */
@Composable
private fun DimensionTag(
    item: PlacedItem,
    projector: StageProjector,
    frame: Int,
    isOverlapping: Boolean,
    modifier: Modifier = Modifier
) {
    val catalogItem = FurnitureCatalog.getItem(item.catalogId)
    if (catalogItem == null) return
    
    // Project item center to screen
    val screenPos = remember(frame) {
        projector.project(item.position)
    }
    
    if (screenPos != null) {
        val footprint = catalogItem.footprint
        val scaledFootprint = Vec3(footprint.x * item.scale, footprint.y * item.scale, footprint.z * item.scale)
        
        Box(
            modifier = modifier
                .offset { IntOffset(screenPos.x.roundToInt(), screenPos.y.roundToInt() - 80) }
                .clip(RoundedCornerShape(8.dp))
                .background(if (isOverlapping) MaterialTheme.colorScheme.error else Suite.palette.glass)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Column {
                Text(
                    "${scaledFootprint.x.toInt()} x ${scaledFootprint.z.toInt()} cm",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isOverlapping) Color.White else Suite.palette.onGlass,
                    fontWeight = FontWeight.Bold
                )
                if (isOverlapping) {
                    Text(
                        "Overlapping",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White
                    )
                }
            }
        }
    }
}

/**
 * Measure overlay showing distance between two points.
 */
@Composable
private fun MeasureOverlay(
    points: List<Vec3>,
    projector: StageProjector,
    frame: Int,
    modifier: Modifier = Modifier
) {
    if (points.size < 2) return
    
    val p1 = points[0]
    val p2 = points[1]
    
    val screen1 = remember(frame) { projector.project(p1) }
    val screen2 = remember(frame) { projector.project(p2) }
    
    if (screen1 != null && screen2 != null) {
        val distance = Measuring.pointToPointDistance(p1, p2)
        val distanceText = Measuring.formatDistance(distance)
        
        // Midpoint for label
        val midScreen = Offset(
            (screen1.x + screen2.x) / 2,
            (screen1.y + screen2.y) / 2
        )
        
        Box(
            modifier = modifier
                .offset { IntOffset(midScreen.x.roundToInt(), midScreen.y.roundToInt() - 30) }
                .clip(RoundedCornerShape(8.dp))
                .background(Suite.palette.accent)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                distanceText,
                style = MaterialTheme.typography.labelLarge,
                color = Color(0xFF0B0F17),
                fontWeight = FontWeight.Bold
            )
        }
    }
}