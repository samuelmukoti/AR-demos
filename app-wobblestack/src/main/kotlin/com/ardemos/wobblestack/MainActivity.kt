package com.ardemos.wobblestack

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
import com.ardemos.wobblestack.ui.GameScreen
import com.ardemos.wobblestack.ui.HomeScreen
import com.ardemos.wobblestack.ui.HowToScreen
import com.ardemos.wobblestack.ui.OnlineSetupScreen
import com.ardemos.wobblestack.ui.PassSetupScreen
import com.ardemos.wobblestack.ui.SoloSetupScreen

class MainActivity : ComponentActivity() {
    private val vm: WobblestackViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SuiteTheme(accent = Color(0xFFFFB547), accent2 = Color(0xFFFF6A3D)) {
                val screen by vm.screen.collectAsState()
                BackHandler(enabled = screen != Screen.HOME) {
                    when (screen) {
                        Screen.GAME -> vm.quitToMenu()
                        Screen.ONLINE_SETUP -> { vm.online.close(); vm.go(Screen.HOME) }
                        else -> vm.go(Screen.HOME)
                    }
                }
                AnimatedContent(screen, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { s ->
                    when (s) {
                        Screen.HOME -> HomeScreen(vm)
                        Screen.SOLO_SETUP -> SoloSetupScreen(vm)
                        Screen.PASS_SETUP -> PassSetupScreen(vm)
                        Screen.ONLINE_SETUP -> OnlineSetupScreen(vm)
                        Screen.HOW_TO -> HowToScreen(vm)
                        Screen.GAME -> GameScreen(vm)
                    }
                }
            }
        }
    }
}
