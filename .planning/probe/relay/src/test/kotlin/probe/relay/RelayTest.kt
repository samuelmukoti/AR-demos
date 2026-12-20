package probe.relay
import io.ktor.client.plugins.websocket.*
import io.ktor.server.testing.*
import io.ktor.websocket.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test
import probe.engine.*
class RelayTest {
    @Test fun relaysBetweenPeers() = testApplication {
        application { relayModule() }
        val client = createClient { install(WebSockets) }
        val got = CompletableDeferred<NetMessage>()
        val ready = CompletableDeferred<Unit>()
        val job = launch {
            client.webSocket("/room/r1") {
                ready.complete(Unit)
                val f = incoming.receive() as Frame.Text
                got.complete(decode(f.readText()))
            }
        }
        ready.await()
        kotlinx.coroutines.delay(200)
        client.webSocket("/room/r1") { send(Frame.Text(encode(NetMessage.Move(1, 5)))); assertEquals(NetMessage.Move(1, 5), got.await()) }
        job.join()
    }
}
