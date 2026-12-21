package app.iris.enginebridge

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CpuPolicyTest {
    @Test fun thermalLimitsAlwaysWin() = runBlocking {
        val changes = mutableListOf<Boolean>()
        val policy = CpuPolicy { changes.add(it) }
        policy.thermal(true)
        policy.economy(false)
        policy.economy(true)
        policy.thermal(false)
        policy.economy(false)
        assertEquals(listOf(true, true, true, true, false), changes)
    }

    @Test fun messagingAndWorkDefaults() {
        assertEquals("friendly", defaultTone("com.whatsapp"))
        assertEquals("friendly", defaultTone("org.telegram.messenger"))
        assertEquals("professional", defaultTone("com.google.android.gm"))
        assertEquals("fix", defaultTone("org.editor"))
    }
}
