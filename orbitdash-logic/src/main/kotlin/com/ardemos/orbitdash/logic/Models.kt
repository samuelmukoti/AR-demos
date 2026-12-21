package com.ardemos.orbitdash.logic

import com.ardemos.core.logic.Vec3
import com.ardemos.core.logic.Pose3
import com.ardemos.core.logic.Quat
import kotlinx.serialization.Serializable
import kotlin.math.*

/** Metric types with their physical units and ranges */
@Serializable
enum class MetricType(val label: String, val unit: String, val minRange: Double, val maxRange: Double) {
    ENERGY("Energy", "kW", 0.0, 500.0),
    CLIMATE("Climate", "°C", -10.0, 45.0),
    NETWORK("Network", "Mbps", 0.0, 10000.0),
    OCCUPANCY("Occupancy", "people", 0.0, 500.0)
}

/** Building zones */
@Serializable
enum class Zone(val label: String) {
    LOBBY("Lobby"),
    STUDIO("Studio"),
    LAB("Lab"),
    ROOFTOP("Rooftop")
}

/** Scripted scenarios */
@Serializable
enum class Scenario(val label: String) {
    NORMAL("Normal day"),
    HEATWAVE("Heatwave"),
    NETWORK_OUTAGE("Network outage")
}

/** Speed multipliers for simulation */
@Serializable
enum class Speed(val multiplier: Int) {
    ONE_X(1),
    TEN_X(10)
}

/** Alert severity levels */
@Serializable
enum class Severity(val label: String, val level: Int) {
    INFO("Info", 1),
    WARNING("Warning", 2),
    CRITICAL("Critical", 3)
}

/** Trend direction */
@Serializable
enum class Trend {
    UP,
    FLAT,
    DOWN
}

/** A single data sample */
@Serializable
data class Sample(
    val timestampMs: Long,
    val metricType: MetricType,
    val zone: Zone,
    val value: Double
)

/** A threshold alert */
@Serializable
data class Alert(
    val id: String,
    val metricType: MetricType,
    val zone: Zone,
    val severity: Severity,
    val message: String,
    val timestampMs: Long,
    val acknowledged: Boolean = false
)