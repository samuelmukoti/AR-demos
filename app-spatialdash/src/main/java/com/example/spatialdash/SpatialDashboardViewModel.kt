package com.example.spatialdash

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.spatialdash.data.TelemetryRepository
import com.example.spatialdash.data.TelemetrySnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SpatialDashboardViewModel(
    private val repo: TelemetryRepository = TelemetryRepository()
) : ViewModel() {

    val snapshot: StateFlow<TelemetrySnapshot> = repo.snapshot

    private var running = true

    init {
        viewModelScope.launch {
            while (true) {
                if (running) repo.tick()
                delay(1000)
            }
        }
    }

    fun setRunning(value: Boolean) {
        running = value
    }
}