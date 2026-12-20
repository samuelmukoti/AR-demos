package probe.engine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
@Serializable sealed interface NetMessage {
    @Serializable data class Join(val room: String, val name: String) : NetMessage
    @Serializable data class Move(val seq: Int, val blockId: Int, val slot: Int? = null) : NetMessage
}
val ProtocolJson = Json { classDiscriminator = "t"; ignoreUnknownKeys = true }
fun encode(m: NetMessage) = ProtocolJson.encodeToString(NetMessage.serializer(), m)
fun decode(s: String) = ProtocolJson.decodeFromString(NetMessage.serializer(), s)
