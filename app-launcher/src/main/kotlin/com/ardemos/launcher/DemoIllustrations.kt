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

    /** Kitewake: a folded paper swift banking over three sky ribbons, streamer trailing. */
    @Composable
    fun foldedWing(accent: Color, modifier: Modifier = Modifier) {
        Canvas(modifier) {
            val w = size.width
            val h = size.height
            // Three ribbons curving away.
            for (lane in -1..1) {
                val ribbon = Path().apply {
                    moveTo(w * 0.05f, h * (0.86f + lane * 0.04f))
                    cubicTo(w * 0.35f, h * (0.70f + lane * 0.04f), w * 0.65f, h * (0.95f + lane * 0.04f), w * 0.95f, h * (0.78f + lane * 0.04f))
                }
                drawPath(ribbon, Color(0xFFFFF3D6).copy(alpha = 0.85f), style = Stroke(width = h * 0.03f))
                drawPath(ribbon, Color(0xFF46F6FF), style = Stroke(width = 1.5f))
            }
            val cx = w * 0.5f
            val cy = h * 0.42f
            val s = h * 0.32f
            // Wings with gold leading edges.
            val left = Path().apply { moveTo(cx, cy); lineTo(cx - s * 1.5f, cy - s * 0.55f); lineTo(cx - s * 0.35f, cy + s * 0.3f); close() }
            val right = Path().apply { moveTo(cx, cy); lineTo(cx + s * 1.5f, cy - s * 0.75f); lineTo(cx + s * 0.35f, cy + s * 0.3f); close() }
            drawPath(left, Color(0xFFC6ACFF))
            drawPath(right, Color(0xFFBFE8FF))
            drawLine(accent, Offset(cx, cy), Offset(cx - s * 1.5f, cy - s * 0.55f), strokeWidth = 4f)
            drawLine(accent, Offset(cx, cy), Offset(cx + s * 1.5f, cy - s * 0.75f), strokeWidth = 4f)
            // Faceted body, beak and skates.
            val body = Path().apply { moveTo(cx - s * 0.22f, cy - s * 0.1f); lineTo(cx + s * 0.22f, cy - s * 0.1f); lineTo(cx + s * 0.14f, cy + s * 0.55f); lineTo(cx - s * 0.14f, cy + s * 0.55f); close() }
            drawPath(body, Color(0xFFFFF3D6))
            drawPath(Path().apply { moveTo(cx - s * 0.07f, cy - s * 0.1f); lineTo(cx + s * 0.07f, cy - s * 0.1f); lineTo(cx, cy - s * 0.38f); close() }, accent)
            drawLine(Color(0xFF46F6FF), Offset(cx - s * 0.2f, cy + s * 0.62f), Offset(cx + s * 0.2f, cy + s * 0.62f), strokeWidth = 4f)
            // Forked streamer.
            drawLine(Color(0xFFFF6579), Offset(cx - s * 0.05f, cy + s * 0.5f), Offset(cx - s * 0.6f, cy + s * 1.05f), strokeWidth = 5f)
            drawLine(accent, Offset(cx + s * 0.05f, cy + s * 0.5f), Offset(cx + s * 0.35f, cy + s * 1.0f), strokeWidth = 4f)
        }
    }
}
