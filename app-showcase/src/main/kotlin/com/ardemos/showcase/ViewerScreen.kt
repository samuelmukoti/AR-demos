package com.ardemos.showcase

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ardemos.core.logic.*
import com.ardemos.core.xr.*
import com.ardemos.spotlight.logic.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    viewModel: SpotlightViewModel,
    onBack: () -> Unit,
    onShowBag: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val modeState = rememberDemoModeState(preferPreview = true)
    val stageState = rememberStageState()
    val accent = Color(0xFFFF6FB5)
    
    val product = uiState.selectedProduct
    val variant = product.variants.find { it.id == uiState.selectedVariantId } ?: product.variants.first()
    val scale = getSizeScale(uiState.sizeMode)
    
    val modelWithVariant = product.model.copy(
        parts = product.model.parts.map { part ->
            val variantColor = variant.partColors[part.id]
            if (variantColor != null) {
                part.copy(color = variantColor)
            } else part
        }
    )
    
    val explodedPoses = explode(product, uiState.explodeT)
    val animatedModel = modelWithVariant.copy(
        parts = modelWithVariant.parts.map { part ->
            val pose = explodedPoses[part.id] ?: part.localPose
            part.copy(localPose = pose)
        }
    )
    
    val placedModels = listOf(
        PlacedModel(
            key = "product",
            model = animatedModel,
            pose = Pose3(translation = Vec3(0f, 0f, 0f), rotation = Quats.yawDegrees(uiState.currentYaw)),
            scale = scale
        )
    )
    
    val config = StageConfig(
        previewTarget = Vec3(0f, 0.15f, 0f),
        previewDistance = if (uiState.sizeMode == SizeMode.INSPECT) 0.8f else 1.1f,
        groundRadius = 0.5f,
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
                modifier = Modifier
                    .fillMaxSize()
                    .safeDrawingPadding()
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp)
                ) {
                    GlassIconButton(
                        Icons.AutoMirrored.Rounded.ArrowBack,
                        "Back",
                        onClick = onBack
                    )
                }
                
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                ) {
                    ModeSwitcher(modeState)
                }
                
                CoachMark(
                    coachLine(stageState.status, modeState.mode),
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 120.dp)
                )
                
                HotspotOverlay(
                    product = product,
                    uiState = uiState,
                    stageState = stageState,
                    viewModel = viewModel,
                    scale = scale,
                    currentYaw = uiState.currentYaw
                )
                
                if (uiState.explodeT > 0.1f) {
                    PartLabelsOverlay(
                        product = product,
                        explodeT = uiState.explodeT,
                        stageState = stageState,
                        scale = scale
                    )
                }
            }
        }
        
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            BottomSheet(
                viewModel = viewModel,
                uiState = uiState,
                onShowBag = onShowBag,
                accent = accent
            )
        }
    }
}

