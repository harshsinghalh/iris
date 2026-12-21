package app.iris

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportTest {
    private fun header(version: Int, tensor: Long, metadata: Long) =
        ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .put("GGUF".toByteArray()).putInt(version).putLong(tensor).putLong(metadata).array()

    @Test fun ggufRequiresMagicVersionTensorsAndMetadata() {
        assertFalse(validGguf(ByteArray(9)))
        assertFalse(validGguf(header(2, 3, 6).apply { set(0, 0) }))
        assertFalse(validGguf(header(1, 3, 6)))
        assertFalse(validGguf(header(3, 0, 6)))
        assertFalse(validGguf(header(3, 12, 0)))
        assertTrue(validGguf(header(2, 18, 3)))
        assertTrue(validGguf(header(3, 18, 3)))
    }

    @Test fun onlyNumericLocalServers() {
        val allowed = listOf(
            "http://127.0.0.1:8080/v1",
            "http://[::1]:8080/",
            "http://10.0.0.2",
            "https://192.168.1.4:9000/v1/chat/completions",
            "http://[fd00::42]:8080/"
        )
        allowed.forEach { assertTrue(it, localUrl(it)) }
        val denied = listOf(
            "https://example.org", "http://127.0.0.1:65536", "file:///tmp/models",
            "http://10.0.0.5/private", "https://192.168.1.4/v1?text=hello",
            "http://8.8.8.8", "https://user@127.0.0.1", "http://127.0.0.01", "http://[ff00::1]"
        )
        denied.forEach { assertFalse(it, localUrl(it)) }
    }
}
