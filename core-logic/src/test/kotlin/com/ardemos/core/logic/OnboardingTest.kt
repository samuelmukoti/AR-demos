package com.ardemos.core.logic

import org.junit.Assert.*
import org.junit.Test

class OnboardingTest {
    @Test
    fun permissionGrantedTransitionsToScanning() {
        val state = OnboardingState(OnboardingStage.PERMISSION_NEEDED)
        val next = reduce(state, OnboardingEvent.PermissionGranted)
        assertEquals(OnboardingStage.SCANNING, next.stage)
    }
    
    @Test
    fun surfaceFoundTransitionsToReadyToPlace() {
        val state = OnboardingState(OnboardingStage.SCANNING)
        val next = reduce(state, OnboardingEvent.SurfaceFound)
        assertEquals(OnboardingStage.READY_TO_PLACE, next.stage)
    }
    
    @Test
    fun placedTransitionsToPlaced() {
        val state = OnboardingState(OnboardingStage.READY_TO_PLACE)
        val next = reduce(state, OnboardingEvent.Placed)
        assertEquals(OnboardingStage.PLACED, next.stage)
    }
    
    @Test
    fun trackingLostFromPlaced() {
        val state = OnboardingState(OnboardingStage.PLACED)
        val next = reduce(state, OnboardingEvent.TrackingLost)
        assertEquals(OnboardingStage.TRACKING_LOST, next.stage)
    }
    
    @Test
    fun trackingRestoredFromLost() {
        val state = OnboardingState(OnboardingStage.TRACKING_LOST)
        val next = reduce(state, OnboardingEvent.TrackingRestored)
        assertEquals(OnboardingStage.READY_TO_PLACE, next.stage)
    }
    
    @Test
    fun arUnavailableGoesToUnsupported() {
        val state = OnboardingState(OnboardingStage.SCANNING)
        val next = reduce(state, OnboardingEvent.ArUnavailable)
        assertEquals(OnboardingStage.UNSUPPORTED, next.stage)
    }
    
    @Test
    fun switchToPreviewFromAnyNonPreview() {
        val state = OnboardingState(OnboardingStage.SCANNING)
        val next = reduce(state, OnboardingEvent.SwitchToPreview)
        assertEquals(OnboardingStage.PREVIEW, next.stage)
    }
    
    @Test
    fun previewIsTerminal() {
        val state = OnboardingState(OnboardingStage.PREVIEW)
        val next = reduce(state, OnboardingEvent.SwitchToPreview)
        assertEquals(OnboardingStage.PREVIEW, next.stage)
    }
}