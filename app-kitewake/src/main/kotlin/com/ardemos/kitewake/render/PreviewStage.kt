package com.ardemos.kitewake.render

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import com.ardemos.core.xr.Suite
import com.ardemos.kitewake.PlayUi
import com.ardemos.kitewake.RunController
import com.ardemos.kitewake.engine.StageScale
import com.google.android.filament.Camera
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.FrameRatePolicy
import io.github.sceneview.SceneView
import io.github.sceneview.SurfaceType
import io.github.sceneview.rememberCameraNode
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberEnvironment
import io.github.sceneview.rememberMaterialLoader
import io.github.sceneview.rememberView
import io.github.sceneview.utils.worldToScreen
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

/** Projects game-unit points to screen pixels for tap targets; null when off screen. */
fun interface GameProjector { fun project(x: Float, y: Float, z: Float): Offset? }

/** Pre-countdown inspection orbit, fed by the input layer while the run is in SETUP. */
class CameraOrbit { var yaw = 0f }

/** Chase camera state, mutated from the frame callback (no Compose state). */
private class ChaseCam {
    var width = 1; var height = 1
    var lastFov = 0f; var lastAspect = 0f
}

/**
 * Preview: the course on a virtual sky. SceneView with a TextureSurface, a continuous frame
 * policy and no manipulator; the frame callback drives the run, writes pooled transforms and
 * moves the chase camera. Orbit is allowed only while inspecting before the countdown.
 */
@Composable
fun PreviewStage(
    controller: RunController,
    orbit: CameraOrbit,
    modifier: Modifier = Modifier,
    onProjector: (GameProjector?) -> Unit = {},
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    val view = rememberView(engine)
    val cameraNode = rememberCameraNode(engine)
    val pool = remember { PhonePool(StageScale.PREVIEW) }
    val materials = remember(materialLoader) { MaterialCache(materialLoader) }
    val cam = remember { ChaseCam() }
    val driver = remember { Any() }
    val latestOnProjector by rememberUpdatedState(onProjector)
    DisposableEffect(view) {
        latestOnProjector(GameProjector { x, y, z -> view.worldToScreen(Float3(x, y, z))?.let { Offset(it.x, it.y) } })
        onDispose { controller.releaseDriver(driver); latestOnProjector(null) }
    }
    val p = Suite.palette
    val sky = if (p.isOpticalSeeThrough) Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
        else Brush.verticalGradient(listOf(Color(0xFF7FC8FF), Color(0xFFB9DDFF), Color(0xFFFFD9C2), Color(0xFFFFC9A8)))

    fun updateCamera() {
        val f = controller.frame
        val aspect = cam.width.toFloat() / cam.height.coerceAtLeast(1)
        val fov = f.fovDeg
        // Pull back on narrow screens so the lane edges (±2.1, plus a margin) stay in view.
        val tanH = tan(Math.toRadians(fov / 2.0)).toFloat() * aspect
        val k = (2.9f / (tanH * 7f)).coerceIn(1f, 2.2f)
        val tx = 0f; val ty = 0.7f; val tz = -4f
        var ex = 0f; var ey = 3.5f; var ez = 7f
        ex = tx + (ex - tx) * k; ey = ty + (ey - ty) * k; ez = tz + (ez - tz) * k
        if (orbit.yaw != 0f) {
            val dx = ex - tx; val dz = ez - tz
            val c = cos(orbit.yaw); val s = sin(orbit.yaw)
            ex = tx + dx * c + dz * s; ez = tz - dx * s + dz * c
        }
        // Follow Pip a little sideways so steps read clearly.
        val follow = f.pipX * 0.35f + f.shakeX
        cameraNode.position = Float3(ex + follow, ey, ez)
        cameraNode.lookAt(Float3(tx + follow * 0.6f, ty, tz))
        if (abs(fov - cam.lastFov) > 0.05f || abs(aspect - cam.lastAspect) > 0.001f) {
            cam.lastFov = fov; cam.lastAspect = aspect
            runCatching { cameraNode.setProjection(fov.toDouble(), aspect.toDouble(), 0.1, 300.0, Camera.Fov.VERTICAL) }
        }
    }

    Box(modifier.background(sky).onSizeChanged { cam.width = it.width; cam.height = it.height }) {
        Box(Modifier.fillMaxSize()) {
            SceneView(
                modifier = Modifier.fillMaxSize(),
                surfaceType = SurfaceType.TextureSurface,
                engine = engine,
                materialLoader = materialLoader,
                view = view,
                isOpaque = false,
                environment = rememberEnvironment(engine, isOpaque = false),
                cameraNode = cameraNode,
                cameraManipulator = null,
                onGestureListener = null,
                autoCenterContent = false,
                frameRatePolicy = FrameRatePolicy.Continuous(),
                onFrame = { nanos ->
                    if (controller.stage != PlayUi.Stage.SETUP) orbit.yaw *= 0.85f
                    val t0 = System.nanoTime()
                    if (controller.onFrame(nanos, driver)) {
                        pool.apply(controller.frame)
                        controller.reportWork(System.nanoTime() - t0, nanos)
                    }
                    updateCamera()
                },
            ) {
                PoolNodes(pool, materials)
            }
        }
        overlay()
    }
}
