package probe.relay
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import java.util.concurrent.ConcurrentHashMap
fun Application.relayModule() {
    install(WebSockets)
    val rooms = ConcurrentHashMap<String, MutableSet<DefaultWebSocketServerSession>>()
    routing {
        webSocket("/room/{id}") {
            val id = call.parameters["id"]!!
            val peers = rooms.computeIfAbsent(id) { ConcurrentHashMap.newKeySet() }
            peers += this
            try {
                for (frame in incoming) if (frame is Frame.Text) {
                    val txt = frame.readText()
                    peers.filter { it !== this }.forEach { it.send(Frame.Text(txt)) }
                }
            } finally { peers -= this }
        }
    }
}
fun main() { embeddedServer(CIO, port = 8080) { relayModule() }.start(wait = true) }
