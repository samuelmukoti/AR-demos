package com.ardemos.showcase

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.ardemos.core.xr.*
import com.ardemos.spotlight.logic.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BagScreen(
    viewModel: SpotlightViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val accent = Color(0xFFFF6FB5)
    var checkoutComplete by remember { mutableStateOf(false) }
    
    Backdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    Icons.AutoMirrored.Rounded.ArrowBack,
                    "Back",
                    onClick = onBack
                )
                Text(
                    "Your Bag",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Suite.palette.onGlass
                )
                Spacer(Modifier.width(46.dp))
            }
            
            if (uiState.bag.lines.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Your bag is empty",
                        style = MaterialTheme.typography.bodyLarge,
                        color = Suite.palette.onGlassMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(uiState.bag.lines) { line ->
                        BagLineCard(
                            line = line,
                            accent = accent,
                            onQuantityChange = { newQty ->
                                viewModel.changeQuantity(line.productId, line.variantId, line.selectedOptions, newQty)
                            }
                        )
                    }
                }
                
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    GlassCard(corner = 20.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Total",
                                style = MaterialTheme.typography.titleMedium,
                                color = Suite.palette.onGlass
                            )
                            Text(
                                Pricing.formatPrice(uiState.bag.total),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = accent
                            )
                        }
                        
                        Spacer(Modifier.height(12.dp))
                        
                        GlowButton(
                            text = "Checkout",
                            onClick = { checkoutComplete = true },
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Check
                        )
                        
                        Spacer(Modifier.height(8.dp))
                        
                        Text(
                            "Demo only - no real payment",
                            style = MaterialTheme.typography.labelSmall,
                            color = Suite.palette.onGlassMuted,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
    
    if (checkoutComplete) {
        AlertDialog(
            onDismissRequest = { checkoutComplete = false },
            title = { Text("Demo Checkout") },
            text = { Text("This is a demo app. No real order was placed.") },
            confirmButton = {
                TextButton(onClick = {
                    checkoutComplete = false
                    onBack()
                }) {
                    Text("OK")
                }
            }
        )
    }
}

@Composable
fun BagLineCard(
    line: BagLine,
    accent: Color,
    onQuantityChange: (Int) -> Unit
) {
    GlassCard(corner = 16.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    line.productName,
                    style = MaterialTheme.typography.titleMedium,
                    color = Suite.palette.onGlass
                )
                // M18: Show variant and options in bag
                val variantName = getProductById(line.productId)?.variants?.find { it.id == line.variantId }?.name
                val optionNames = getProductById(line.productId)?.options
                    ?.filter { it.id in line.selectedOptions }
                    ?.joinToString(" · ") { it.name }
                
                val configText = buildString {
                    if (variantName != null) append(variantName)
                    if (optionNames != null) {
                        if (this.isNotEmpty()) append(" · ")
                        append(optionNames)
                    }
                }
                
                if (configText.isNotEmpty()) {
                    Text(
                        configText,
                        style = MaterialTheme.typography.bodySmall,
                        color = Suite.palette.onGlassMuted
                    )
                }
                
                Text(
                    Pricing.formatPrice(line.unitPrice),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Suite.palette.onGlassMuted
                )
            }
            
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = { onQuantityChange(line.quantity - 1) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.Remove,
                        "Decrease",
                        tint = Suite.palette.onGlass
                    )
                }
                
                Text(
                    line.quantity.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = Suite.palette.onGlass,
                    modifier = Modifier.width(32.dp),
                    textAlign = TextAlign.Center
                )
                
                IconButton(
                    onClick = { onQuantityChange(line.quantity + 1) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        "Increase",
                        tint = Suite.palette.onGlass
                    )
                }
            }
            
            Spacer(Modifier.width(16.dp))
            
            Text(
                Pricing.formatPrice(line.lineTotal),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = accent
            )
        }
    }
}

private fun getProductById(id: String): Product? {
    return ProductCatalog.allProducts().find { it.id == id }
}