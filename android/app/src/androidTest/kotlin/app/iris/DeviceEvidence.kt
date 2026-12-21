package app.iris

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject

private const val EVIDENCE = 2

/** Emit only numeric aggregates. The device runner records these alongside the test outcome. */
internal fun evidence(scenario: String, vararg measurements: Pair<String, Number>) {
    val values = JSONObject().put("scenario", scenario)
    measurements.forEach { (key, value) -> values.put(key, value) }
    val report = Bundle().apply { putString("iris", values.toString()) }
    InstrumentationRegistry.getInstrumentation().sendStatus(EVIDENCE, report)
}
