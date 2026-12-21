package app.iris

import android.os.Bundle
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import app.iris.enginebridge.Transfer
import app.iris.enginebridge.TransferResult
import app.iris.enginebridge.installedModels
import app.iris.enginebridge.obtain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ITEMS = 1000

/** Compiled only into the isolated, shell-controlled benchmark application. */
class BenchmarkSetupActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        check(packageName.endsWith(".benchmark"))
        val status = TextView(this).apply { text = "Preparing Iris benchmark" }
        setContentView(status)
        lifecycleScope.launch {
            withContext(Dispatchers.IO) { prepare() }
            status.text = "Iris benchmark ready"
        }
    }

    private suspend fun prepare() {
        val store = dependencies().store()
        if (installedModels(this).none { it.id == "tiny" }) {
            val result = obtain(this, "tiny") { _, _ -> Transfer.Continue }
            check(result == TransferResult.Verified)
        }
        store.put("prefs", "model", "tiny")
        store.put("prefs", "server", null)
        store.put("prefs", "step", "Complete")
        val words = store.list("words")
        val apps = store.list("blocked")
        repeat(ITEMS) {
            val word = "Benchmark-term-$it"
            val app = "org.iris.benchmark.example$it"
            if (word !in words) store.put("words", word, "true")
            if (app !in apps) store.put("blocked", app, "true")
        }
        check(store.list("words").size >= ITEMS && store.list("blocked").size >= ITEMS)
    }
}
