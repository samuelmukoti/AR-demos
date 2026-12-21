package com.ardemos.designstudio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.logic.Primitive
import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.bounds
import com.ardemos.roomcraft.logic.FurnitureCatalog
import com.ardemos.roomcraft.logic.FurnitureItem
import kotlin.math.cos
import kotlin.math.sin

/**
 * Catalog tray showing all 8 furniture items with canvas-drawn thumbnails.
 */
@Composable
fun CatalogTray(
    selectedCatalogId: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val items = FurnitureCatalog.items
    
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
    ) {
        items(items) { item ->
            CatalogCard(
                item = item,
                isSelected = item.model.id == selectedCatalogId,
                onClick = { onSelect(item.model.id) }
            )
        }
    }
}

/**
 * Individual catalog item card with thumbnail.
 */
@Composable
private fun CatalogCard(
    item: FurnitureItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accentColor = MaterialTheme.colorScheme.primary
    val borderColor = if (isSelected) accentColor else Color.Transparent
    
    Column(
        modifier = modifier
            .width(120.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Thumbnail
        FurnitureThumbnail(
            item = item,
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
        )
        
        Spacer(Modifier.height(8.dp))
        
        // Name
        Text(
            text = item.name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
        
        Spacer(Modifier.height(2.dp))
        
        // Footprint
        val footprint = item.footprint
        Text(
            text = "${footprint.x.toInt()} x ${footprint.z.toInt()} cm",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Draws a top-down silhouette of the furniture item using Canvas.
 */
@Composable
private fun FurnitureThumbnail(
    item: FurnitureItem,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val bounds = item.model.bounds()
        val width = bounds.max.x - bounds.min.x
        val depth = bounds.max.z - bounds.min.z
        
        // Scale to fit the canvas with padding
        val padding = 12.dp.toPx()
        val availableWidth = size.width - 2 * padding
        val availableDepth = size.height - 2 * padding
        
        val scaleX = availableWidth / width.coerceAtLeast(1f)
        val scaleZ = availableDepth / depth.coerceAtLeast(1f)
        val scale = minOf(scaleX, scaleZ)
        
        val centerX = size.width / 2
        val centerZ = size.height / 2
        
        // Draw each part as a rectangle in top-down view
        for (part in item.model.parts) {
            val pose = part.localPose
            val partWidth = part.size.x
            val partDepth = part.size.z
            
            // Calculate centered position
            val localX = pose.translation.x
            val localZ = pose.translation.z
            
            // Transform to canvas coordinates
            val canvasX = centerX + localX * scale
            val canvasZ = centerZ + localZ * scale
            
            val rectWidth = partWidth * scale
            val rectDepth = partDepth * scale
            
            // Get part color
            val partColor = Color(part.color.argb)
            
            // Draw rotated rectangle
            val path = Path()
            val halfW = rectWidth / 2f
            val halfD = rectDepth / 2f
            
            // Rotate by yaw (simplified - just draw axis-aligned for now)
            path.moveTo(canvasX - halfW, canvasZ - halfD)
            path.lineTo(canvasX + halfW, canvasZ - halfD)
            path.lineTo(canvasX + halfW, canvasZ + halfD)
            path.lineTo(canvasX - halfW, canvasZ + halfD)
            path.close()
            
            drawPath(
                path = path,
                color = partColor.copy(alpha = 0.8f)
            )
        }
    }
}