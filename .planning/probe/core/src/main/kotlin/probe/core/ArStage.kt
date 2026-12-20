package probe.core
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.ar.core.Config
import dev.romainguy.kotlin.math.Float3
import io.github.sceneview.ar.ARScene
import io.github.sceneview.rememberEngine
import io.github.sceneview.rememberMaterialLoader

@Composable
fun ArStage(modifier: Modifier = Modifier, onFrame: (Long) -> Unit = {}) {
    val engine = rememberEngine()
    val materialLoader = rememberMaterialLoader(engine)
    ARScene(
        modifier = modifier,
        engine = engine,
        materialLoader = materialLoader,
        planeRenderer = true,
        sessionConfiguration = { _, config ->
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL
            config.instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
        },
        onSessionUpdated = { _, frame -> onFrame(frame.timestamp) },
    ) {
        CubeNode(
            size = Float3(0.15f, 0.03f, 0.05f),
            materialInstance = materialLoader.createColorInstance(Color(0xFFD7A86E)),
            position = Float3(0f, 0f, -0.6f),
        )
        CylinderNode(radius = 0.05f, height = 0.2f, materialInstance = materialLoader.createColorInstance(Color.Cyan))
        TextNode(text = "Hello")
    }
}
