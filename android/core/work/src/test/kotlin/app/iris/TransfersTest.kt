package app.iris.work

import app.iris.enginebridge.Transfer
import org.junit.Assert.assertEquals
import org.junit.Test

class TransfersTest {
    @Test fun largeFiles() {
        assertEquals(50, percentage(2_304_311_840L, 4_608_623_680L))
        assertEquals(0, percentage(1, 0))
        assertEquals(100, percentage(12, 10))
    }

    @Test fun isolatedByModel() {
        Transfers.control("fast", Transfer.Pause)
        assertEquals(Transfer.Pause, Transfers.status("fast"))
        assertEquals(Transfer.Continue, Transfers.status("tiny"))
    }
}
