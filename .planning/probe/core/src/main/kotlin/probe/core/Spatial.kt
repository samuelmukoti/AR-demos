package probe.core
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.xr.compose.platform.LocalSpatialCapabilities
import androidx.xr.compose.spatial.Subspace
import androidx.xr.compose.subspace.SpatialPanel
import androidx.xr.compose.subspace.layout.SubspaceModifier
import androidx.xr.compose.subspace.layout.height
import androidx.xr.compose.subspace.layout.width

/** Renders [content] in a spatial panel on Android XR, or inline on phones. */
@Composable
fun SpatialOrFlat(content: @Composable () -> Unit) {
    if (LocalSpatialCapabilities.current.isSpatialUiEnabled) {
        Subspace { SpatialPanel(SubspaceModifier.width(1280.dp).height(800.dp)) { content() } }
    } else content()
}
