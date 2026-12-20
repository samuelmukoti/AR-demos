package probe.app
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.websocket.WebSockets
import probe.core.ArStage
import probe.core.SpatialOrFlat
class MainActivity : ComponentActivity() {
    private val http = HttpClient(OkHttp) { install(WebSockets) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { SpatialOrFlat { Text("hi") }; ArStage(Modifier.fillMaxSize()) } }
    }
}
