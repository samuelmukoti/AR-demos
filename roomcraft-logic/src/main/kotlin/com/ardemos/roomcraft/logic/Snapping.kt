package com.ardemos.roomcraft.logic

import com.ardemos.core.logic.*
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Snapping utilities for grid alignment and rotation quantization.
 * All positions are in metres (stage-local).
 */
object Snapping {
    private const val GRID_SIZE_M = 0.05f
    private const val ROTATION_STEP_DEGREES = 15f
    
    /**
     * Snap a position to the 5cm grid (0.05 m).
     * Returns the snapped position if snapping is enabled, otherwise the original.
     * Y is never snapped (furniture sits on the floor).
     */
    fun snapPosition(position: Vec3, enabled: Boolean): Vec3 {
        if (!enabled) return position
        
        val snappedX = (position.x / GRID_SIZE_M).roundToInt() * GRID_SIZE_M
        val snappedZ = (position.z / GRID_SIZE_M).roundToInt() * GRID_SIZE_M
        
        return Vec3(snappedX, position.y, snappedZ)
    }
    
    /**
     * Snap a yaw angle to 15-degree increments.
     * Returns the snapped angle if snapping is enabled, otherwise the original.
     */
    fun snapYaw(yawDegrees: Float, enabled: Boolean): Float {
        if (!enabled) return yawDegrees
        
        val snapped = (yawDegrees / ROTATION_STEP_DEGREES).roundToInt() * ROTATION_STEP_DEGREES
        return snapped
    }
}

/**
 * Overlap detection using SAT (Separating Axis Theorem) for oriented bounding boxes in XZ plane.
 */
object OverlapDetector {
    /**
     * Check if two OBBs overlap.
     * Touching edges (zero overlap) is NOT considered an overlap.
     */
    fun obbsOverlap(ob1: OBB, ob2: OBB): Boolean {
        val corners1 = ob1.corners()
        val corners2 = ob2.corners()
        
        // Get axes to test (normals of edges)
        val axes = mutableListOf<Vec2>()
        
        // Edges of first OBB
        for (i in 0 until 4) {
            val p1 = corners1[i]
            val p2 = corners1[(i + 1) % 4]
            val edge = Vec2(p2.x - p1.x, p2.y - p1.y)
            axes.add(Vec2(-edge.y, edge.x)) // perpendicular
        }
        
        // Edges of second OBB
        for (i in 0 until 4) {
            val p1 = corners2[i]
            val p2 = corners2[(i + 1) % 4]
            val edge = Vec2(p2.x - p1.x, p2.y - p1.y)
            axes.add(Vec2(-edge.y, edge.x))
        }
        
        // Test each axis with epsilon tolerance for touching edges
        val epsilon = 1e-4f
        for (axis in axes) {
            val projection1 = projectOntoAxis(corners1, axis)
            val projection2 = projectOntoAxis(corners2, axis)
            
            // Check for gap (separating axis found) - touching counts as non-overlap
            if (projection1.max <= projection2.min + epsilon || projection2.max <= projection1.min + epsilon) {
                return false // No overlap (or just touching)
            }
        }
        
        return true // No separating axis found, so overlap
    }
    
    private fun projectOntoAxis(corners: List<Vec2>, axis: Vec2): Projection {
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        
        for (corner in corners) {
            val projection = corner.x * axis.x + corner.y * axis.y
            min = minOf(min, projection)
            max = maxOf(max, projection)
        }
        
        return Projection(min, max)
    }
    
    private data class Projection(val min: Float, val max: Float)
    
    /**
     * Find all IDs of items that overlap with any other item.
     * Excludes flat items (rugs) from overlap detection.
     */
    fun overlappingIds(scene: RoomScene): Set<String> {
        val overlapping = mutableSetOf<String>()
        val items = scene.items.filter { it.catalogId != "rug" }
        
        for (i in items.indices) {
            for (j in i + 1 until items.size) {
                val obb1 = items[i].footprintOBB()
                val obb2 = items[j].footprintOBB()
                
                if (obbsOverlap(obb1, obb2)) {
                    overlapping.add(items[i].id)
                    overlapping.add(items[j].id)
                }
            }
        }
        
        return overlapping
    }
}

/**
 * Measuring utilities for distances between points and item centers.
 */
object Measuring {
    /**
     * Calculate distance between two 3D points.
     */
    fun pointToPointDistance(p1: Vec3, p2: Vec3): Float {
        return p1.distanceTo(p2)
    }
    
    /**
     * Calculate distance between two item centers (in XZ plane).
     */
    fun itemCenterDistance(item1: PlacedItem, item2: PlacedItem): Float {
        return pointToPointDistance(item1.position, item2.position)
    }
    
    /**
     * Format a distance in meters with metric units.
     * Examples: "1.24 m", "86 cm", "2.50 m"
     */
    fun formatDistance(distanceMeters: Float): String {
        return when {
            distanceMeters < 1.0f -> "${(distanceMeters * 100).roundToInt()} cm"
            else -> String.format("%.2f m", distanceMeters)
        }
    }
    
    /**
     * Format a distance given in centimeters to meters.
     */
    fun formatDistanceFromCm(distanceCm: Float): String {
        return formatDistance(distanceCm / 100f)
    }
}