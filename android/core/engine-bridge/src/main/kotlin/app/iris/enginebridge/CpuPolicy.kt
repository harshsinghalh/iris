package app.iris.enginebridge

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class CpuPolicy(private val throttle: (Boolean) -> Unit) {
    private val gate = Mutex()
    private var hot = false
    private var eco = false

    suspend fun thermal(severe: Boolean) = gate.withLock {
        hot = severe
        throttle(eco || hot)
    }

    suspend fun economy(limited: Boolean) = gate.withLock {
        eco = limited
        throttle(eco || hot)
    }
}
