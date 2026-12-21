package com.ardemos.launcher

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/**
 * Canvas-drawn illustrations for each demo card.
 */
object DemoIllustrations {
    
    @Composable
    fun stackedTower(accent: Color, modifier: Modifier = Modifier) {
        Canvas(modifier) {
            val blockWidth = size.width * 0.12f
            val blockHeight = size.height * 0.18f
            val centerX = size.width / 2f
            
            // Draw 4 stacked blocks with slight offsets to suggest wobble
            for (i in 0 until 4) {
                val y = size.height - (i + 1) * blockHeight - size.height * 0.08f
                val xOffset = if (i % 2 == 0) blockWidth * 0.15f else -blockWidth * 0.1f
                drawRoundRect(
                    color = accent.copy(alpha = 0.9f - i * 0.15f),
                    topLeft = Offset(centerX - blockWidth / 2f + xOffset, y),
                    size = Size(blockWidth, blockHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f)
                )
                // Highlight edge
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.3f),
                    topLeft = Offset(centerX - blockWidth / 2f + xOffset, y),
                    size = Size(blockWidth, blockHeight * 0.15f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(4f, 4f),
                    style = Stroke(width = 1.5f)
                )
            }
        }
    }
    
    @Composable
    fun sofaTopDown(accent: Color, modifier: Modifier = Modifier) {
        Canvas(modifier) {
            val sofaWidth = size.width * 0.6f
            val sofaHeight = size.height * 0.35f
            val centerX = size.width / 2f
            val centerY = size.height * 0.55f
            
            // Main seat
            drawRoundRect(
                color = accent.copy(alpha = 0.7f),
                topLeft = Offset(centerX - sofaWidth / 2f, centerY - sofaHeight / 2f),
                size = Size(sofaWidth, sofaHeight),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f, 12f)
            )
            // Backrest
            drawRoundRect(
                color = accent.copy(alpha = 0.85f),
                topLeft = Offset(centerX - sofaWidth / 2f, centerY - sofaHeight / 2f - sofaHeight * 0.25f),
                size = Size(sofaWidth, sofaHeight * 0.25f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(12f)
            )
            // Armrests
            drawRoundRect(
                color = accent.copy(alpha = 0.8f),
                topLeft = Offset(centerX - sofaWidth / 2f - sofaWidth * 0.12f, centerY - sofaHeight * 0.3f),
                size = Size(sofaWidth * 0.12f, sofaHeight * 0.8f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
            )
            drawRoundRect(
                color = accent.copy(alpha = 0.8f),
                topLeft = Offset(centerX + sofaWidth / 2f, centerY - sofaHeight * 0.3f),
                size = Size(sofaWidth * 0.12f, sofaHeight * 0.8f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
            )
        }
    }
    
    @Composable
    fun spotlightCone(accent: Color, modifier: Modifier = Modifier) {
        Canvas(modifier) {
            val centerX = size.width / 2f
            val centerY = size.height * 0.3f
            val coneWidth = size.width * 0.5f
            val coneHeight = size.height * 0.6f
            
            // Light cone
            val path = Path().apply {
                moveTo(centerX, centerY)
                lineTo(centerX - coneWidth / 2f, centerY + coneHeight)
                lineTo(centerX + coneWidth / 2f, centerY + coneHeight)
                close()
            }
            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.6f),
                        accent.copy(alpha = 0.1f)
                    )
                )
            )
            
            // Product sphere at the bottom
            val sphereRadius = size.width * 0.08f
            drawCircle(
                color = accent.copy(alpha = 0.9f),
                radius = sphereRadius,
                center = Offset(centerX, centerY + coneHeight - sphereRadius)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.4f),
                radius = sphereRadius * 0.9f,
                center = Offset(centerX - sphereRadius * 0.2f, centerY + coneHeight - sphereRadius * 1.2f)
            )
        }
    }
    
    @Composable
    fun curvedPanels(accent: Color, modifier: Modifier = Modifier) {
        Canvas(modifier) {
            val centerX = size.width / 2f
            val centerY = size.height / 2f
            val radius = size.width * 0.35f
            
            // Draw 3 curved panels in an arc
            for (i in 0 until 3) {
                val angle = (-30f + i * 30f) * Math.PI / 180.0
                val panelWidth = size.width * 0.2f
                val panelHeight = size.height * 0.4f
                val offsetX = (radius * Math.cos(angle)).toFloat()
                val offsetY = (radius * Math.sin(angle)).toFloat()
                
                drawRoundRect(
                    color = accent.copy(alpha = 0.7f - i * 0.1f),
                    topLeft = Offset(centerX + offsetX - panelWidth / 2f, centerY + offsetY - panelHeight / 2f),
                    size = Size(panelWidth, panelHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                )
                
                // Inner glow
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.2f),
                    topLeft = Offset(centerX + offsetX - panelWidth / 2f + 3f, centerY + offsetY - panelHeight / 2f + 3f),
                    size = Size(panelWidth - 6f, panelHeight - 6f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                    style = Stroke(width = 1.5f)
                )
            }
        }
    }
}