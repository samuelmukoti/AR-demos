package com.ardemos.orbitdash.logic

import com.ardemos.core.logic.FakeTimeSource
import com.ardemos.core.logic.SeededHash
import kotlin.math.*

/**
 * Deterministic simulator for Harbour House building data.
 * Uses seed + injected clock for repeatability.
 */
class Simulator(
    val seed: Long,
    private val timeSource: com.ardemos.core.logic.TimeSource = FakeTimeSource(0L)
) {
    private var tickCount = 0
    private var scenario = Scenario.NORMAL
    
    // Internal state tracking for smooth transitions
    private val lastValues = mutableMapOf<Pair<MetricType, Zone>, Double>()
    
    fun setScenario(newScenario: Scenario) {
        scenario = newScenario
    }
    
    fun getScenario(): Scenario = scenario
    
    /**
     * Generate next sample for a metric/zone combination.
     * Called once per tick per metric/zone pair.
     */
    fun nextSample(metric: MetricType, zone: Zone): Sample {
        val timestamp = timeSource.now()
        val value = generateValue(metric, zone, timestamp, tickCount)
        val sample = Sample(timestamp, metric, zone, value)
        lastValues[metric to zone] = value
        return sample
    }
    
    /**
     * Advance simulation by one tick.
     * Returns samples for all metric/zone combinations.
     */
    fun tick(): List<Sample> {
        val samples = mutableListOf<Sample>()
        for (metric in MetricType.entries) {
            for (zone in Zone.entries) {
                var sample = nextSample(metric, zone)
                
                // Apply scripted scenario events for alerts to fire on cue
                sample = applyScenarioEvent(sample)
                
                samples.add(sample)
            }
        }
        tickCount++
        return samples
    }
    
    private fun generateValue(metric: MetricType, zone: Zone, timestamp: Long, tick: Int): Double {
        // Use deterministic hash for noise
        val hash = SeededHash.unit(seed, tick * 1000 + metric.ordinal * 100 + zone.ordinal)
        
        // Base value from daily shape (24-hour cycle, simulated in seconds for demo)
        val secondsOfDay = (timestamp / 1000.0) % 86400.0
        val hourOfDay = secondsOfDay / 3600.0
        
        val baseValue = when (metric) {
            MetricType.ENERGY -> energyShape(hourOfDay, zone)
            MetricType.CLIMATE -> climateShape(hourOfDay, zone)
            MetricType.NETWORK -> networkShape(hourOfDay, zone)
            MetricType.OCCUPANCY -> occupancyShape(hourOfDay, zone)
        }
        
        // Apply scenario modifiers
        val scenarioModifier = when (scenario) {
            Scenario.HEATWAVE -> when (metric) {
                MetricType.CLIMATE -> 1.3 // 30% hotter
                else -> 1.0
            }
            Scenario.NETWORK_OUTAGE -> when (metric) {
                MetricType.NETWORK -> 0.05 // 95% drop
                else -> 1.0
            }
            Scenario.NORMAL -> 1.0
        }
        
        // Apply noise (±10% variation)
        val noise = (hash - 0.5) * 0.2
        val noisyValue = baseValue * scenarioModifier * (1.0 + noise)
        
        // Clamp to physical range
        return noisyValue.coerceIn(metric.minRange, metric.maxRange)
    }
    
    private fun energyShape(hour: Double, zone: Zone): Double {
        // Peak during work hours (8-18), lower at night
        val workHourPeak = when {
            hour in 8.0..18.0 -> 1.0
            hour in 6.0..8.0 -> (hour - 6.0) / 2.0 // Morning ramp
            hour in 18.0..20.0 -> (20.0 - hour) / 2.0 // Evening ramp
            else -> 0.3 // Night baseline
        }
        
        // Zone-specific multipliers
        val zoneMultiplier = when (zone) {
            Zone.LOBBY -> 0.5
            Zone.STUDIO -> 0.8
            Zone.LAB -> 1.0
            Zone.ROOFTOP -> 0.3
        }
        
        return 150.0 * workHourPeak * zoneMultiplier
    }
    
    private fun climateShape(hour: Double, zone: Zone): Double {
        // Temperature peaks mid-afternoon
        val timeOfDay = sin((hour - 6.0) / 12.0 * PI).coerceAtLeast(0.0)
        val base = 18.0 + timeOfDay * 8.0
        
        return when (zone) {
            Zone.ROOFTOP -> base + 5.0 // Hotter outside
            Zone.LAB -> base - 2.0 // Climate controlled
            else -> base
        }
    }
    
    private fun networkShape(hour: Double, zone: Zone): Double {
        // Network usage follows occupancy pattern
        val workHourPeak = when {
            hour in 9.0..17.0 -> 1.0
            hour in 7.0..9.0 -> (hour - 7.0) / 2.0
            hour in 17.0..19.0 -> (19.0 - hour) / 2.0
            else -> 0.1
        }
        
        val zoneMultiplier = when (zone) {
            Zone.LOBBY -> 0.4
            Zone.STUDIO -> 0.7
            Zone.LAB -> 1.0
            Zone.ROOFTOP -> 0.2
        }
        
        return 2000.0 * workHourPeak * zoneMultiplier
    }
    
    private fun occupancyShape(hour: Double, zone: Zone): Double {
        // People come during work hours
        val workHourPeak = when {
            hour in 9.0..17.0 -> 1.0
            hour in 8.0..9.0 -> (hour - 8.0)
            hour in 17.0..18.0 -> (18.0 - hour)
            else -> 0.05
        }
        
        val zoneCapacity = when (zone) {
            Zone.LOBBY -> 50.0
            Zone.STUDIO -> 30.0
            Zone.LAB -> 20.0
            Zone.ROOFTOP -> 15.0
        }
        
        return zoneCapacity * workHourPeak
    }
    
    /**
     * Apply scripted scenario events to ensure alerts fire on cue.
     * Each scenario produces at least one alert within 30 seconds.
     */
    private fun applyScenarioEvent(sample: Sample): Sample {
        val second = tickCount % 30  // Cycle through 30-second window
        
        return when (scenario) {
            Scenario.NORMAL -> {
                // Lab energy spike at t+15s (warning level, not critical)
                if (second == 15 && sample.metricType == MetricType.ENERGY && sample.zone == Zone.LAB) {
                    sample.copy(value = 210.0)  // Above warning threshold of 200, below critical of 250
                } else sample
            }
            
            Scenario.HEATWAVE -> {
                // Rooftop climate spike at t+10s
                if (second == 10 && sample.metricType == MetricType.CLIMATE && sample.zone == Zone.ROOFTOP) {
                    sample.copy(value = 36.0)  // Above critical threshold of 35
                } else sample
            }
            
            Scenario.NETWORK_OUTAGE -> {
                // Network drop at t+5s
                if (second == 5 && sample.metricType == MetricType.NETWORK) {
                    sample.copy(value = 8.0)  // Below critical threshold of 10 (low-is-bad)
                } else sample
            }
        }
    }
}