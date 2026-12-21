package com.ardemos.launcher

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Checks whether a demo app is installed and launches it.
 */
object DemoLauncher {
    /**
     * Returns true if the package is installed on this device.
     */
    fun isInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getLaunchIntentForPackage(packageName) != null
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Launches the demo app. Returns false if the package is not installed.
     */
    fun launch(context: Context, packageName: String): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
        return if (intent != null) {
            context.startActivity(intent)
            true
        } else {
            false
        }
    }

    /**
     * Opens the GitHub releases page for downloading a demo.
     */
    fun openReleasePage(context: Context) {
        val url = "https://github.com/samuelmukoti/AR-demos/releases/latest"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        context.startActivity(intent)
    }
}