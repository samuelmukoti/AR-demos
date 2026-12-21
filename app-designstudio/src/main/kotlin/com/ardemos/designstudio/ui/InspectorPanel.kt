package com.ardemos.designstudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ardemos.core.logic.PartColor
import com.ardemos.core.xr.*
import com.ardemos.roomcraft.logic.FurnitureCatalog
import com.ardemos.roomcraft.logic.PlacedItem
import com.ardemos.roomcraft.logic.RoomScene
import kotlin.math.roundToInt

/**
 * Inspector panel shown when an item is selected.
 */
@Composable
fun InspectorPanel(
    scene: RoomScene,
    overlappingIds: Set<String>,
    onRecolour: (String, PartColor) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onResetScale: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val selectedItem = scene.selectedId?.let { id -> scene.items.find { it.id == id } }
    
    if (selectedItem == null) {
        // No selection - show hint
        GlassCard(modifier = modifier) {
            Text(
                "Select an item to edit",
                style = MaterialTheme.typography.bodyMedium,
                color = Suite.palette.onGlassMuted
            )
        }
        return
    }
    
    val catalogItem = FurnitureCatalog.getItem(selectedItem.catalogId)
    val isOverlapping = selectedItem.id in overlappingIds
    
    GlassCard(modifier = modifier) {
        // Header with item name and overlap badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = catalogItem?.name ?: selectedItem.catalogId,
                style = MaterialTheme.typography.titleLarge,
                color = Suite.palette.onGlass
            )
            
            if (isOverlapping) {
                Badge(
                    text = "Overlapping",
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        
        Spacer(Modifier.height(12.dp))
        
        // Color swatches
        if (catalogItem != null) {
            Text(
                "Color",
                style = MaterialTheme.typography.labelLarge,
                color = Suite.palette.onGlassMuted
            )
            Spacer(Modifier.height(8.dp))
            
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (swatch in catalogItem.colorSwatches) {
                    ColorSwatch(
                        color = swatch,
                        isSelected = selectedItem.mainColor?.argb == swatch.argb,
                        onClick = { onRecolour(selectedItem.id, swatch) }
                    )
                }
            }
            
            Spacer(Modifier.height(16.dp))
        }
        
        // Scale info
        Text(
            "Scale: ${"%.1f".format(selectedItem.scale)}x",
            style = MaterialTheme.typography.bodyMedium,
            color = Suite.palette.onGlass
        )
        
        Spacer(Modifier.height(16.dp))
        
        // Action buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlassIconButton(
                icon = Icons.Rounded.ContentCopy,
                contentDescription = "Duplicate",
                onClick = { onDuplicate(selectedItem.id) },
                modifier = Modifier.weight(1f)
            )
            
            GlassIconButton(
                icon = Icons.Rounded.Delete,
                contentDescription = "Delete",
                onClick = { onDelete(selectedItem.id) },
                modifier = Modifier.weight(1f)
            )
            
            GlassIconButton(
                icon = Icons.Rounded.Undo,
                contentDescription = "Reset scale",
                onClick = { onResetScale(selectedItem.id) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Single color swatch button.
 */
@Composable
private fun ColorSwatch(
    color: PartColor,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchColor = try {
        val argb = color.argb
        Color((argb ushr 16) and 0xFF, (argb ushr 8) and 0xFF, argb and 0xFF)
    } catch (e: Exception) {
        Color.Gray
    }
    
    val borderColor = if (isSelected) Suite.palette.accent else Suite.palette.glassBorder
    
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(swatchColor)
            .border(
                width = if (isSelected) 3.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(onClick = onClick)
    )
}