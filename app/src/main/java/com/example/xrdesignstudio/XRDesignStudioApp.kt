package com.example.xrdesignstudio

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class XRDesignStudioApp : Application() {
    
    override fun onCreate() {
        super.onCreate()
        // Initialize app-wide components
    }
}