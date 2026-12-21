package com.ardemos.launcher

import android.content.Context
import android.os.Build
import com.google.ar.core.ArCoreApk

/**
 * Checks device capabilities: Android XR spatial, ARCore, and Android version.
 */
data class DeviceCapabilities(
    val hasSpatial: Boolean,
    val hasArCore: Boolean,
    val androidVersion: String,
    val sdkInt: Int,
)

object DeviceChecker {
    fun check(context: Context): DeviceCapabilities {
        val hasSpatial = try {
            // Check for Android XR spatial feature
            context.packageManager.hasSystemFeature("android.software.xr.api.spatial")
        } catch (e: Exception) {
            false
        }
        
        val hasArCore = try {
            val availability = ArCoreApk.getInstance().checkAvailability(context)
            availability == ArCoreApk.Availability.SUPPORTED_INSTALLED ||
            availability == ArCoreApk.Availability.SUPPORTED_NOT_INSTALLED
        } catch (e: Exception) {
            false
        }
        
        val androidVersion = "Android ${Build.VERSION.RELEASE}"
        val sdkInt = Build.VERSION.SDK_INT
        
        return DeviceCapabilities(hasSpatial, hasArCore, androidVersion, sdkInt)
    }
}