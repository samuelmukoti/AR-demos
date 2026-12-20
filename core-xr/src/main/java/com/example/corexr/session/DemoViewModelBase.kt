package com.example.corexr.session

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Base view-model contract shared by demo apps for AR frame loop + UI state.
 */
abstract class DemoViewModelBase {

    protected val _statusMessage = MutableStateFlow<String>("")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    protected val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    protected val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun setStatus(message: String) {
        _statusMessage.value = message
    }

    fun setError(message: String?) {
        _error.value = message
    }
}