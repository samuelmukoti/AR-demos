package probe.app
import org.junit.Assert.assertEquals
import org.junit.Test
import probe.engine.*
class SanityTest { @Test fun t() = assertEquals(NetMessage.Move(1, 2), decode(encode(NetMessage.Move(1, 2)))) }
