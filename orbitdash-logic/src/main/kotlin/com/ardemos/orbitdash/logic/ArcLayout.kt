package com.ardemos.orbitdash.logic

import com.ardemos.core.logic.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.*

/**
 * Panel definition for the spatial dashboard.
 */
@Serializable
data class Panel(
    val id: String,
    val type: PanelType,
    val metric: MetricType? = null,
    val width: Float = 0.6f,
    val height: Float = 0.4f,
    val visible: Boolean = true
)

@Serializable
enum class PanelType {
    OVERVIEW,
    TREND,
    ALERTS,
    ZONES,
    CONTROLS
}

/**
 * Arc layout configuration.
 */
@Serializable
data class ArcLayout(
    val radius: Float = 2.5f,
    val centerX: Float = 0f,
    val centerY: Float = 1.2f,
    val centerZ: Float = 0f,
    val panelsPerRow: Int = 4,
    val rowSpacing: Float = 0.5f,
    val panels: List<Panel>
) {
    companion object {
        fun default(): ArcLayout {
            return ArcLayout(
                panels = listOf(
                    Panel("overview", PanelType.OVERVIEW),
                    Panel("trend", PanelType.TREND, MetricType.ENERGY),
                    Panel("alerts", PanelType.ALERTS),
                    Panel("zones", PanelType.ZONES),
                    Panel("controls", PanelType.CONTROLS)
                )
            )
        }
    }
}

/**
 * Panel pose in world space.
 */
data class PanelPose(
    val panelId: String,
    val pose: Pose3,
    val row: Int,
    val positionInRow: Int
)

/**
 * Arc layout engine that computes panel positions in a semicircle.
 */
class ArcLayoutEngine {
    private val json = Json { prettyPrint = true }
    
    /**
     * Calculate poses for all panels in the layout.
     * Panels are arranged in an arc facing the center, wrapping to a second row if needed.
     */
    fun calculateLayout(layout: ArcLayout): List<PanelPose> {
        val visiblePanels = layout.panels.filter { it.visible }
        if (visiblePanels.isEmpty()) return emptyList()
        
        val poses = mutableListOf<PanelPose>()
        val center = Vec3(layout.centerX, layout.centerY, layout.centerZ)
        
        // Split panels into rows
        val rows = visiblePanels.chunked(layout.panelsPerRow)
        
        for ((rowIdx, row) in rows.withIndex()) {
            val rowRadius = layout.radius + rowIdx * layout.rowSpacing
            // Offset Y by row to wrap properly (m13 fix)
            val rowY = layout.centerY - (rowIdx * 0.5f) // Offset each row down
            
            // Calculate angular span for this row
            val totalAngle = minOf(180f, row.size * 30f) // Cap at 180 degrees
            val angleStep = if (row.size > 1) totalAngle / (row.size - 1) else 0f
            val startAngle = -totalAngle / 2f
            
            for ((panelIdx, panel) in row.withIndex()) {
                val angle = startAngle + panelIdx * angleStep
                val angleRad = Math.toRadians(angle.toDouble()).toFloat()
                
                // Calculate position on arc (facing center)
                val x = layout.centerX + rowRadius * sin(angleRad)
                val z = layout.centerZ - rowRadius * cos(angleRad)
                val y = rowY
                
                val position = Vec3(x, y, z)
                
                // Calculate rotation to face center
                val direction = (center - position).normalize()
                val yaw = atan2(direction.x, direction.z)
                val rotation = Quats.yaw(yaw)
                
                val pose = Pose3(position, rotation)
                
                poses.add(PanelPose(
                    panelId = panel.id,
                    pose = pose,
                    row = rowIdx,
                    positionInRow = panelIdx
                ))
            }
        }
        
        return poses
    }
    
    /**
     * Check if two panel rectangles overlap (in 2D projection).
     * Simplified: checks if panel centers are too close.
     */
    fun doPanelsOverlap(pose1: PanelPose, pose2: PanelPose, panel1: Panel, panel2: Panel): Boolean {
        val dist = pose1.pose.translation.distanceTo(pose2.pose.translation)
        val minDist = (panel1.width + panel2.width) * 0.5f
        return dist < minDist
    }
    
    /**
     * Serialize layout to JSON.
     */
    fun serialize(layout: ArcLayout): String {
        return json.encodeToString(ArcLayout.serializer(), layout)
    }
    
    /**
     * Deserialize layout from JSON.
     */
    fun deserialize(jsonString: String): ArcLayout {
        return json.decodeFromString(ArcLayout.serializer(), jsonString)
    }
}