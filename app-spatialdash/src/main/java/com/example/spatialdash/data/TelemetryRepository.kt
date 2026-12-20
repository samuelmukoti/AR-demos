package com.example.spatialdash.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Mock telemetry source. Swap for a real API (MQTT/REST/WebSocket) later.
 */
class TelemetryRepository {

    private val _snapshot = MutableStateFlow(TelemetrySnapshot())
    val snapshot: StateFlow<TelemetrySnapshot> = _snapshot.asStateFlow()

    fun tick() {
        _snapshot.update { current ->
            val now = System.currentTimeMillis()
            val cpu = (current.cpu + (Math.random() - 0.5) * 8).coerceIn(5.0, 98.0)
            val mem = (current.memoryGb + (Math.random() - 0.5) * 0.4).coerceIn(1.0, 16.0)
            val net = (current.networkMbps + (Math.random() - 0.5) * 20).coerceIn(0.0, 900.0)
            val temp = (current.temperatureC + (Math.random() - 0.5) * 2).coerceIn(35.0, 85.0)

            current.copy(
                cpu = cpu,
                memoryGb = mem,
                networkMbps = net,
                temperatureC = temp,
                lastUpdated = now,
                history = current.history.takeLast(29) + cpu
            )
        }
    }
}

data class TelemetrySnapshot(
    val cpu: Double = 23.0,
    val memoryGb: Double = 6.2,
    val networkMbps: Double = 120.0,
    val temperatureC: Double = 48.0,
    val lastUpdated: Long = 0L,
    val history: List<Double> = List(30) { 23.0 }
)