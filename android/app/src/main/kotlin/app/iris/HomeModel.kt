package app.iris

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.iris.enginebridge.IrisEngine
import app.iris.enginebridge.PrivateStore
import app.iris.enginebridge.Writer
import app.iris.nativecore.IrisException
import app.iris.onboarding.PRACTICE
import app.iris.onboarding.Setup
import app.iris.onboarding.SetupAction
import app.iris.onboarding.Step
import app.iris.onboarding.next
import app.iris.settings.Home
import app.iris.settings.Page
import app.iris.settings.UiEvent
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONException

@HiltViewModel
class HomeModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val engine: IrisEngine,
    private val store: PrivateStore
) : ViewModel() {
    private val writer = Writer(context, engine, store)
    private val mutable = MutableStateFlow(Home())
    val state = mutable.asStateFlow()
    private val playground = PlaygroundSession(context, viewModelScope, writer, mutable)
    private val data = Personalization(context, store, writer)
    private val models = ModelController(context, store, engine, mutable)
    private val edits = Mutex()
    private var pendingShare: String? = null

    init {
        launch {
            val stored = store.list("prefs")["step"]
            val step = Step.entries.firstOrNull { it.name == stored } ?: Step.Enable
            readPreferences()
            models.refresh()
            mutable.update {
                val draft = if (step == Step.Practice) PRACTICE else ""
                it.copy(
                    ready = true,
                    setup = it.setup.copy(step = step),
                    writing = it.writing.copy(draft = draft)
                )
            }
            share()
            models.observe(viewModelScope) { launch { models.refresh() } }
        }
    }

    fun share(text: String? = pendingShare) {
        if (text != null && state.value.ready && state.value.setup.step == Step.Complete) {
            playground.edit(text)
            pendingShare = null
            mutable.update { it.copy(page = Page.Playground) }
        } else {
            pendingShare = text
        }
    }

    fun platform(snapshot: Setup, hinge: Int) {
        mutable.update {
            it.copy(
                setup = snapshot.copy(step = it.setup.step),
                writing = it.writing.copy(hinge = hinge)
            )
        }
    }

    fun event(action: UiEvent) {
        when (action) {
            is UiEvent.Edit -> playground.edit(action.text)
            is UiEvent.Run -> playground.start(action.mode)
            is UiEvent.Review -> playground.action(action.action, action.argument)
            is UiEvent.Model -> launch { models.command(action.action) }
            is UiEvent.Open -> {
                playground.close()
                mutable.update { it.copy(page = action.page, notice = "") }
                launch {
                    if (action.page == Page.Models) models.refresh()
                    if (action.page in setOf(Page.Apps, Page.Tones, Page.Words)) {
                        edits.withLock { mutable.update(data.load()) }
                    }
                }
            }
            UiEvent.Dismiss -> mutable.update { it.copy(notice = "") }
            else -> launch { edits.withLock { update(action) } }
        }
    }

    private suspend fun update(action: UiEvent) {
        when (action) {
            is UiEvent.Guided -> step(action.action)
            is UiEvent.Setting -> preference(action)
            is UiEvent.Connect -> {
                playground.close()
                store.connect(action)
                readPreferences()
            }
            UiEvent.SelfTest -> {
                readPreferences("Running offline check…")
                readPreferences(context.offlineAudit(writer, engine))
            }
            else -> {
                when (action) {
                    is UiEvent.Word -> data.word(action.action)
                    is UiEvent.Rule -> data.rule(action.action)
                    is UiEvent.App -> data.policy(action.action)
                    else -> error("Unknown action")
                }
                mutable.update(data.load())
            }
        }
    }

    private suspend fun preference(action: UiEvent.Setting) {
        store.put("prefs", action.key, action.value)
        when (action.key) {
            "idle" -> engine.idleMinutes = action.value.toInt()
            "eco" -> withContext(Dispatchers.IO) {
                engine.workers.economy(action.value.toBoolean())
            }
        }
        readPreferences()
        models.refresh()
    }

    private suspend fun readPreferences(audit: String = state.value.preferences.audit) {
        val prefs = withContext(Dispatchers.IO) { store.preferences(audit) }
        val badge = if (prefs.enabled) "Network enabled · ${prefs.url}" else ""
        mutable.update {
            it.copy(preferences = prefs, writing = it.writing.copy(destination = badge))
        }
    }

    private suspend fun step(action: SetupAction) {
        val home = state.value
        val current = home.setup.step
        val target = if (action == SetupAction.Next) {
            current.next(home.shelf.models.any { it.installed })
        } else {
            Step.entries[(current.ordinal - 1).coerceAtLeast(0)]
        }
        store.put("prefs", "step", target.name)
        if (target == Step.Practice) playground.edit(PRACTICE)
        if (current == Step.Practice) playground.close()
        mutable.update { it.copy(setup = it.setup.copy(step = target)) }
        share()
    }

    fun document(uri: Uri, operation: String) = launch {
        edits.withLock {
            val message = when (operation) {
                "export" -> data.export(uri)
                "import" -> data.import(uri)
                else -> {
                    context.importModel(uri, operation, engine)
                    models.select(operation)
                    models.refresh()
                    "GGUF copied into private storage. The engine verifies it on load."
                }
            }
            mutable.update(data.load())
            mutable.update { it.copy(notice = message) }
        }
    }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch {
            val error = attempt(block)
            if (error != null) mutable.update { it.copy(notice = error) }
        }
    }

    override fun onCleared() {
        playground.close()
        super.onCleared()
    }
}

private suspend fun attempt(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (cancelled: kotlinx.coroutines.CancellationException) {
    throw cancelled
} catch (_: GeneralSecurityException) {
    "Unlock the device to open Iris storage."
} catch (_: SecurityException) {
    "Android denied access. Check your document or permission."
} catch (_: IOException) {
    "Could not read or write the file. Check permissions and available space."
} catch (_: IllegalArgumentException) {
    "Invalid data. Check the file format or enter a loopback or private IP URL."
} catch (_: IllegalStateException) {
    "Check available storage and download a model before trying again."
} catch (_: JSONException) {
    "Invalid JSON document."
} catch (_: IrisException) {
    "The local engine could not complete this operation."
}
