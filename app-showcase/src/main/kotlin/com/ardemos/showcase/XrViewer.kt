package com.ardemos.showcase

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.ardemos.core.logic.Vec3
import com.ardemos.core.xr.Chip
import com.ardemos.core.xr.DemoMode
import com.ardemos.core.xr.DemoModeState
import com.ardemos.core.xr.DemoStage
import com.ardemos.core.xr.Edge
import com.ardemos.core.xr.EdgeOrbiter
import com.ardemos.core.xr.GlassCard
import com.ardemos.core.xr.GlassIconButton
import com.ardemos.core.xr.GlowButton
import com.ardemos.core.xr.PlacedModel
import com.ardemos.core.xr.SpatialLayout
import com.ardemos.core.xr.StageConfig
import com.ardemos.core.xr.StageState
import com.ardemos.core.xr.Suite
import com.ardemos.core.xr.XrPanelSpec
import com.ardemos.spotlight.logic.Pricing
import com.ardemos.spotlight.logic.SizeMode
import com.ardemos.spotlight.logic.faceHotspotYaw

/**
 * Android XR / XREAL Aura presentation: the product sits on the glowing pad (pinch-drag it onto
 * your table), the configurator is a spatial panel beside it, and the colour swatches orbit the
 * panel. Pinching a part opens its hotspot.
 */
@Composable
internal fun XrViewer(
    viewModel: SpotlightViewModel,
    uiState: SpotlightUiState,
    modeState: DemoModeState,
    stageState: StageState,
    placedModels: List<PlacedModel>,
    config: StageConfig,
    onBack: () -> Unit,
    onShowBag: () -> Unit,
) {
    val product = uiState.selectedProduct
    val p = Suite.palette
    val selectHotspot: (String) -> Unit = { id ->
        viewModel.turnTo(faceHotspotYaw(product, id, Vec3(0f, 0.3f, 1f), Vec3(0f, 0f, 0f)))
        viewModel.selectHotspot(id)
    }
    val panel: @Composable () -> Unit = {
        Box {
            GlassCard(Modifier.fillMaxWidth(), corner = 28.dp, padding = 22.dp) {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GlassIconButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", onClick = onBack)
                        Column(Modifier.weight(1f)) {
                            Text(product.name, style = MaterialTheme.typography.headlineSmall, color = p.onGlass)
                            Text(product.tagline, style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted)
                        }
                        GlassIconButton(Icons.Rounded.PhoneAndroid, "Phone view", onClick = { modeState.select(DemoMode.PREVIEW) })
                    }
                    Text(uiState.formattedPrice, style = MaterialTheme.typography.displaySmall, color = p.accent)

                    if (product.options.isNotEmpty()) {
                        Text("Options", style = MaterialTheme.typography.labelLarge, color = p.onGlassMuted)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (o in product.options) Chip(
                                "${o.name} +${Pricing.formatPrice(o.price)}",
                                onClick = { viewModel.toggleOption(o.id) },
                                selected = o.id in uiState.selectedOptions,
                            )
                        }
                    }

                    Text("Explode", style = MaterialTheme.typography.labelLarge, color = p.onGlassMuted)
                    Slider(value = uiState.explodeT, onValueChange = viewModel::setExplode)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("True size", onClick = { viewModel.setSizeMode(SizeMode.TRUE_SIZE) }, selected = uiState.sizeMode == SizeMode.TRUE_SIZE)
                        Chip("Inspect 3x", onClick = { viewModel.setSizeMode(SizeMode.INSPECT) }, selected = uiState.sizeMode == SizeMode.INSPECT)
                    }

                    Text("Highlights — or pinch a part", style = MaterialTheme.typography.labelLarge, color = p.onGlassMuted)
                    for ((i, h) in product.hotspots.withIndex()) {
                        val selected = uiState.selectedHotspotId == h.id
                        Column(
                            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                                .background(if (selected) p.accent.copy(alpha = 0.18f) else Color.Transparent)
                                .clickable { if (selected) viewModel.selectHotspot(null) else selectHotspot(h.id) }
                                .padding(10.dp),
                        ) {
                            Text("${i + 1}. ${h.title}", style = MaterialTheme.typography.titleMedium, color = p.onGlass)
                            if (selected) Text(h.description, style = MaterialTheme.typography.bodyMedium, color = p.onGlassMuted)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        GlowButton("Add to bag", onClick = viewModel::addToBag)
                        Chip("Bag (${uiState.bag.lines.sumOf { it.quantity }})", onClick = onShowBag)
                    }
                }
            }
            EdgeOrbiter(Edge.Bottom) {
                Row(
                    Modifier.clip(CircleShape).background(p.glass).border(1.dp, p.glassBorder, CircleShape).padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (v in product.variants) {
                        val c = v.partColors.values.firstOrNull()?.let { Color(it.argb) } ?: p.accent
                        val sel = v.id == uiState.selectedVariantId
                        Box(
                            Modifier.size(if (sel) 44.dp else 36.dp).clip(CircleShape).background(c)
                                .border(3.dp, if (sel) p.accent else Color.White, CircleShape)
                                .clickable { viewModel.selectVariant(v.id) },
                        )
                    }
                }
            }
        }
    }
    SpatialLayout(listOf(XrPanelSpec("configurator", width = 560.dp, height = 760.dp, x = 560.dp, content = panel))) {
        DemoStage(
            DemoMode.XR, placedModels, state = stageState,
            config = config.copy(xrPadRadius = 0.2f, xrAnchorToFloors = false),
            onPick = { pick -> product.hotspots.firstOrNull { it.partId == pick.partId }?.let { selectHotspot(it.id) } },
        )
    }
}
