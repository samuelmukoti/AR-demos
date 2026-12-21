package com.ardemos.core.logic

enum class OnboardingStage {
    PERMISSION_NEEDED,
    SCANNING,
    READY_TO_PLACE,
    PLACED,
    TRACKING_LOST,
    UNSUPPORTED,
    PREVIEW
}

data class OnboardingState(
    val stage: OnboardingStage = OnboardingStage.PERMISSION_NEEDED,
    val coachLine: String = COACH[OnboardingStage.PERMISSION_NEEDED]!!
) {
    companion object {
        val COACH = mapOf(
            OnboardingStage.PERMISSION_NEEDED to "Allow camera access to start the AR experience",
            OnboardingStage.SCANNING to "Move your phone slowly to find a surface",
            OnboardingStage.READY_TO_PLACE to "Tap to place the model",
            OnboardingStage.PLACED to "Pinch or drag to move the model",
            OnboardingStage.TRACKING_LOST to "Tracking lost — move your phone slowly to re-find a surface",
            OnboardingStage.UNSUPPORTED to "AR is not supported on this device",
            OnboardingStage.PREVIEW to "Preview mode — orbit with a finger, pinch to zoom"
        )
    }
}

sealed class OnboardingEvent {
    object PermissionGranted : OnboardingEvent()
    object PermissionDenied : OnboardingEvent()
    object ArAvailable : OnboardingEvent()
    object ArUnavailable : OnboardingEvent()
    object SurfaceFound : OnboardingEvent()
    object Placed : OnboardingEvent()
    object TrackingLost : OnboardingEvent()
    object TrackingRestored : OnboardingEvent()
    object SwitchToPreview : OnboardingEvent()
}

fun reduce(state: OnboardingState, event: OnboardingEvent): OnboardingState {
    fun go(stage: OnboardingStage) = OnboardingState(stage, OnboardingState.COACH[stage]!!)
    return when (state.stage) {
        OnboardingStage.PERMISSION_NEEDED -> when (event) {
            is OnboardingEvent.PermissionGranted -> go(OnboardingStage.SCANNING)
            is OnboardingEvent.PermissionDenied -> go(OnboardingStage.PREVIEW)
            is OnboardingEvent.ArUnavailable -> go(OnboardingStage.UNSUPPORTED)
            else -> state
        }
        OnboardingStage.SCANNING -> when (event) {
            is OnboardingEvent.SurfaceFound -> go(OnboardingStage.READY_TO_PLACE)
            is OnboardingEvent.ArUnavailable -> go(OnboardingStage.UNSUPPORTED)
            is OnboardingEvent.SwitchToPreview -> go(OnboardingStage.PREVIEW)
            else -> state
        }
        OnboardingStage.READY_TO_PLACE -> when (event) {
            is OnboardingEvent.Placed -> go(OnboardingStage.PLACED)
            is OnboardingEvent.TrackingLost -> go(OnboardingStage.TRACKING_LOST)
            is OnboardingEvent.ArUnavailable -> go(OnboardingStage.UNSUPPORTED)
            is OnboardingEvent.SwitchToPreview -> go(OnboardingStage.PREVIEW)
            else -> state
        }
        OnboardingStage.PLACED -> when (event) {
            is OnboardingEvent.TrackingLost -> go(OnboardingStage.TRACKING_LOST)
            is OnboardingEvent.ArUnavailable -> go(OnboardingStage.UNSUPPORTED)
            is OnboardingEvent.SwitchToPreview -> go(OnboardingStage.PREVIEW)
            else -> state
        }
        OnboardingStage.TRACKING_LOST -> when (event) {
            is OnboardingEvent.TrackingRestored -> go(OnboardingStage.READY_TO_PLACE)
            is OnboardingEvent.ArUnavailable -> go(OnboardingStage.UNSUPPORTED)
            is OnboardingEvent.SwitchToPreview -> go(OnboardingStage.PREVIEW)
            else -> state
        }
        OnboardingStage.UNSUPPORTED -> when (event) {
            is OnboardingEvent.SwitchToPreview -> go(OnboardingStage.PREVIEW)
            else -> state
        }
        OnboardingStage.PREVIEW -> state
    }
}