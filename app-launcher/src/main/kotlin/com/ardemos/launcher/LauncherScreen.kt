package com.ardemos.launcher

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.xr.*

@Composable
fun LauncherScreen() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val capabilities = remember { DeviceChecker.check(context) }
    
    SuiteTheme(accent = Color(0xFFB18CFF)) {
        if (isSpatial()) {
            // XR: one wide spatial panel
            SpatialLayout(
                panels = listOf(
                    XrPanelSpec(
                        key = "hub",
                        width = 720.dp,
                        height = 640.dp,
                        content = { HubContent(capabilities) }
                    )
                )
            )
        } else {
            // Phone/tablet: full screen
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF0B0F17),
                                Color(0xFF1A1F2E)
                            )
                        )
                    )
            ) {
                HubContent(capabilities)
            }
        }
    }
}

@Composable
private fun HubContent(capabilities: DeviceCapabilities) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Hero header
        HeroHeader()
        
        // Demo cards
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.weight(1f)
        ) {
            items(DemoRegistry.all) { demo ->
                DemoCard(demo, capabilities)
            }
        }
        
        // Device capabilities panel
        DeviceCapabilitiesPanel(capabilities)
    }
}

@Composable
private fun HeroHeader() {
    val infiniteTransition = rememberInfiniteTransition(label = "hero")
    val gradientOffset by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(3000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "gradient"
    )
    
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "AR Demos",
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.Black,
            color = Suite.palette.onGlass,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Android XR · ARCore · XREAL Aura",
            style = MaterialTheme.typography.bodyLarge,
            color = Suite.palette.onGlassMuted,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DemoCard(demo: DemoEntry, capabilities: DeviceCapabilities) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var installed by remember { mutableStateOf(DemoLauncher.isInstalled(context, demo.packageName)) }
    // Re-check whenever the Hub comes back to the foreground (e.g. after installing a demo).
    androidx.lifecycle.compose.LifecycleResumeEffect(demo.packageName) {
        installed = DemoLauncher.isInstalled(context, demo.packageName)
        onPauseOrDispose { }
    }
    
    val visibleAnim = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        visibleAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(600, easing = FastOutSlowInEasing)
        )
    }
    
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(visibleAnim.value),
        padding = 0.dp
    ) {
        Column {
            // Accent gradient header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                demo.accent.copy(alpha = 0.3f),
                                demo.accent.copy(alpha = 0.1f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                // Demo-specific illustration
                when (demo.name) {
                    "Wobblestack" -> DemoIllustrations.stackedTower(demo.accent, Modifier.fillMaxSize(0.8f))
                    "Roomcraft" -> DemoIllustrations.sofaTopDown(demo.accent, Modifier.fillMaxSize(0.8f))
                    "Spotlight" -> DemoIllustrations.spotlightCone(demo.accent, Modifier.fillMaxSize(0.8f))
                    "Orbit Dash" -> DemoIllustrations.curvedPanels(demo.accent, Modifier.fillMaxSize(0.8f))
                    "Kitewake" -> DemoIllustrations.foldedWing(demo.accent, Modifier.fillMaxSize(0.8f))
                }
            }
            
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Title and badges
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = demo.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Suite.palette.onGlass
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        demo.badges.forEach { badge ->
                            Badge(
                                text = badge,
                                color = demo.accent,
                                filled = false
                            )
                        }
                    }
                }
                
                // Pitch
                Text(
                    text = demo.pitch,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Suite.palette.onGlassMuted
                )
                
                // Chips
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    demo.chips.forEach { chip ->
                        Chip(
                            text = chip,
                            onClick = { },
                            selected = false
                        )
                    }
                }
                
                Spacer(Modifier.height(4.dp))
                
                // Launch button or "Not installed" message
                if (installed) {
                    GlowButton(
                        text = "Open",
                        onClick = { DemoLauncher.launch(context, demo.packageName) },
                        icon = Icons.Rounded.Launch,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Not installed — get it from the GitHub release",
                            style = MaterialTheme.typography.bodySmall,
                            color = Suite.palette.onGlassMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        GlowButton(
                            text = "Get it",
                            onClick = { DemoLauncher.openReleasePage(context) },
                            icon = Icons.Rounded.Download,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceCapabilitiesPanel(capabilities: DeviceCapabilities) {
    GlassCard {
        PanelTitle(title = "This Device")
        Spacer(Modifier.height(12.dp))
        
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CapabilityRow(
                icon = Icons.Rounded.ViewInAr,
                label = "Android XR Spatial",
                supported = capabilities.hasSpatial
            )
            CapabilityRow(
                icon = Icons.Rounded.Camera,
                label = "ARCore",
                supported = capabilities.hasArCore
            )
            Text(
                text = capabilities.androidVersion,
                style = MaterialTheme.typography.bodyMedium,
                color = Suite.palette.onGlassMuted
            )
        }
    }
}

@Composable
private fun CapabilityRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, supported: Boolean) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (supported) Color(0xFF4CE0A0) else Suite.palette.onGlassMuted,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Suite.palette.onGlass
        )
        if (supported) {
            Badge(
                text = "Supported",
                color = Color(0xFF4CE0A0),
                filled = false
            )
        }
    }
}