@Composable
fun HotspotOverlay(
    product: Product,
    uiState: SpotlightUiState,
    stageState: StageState,
    viewModel: SpotlightViewModel,
    scale: Float,
    currentYaw: Float
) {
    stageState.frame
    
    for (hotspot in product.hotspots) {
        val part = product.model.parts.find { it.id == hotspot.partId } ?: continue
        val partBounds = part.localBounds()
        val localCenter = (partBounds.min + partBounds.max) * 0.5f
        val scaledCenter = localCenter * scale
        
        val stagePoint = Vec3(
            scaledCenter.x,
            scaledCenter.y,
            scaledCenter.z
        )
        
        val screenPos = stageState.projector.project(stagePoint)
        
        if (screenPos != null) {
            val isSelected = uiState.selectedHotspotId == hotspot.id
            
            Box(
                modifier = Modifier
                    .offset(screenPos.x.dp - 14.dp, screenPos.y.dp - 14.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) 
                            Brush.radialGradient(listOf(Suite.palette.accent, Suite.palette.accent2))
                        else 
                            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.6f)))
                    )
                    .border(2.dp, if (isSelected) Suite.palette.accent else Color.White, CircleShape)
                    .clickable {
                        viewModel.selectHotspot(if (isSelected) null else hotspot.id)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = (product.hotspots.indexOf(hotspot) + 1).toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isSelected) Color(0xFF0B0F17) else Color(0xFF0B0F17)
                )
            }
            
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .offset(screenPos.x.dp + 20.dp, screenPos.y.dp - 40.dp)
                        .width(220.dp)
                ) {
                    GlassCard(corner = 16.dp, padding = 12.dp) {
                        Text(
                            hotspot.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Suite.palette.onGlass
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            hotspot.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = Suite.palette.onGlassMuted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PartLabelsOverlay(
    product: Product,
    explodeT: Float,
    stageState: StageState,
    scale: Float
) {
    stageState.frame
    
    val explodedPoses = explode(product, explodeT)
    
    for (part in product.model.parts) {
        val pose = explodedPoses[part.id] ?: continue
        val partBounds = part.localBounds()
        val center = (partBounds.min + partBounds.max) * 0.5f
        val explodedCenter = pose.translation + (center - part.localPose.translation)
        
        val screenPos = stageState.projector.project(explodedCenter)
        
        if (screenPos != null) {
            Box(
                modifier = Modifier
                    .offset(screenPos.x.dp - 30.dp, screenPos.y.dp - 30.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Suite.palette.glass)
                    .border(1.dp, Suite.palette.accent, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    part.id,
                    style = MaterialTheme.typography.labelSmall,
                    color = Suite.palette.onGlass
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(
    viewModel: SpotlightViewModel,
    uiState: SpotlightUiState,
    onShowBag: () -> Unit,
    accent: Color
) {
    var expanded by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    
    val product = uiState.selectedProduct
    val variant = product.variants.find { it.id == uiState.selectedVariantId } ?: product.variants.first()
    
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        corner = 24.dp
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        product.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = Suite.palette.onGlass
                    )
                    Text(
                        uiState.formattedPrice,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                }
                
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassIconButton(
                        if (uiState.sizeMode == SizeMode.TRUE_SIZE) Icons.Rounded.Height else Icons.Rounded.Search,
                        "Size mode",
                        onClick = {
                            viewModel.setSizeMode(
                                if (uiState.sizeMode == SizeMode.TRUE_SIZE) SizeMode.INSPECT else SizeMode.TRUE_SIZE
                            )
                        }
                    )
                    GlassIconButton(
                        Icons.Rounded.ShoppingBag,
                        "Bag",
                        onClick = onShowBag
                    )
                }
            }
            
            Spacer(Modifier.height(16.dp))
            
            Text(
                "Color: ${variant.name}",
                style = MaterialTheme.typography.labelLarge,
                color = Suite.palette.onGlassMuted
            )
            Spacer(Modifier.height(8.dp))
            
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (v in product.variants) {
                    val isSelected = v.id == uiState.selectedVariantId
                    val color = v.partColors.values.firstOrNull()
                    
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(
                                if (color != null) Color(color.argb) else Color.Gray
                            )
                            .border(
                                3.dp,
                                if (isSelected) accent else Color.Transparent,
                                CircleShape
                            )
                            .clickable { viewModel.selectVariant(v.id) }
                    )
                }
            }
            
            if (product.options.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Options",
                    style = MaterialTheme.typography.labelLarge,
                    color = Suite.palette.onGlassMuted
                )
                Spacer(Modifier.height(8.dp))
                
                for (option in product.options) {
                    val isSelected = option.id in uiState.selectedOptions
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            option.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Suite.palette.onGlass
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "+${Pricing.formatPrice(option.price)}",
                                style = MaterialTheme.typography.labelMedium,
                                color = Suite.palette.onGlassMuted
                            )
                            Spacer(Modifier.width(8.dp))
                            Checkbox(
                                checked = isSelected,
                                onCheckedChange = { viewModel.toggleOption(option.id) },
                                colors = CheckboxDefaults.colors(checkedColor = accent)
                            )
                        }
                    }
                }
            }
            
            Spacer(Modifier.height(16.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Explode",
                    style = MaterialTheme.typography.labelLarge,
                    color = Suite.palette.onGlassMuted
                )
                Slider(
                    value = uiState.explodeT,
                    onValueChange = { viewModel.setExplode(it) },
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = accent,
                        activeTrackColor = accent,
                        inactiveTrackColor = Suite.palette.glassBorder
                    )
                )
            }
            
            Spacer(Modifier.height(12.dp))
            
            GlowButton(
                text = "Add to Bag",
                onClick = {
                    viewModel.addToBag()
                },
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.ShoppingBag
            )
        }
    }
}