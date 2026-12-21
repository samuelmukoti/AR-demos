package com.ardemos.showcase

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ardemos.core.logic.*
import com.ardemos.core.xr.*
import com.ardemos.spotlight.logic.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompareScreen(
    viewModel: SpotlightViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val modeState = rememberDemoModeState(preferPreview = true)
    val stageState = rememberStageState()
    val accent = Color(0xFFFF6FB5)
    
    val product1 = uiState.selectedProduct
    val product2 = uiState.compareProduct
    
    val scale = getSizeScale(uiState.sizeMode)
    val specRows = if (product2 != null) compareProducts(product1, product2) else emptyList()
    
    val variant1 = product1.variants.find { it.id == uiState.selectedVariantId } ?: product1.variants.first()
    val variant2 = product2?.variants?.first()
    
    val model1 = product1.model.copy(
        parts = product1.model.parts.map { part ->
            val variantColor = variant1.partColors[part.id]
            if (variantColor != null) part.copy(color = variantColor) else part
        }
    )
    
    val model2 = if (product2 != null && variant2 != null) {
        product2.model.copy(
            parts = product2.model.parts.map { part ->
                val variantColor = variant2.partColors[part.id]
                if (variantColor != null) part.copy(color = variantColor) else part
            }
        )
    } else null
    
    val explodedPoses1 = explode(product1, uiState.explodeT)
    val animatedModel1 = model1.copy(
        parts = model1.parts.map { part ->
            val pose = explodedPoses1[part.id] ?: part.localPose
            part.copy(localPose = pose)
        }
    )
    
    val placedModels = buildList {
        add(
            PlacedModel(
                key = "product1",
                model = animatedModel1,
                pose = Pose3(
                    translation = Vec3(-0.2f, 0f, 0f),
                    rotation = Quats.yawDegrees(uiState.currentYaw)
                ),
                scale = scale
            )
        )
        
        if (model2 != null) {
            add(
                PlacedModel(
                    key = "product2",
                    model = model2,
                    pose = Pose3(
                        translation = Vec3(0.2f, 0f, 0f),
                        rotation = Quats.yawDegrees(uiState.currentYaw)
                    ),
                    scale = scale
                )
            )
        }
    }
    
    val config = StageConfig(
        previewTarget = Vec3(0f, 0.15f, 0f),
        previewDistance = 1.4f,
        groundRadius = 0.7f,
        groundColor = 0xFF1B2333.toInt(),
        groundRingColor = 0xFF3A4A66.toInt()
    )
    
    Box(modifier = Modifier.fillMaxSize()) {
        DemoStage(
            mode = modeState.mode,
            models = placedModels,
            modifier = Modifier.fillMaxSize(),
            state = stageState,
            config = config,
            onDrag = { drag ->
                if (drag.phase == DragPhase.MOVE && drag.deltaPx != Offset.Zero) {
                    viewModel.drag(drag.deltaPx.x * 0.5f)
                }
            }
        ) {
            Box(
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .safeDrawingPadding()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        GlassIconButton(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            "Back",
                            onClick = onBack
                        )
                        ModeSwitcher(modeState)
                    }
                    
                    if (product2 != null) {
                        Spacer(Modifier.height(16.dp))
                        
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .heightIn(max = 400.dp),
                            colors = CardDefaults.cardColors(containerColor = Suite.palette.glass),
                            shape = MaterialTheme.shapes.large
                        ) {
                            LazyColumn(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            product1.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = Suite.palette.onGlass,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(16.dp))
                                        Text(
                                            product2.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                                
                                items(specRows) { row ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            row.key,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = Suite.palette.onGlassMuted,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(16.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                row.value1 ?: "—",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = Suite.palette.onGlass
                                            )
                                            Text(
                                                row.value2 ?: "—",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = accent
                                            )
                                        }
                                    }
                                    Divider(color = Suite.palette.glassBorder)
                                }
                            }
                        }
                    }
                    
                    Spacer(Modifier.weight(1f))
                    
                    CoachMark(
                        coachLine(stageState.status, modeState.mode),
                        Modifier.padding(bottom = 120.dp)
                    )
                }
            }
        }
    }
}