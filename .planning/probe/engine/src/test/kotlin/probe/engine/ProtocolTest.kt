package probe.engine
import org.junit.Assert.assertEquals
import org.junit.Test
class ProtocolTest { @Test fun roundTrip() { val m = NetMessage.Move(1, 7, 2); assertEquals(m, decode(encode(m))) } }
