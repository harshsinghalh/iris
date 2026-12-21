package app.iris

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import app.iris.models.Command
import app.iris.onboarding.Setup
import app.iris.onboarding.SetupAction
import app.iris.settings.UiEvent
import app.iris.settings.showIris
import app.iris.textbridge.incoming
import app.iris.words.WordEdit
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.ceil
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<HomeModel>()
    private var operation = ""
    private var hinge = 0
    private var availability = Setup()
    private val document = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null && operation.isNotBlank()) model.document(it, operation)
        operation = ""
    }
    private val export = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { if (it != null) model.document(it, "export") }
    private val notification = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Downloads can still run without notification permission. */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        operation = savedInstanceState?.getString("document").orEmpty()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (savedInstanceState == null) incoming(intent, true)?.let { model.share(it.text) }
        intent.removeExtra(Intent.EXTRA_TEXT)
        showIris(model.state, ::send)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WindowInfoTracker.getOrCreate(this@MainActivity)
                    .windowLayoutInfo(this@MainActivity).collect { info ->
                        val split = info.displayFeatures.filterIsInstance<FoldingFeature>()
                            .firstOrNull {
                                it.isSeparating &&
                                    it.orientation == FoldingFeature.Orientation.VERTICAL
                            }
                        val gap = split?.bounds?.width() ?: 0
                        hinge = ceil(gap / resources.displayMetrics.density).toInt()
                        model.platform(availability, hinge)
                    }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val query = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(packageName)
        val handlers = packageManager.queryIntentActivities(query, 0).map { it.activityInfo.name }
        val verified =
            FixActivity::class.java.name in handlers && ToneActivity::class.java.name in handlers
        val services = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        val active = services.any {
            it.resolveInfo.serviceInfo.name == IrisAccessibilityService::class.java.name
        }
        availability = Setup(menu = verified, service = active, manufacturer = Build.MANUFACTURER)
        model.platform(availability, hinge)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("document", operation)
        super.onSaveInstanceState(outState)
    }

    private fun send(event: UiEvent) {
        try {
            when (event) {
                is UiEvent.Guided -> settings(event)
                is UiEvent.Word -> when (event.action) {
                    WordEdit.Import -> open("import")
                    WordEdit.Export -> export.launch("Iris-words.json")
                    else -> model.event(event)
                }
                is UiEvent.Model -> transfer(event)
                else -> model.event(event)
            }
        } catch (_: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun settings(event: UiEvent.Guided) {
        when (event.action) {
            SetupAction.Accessibility -> startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            )
            SetupAction.Battery -> startActivity(
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            )
            else -> model.event(event)
        }
    }

    private fun transfer(event: UiEvent.Model) {
        if (event.action.command == Command.Import) {
            open(event.action.id)
        } else {
            val notify = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
            if (notify && event.action.command == Command.Download) {
                notification.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            model.event(event)
        }
    }

    private fun open(purpose: String) {
        operation = purpose
        document.launch(arrayOf("*/*"))
    }
}
