package com.ardemos.kitewake

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.ardemos.core.xr.SuiteTheme
import com.ardemos.kitewake.ui.HomeScreen
import com.ardemos.kitewake.ui.RunScreen
import com.ardemos.kitewake.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val vm: KitewakeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SuiteTheme(accent = Color(0xFFFFD450), accent2 = Color(0xFFFF6579)) {
                val screen by vm.screen.collectAsState()
                val play by vm.controller.ui.collectAsState()
                BackHandler(enabled = screen != Screen.HOME) {
                    when {
                        screen != Screen.PLAY -> vm.go(Screen.HOME)
                        play.stage == PlayUi.Stage.RUNNING || play.stage == PlayUi.Stage.COUNTDOWN -> vm.controller.pause(PauseReason.USER)
                        else -> vm.quitToHome()
                    }
                }
                AnimatedContent(screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
                    when (s) {
                        Screen.HOME -> HomeScreen(vm)
                        Screen.SETTINGS -> SettingsScreen(vm)
                        Screen.PLAY -> RunScreen(vm)
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Focus loss (system dialogs, notification shade, incoming call UI) pauses the run.
        if (!hasFocus) vm.controller.pause(PauseReason.BACKGROUND)
    }
}
