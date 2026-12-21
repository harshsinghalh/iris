package app.iris

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import app.iris.designsystem.reviewView
import app.iris.enginebridge.Draft
import app.iris.enginebridge.Writer
import app.iris.overlay.Landing
import app.iris.overlay.Outcome
import app.iris.overlay.ReviewSession
import app.iris.textbridge.Shield
import app.iris.textbridge.exclusions
import app.iris.textbridge.incoming
import kotlinx.coroutines.launch
import org.json.JSONObject

class FixActivity : SelectionActivity("fix")
class ToneActivity : SelectionActivity("")
class ShareActivity : SelectionActivity("fix", true)

abstract class SelectionActivity(private val mode: String, private val shared: Boolean = false) :
    ComponentActivity(),
    Landing {
    private var review: ReviewSession? = null
    private var editable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(Activity.RESULT_CANCELED)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val owner = callingPackage.orEmpty()
        lifecycleScope.launch {
            val store = dependencies().store()
            val deny = exclusions(store)
            if (deny == null || (owner.isNotEmpty() && Shield.excluded(owner, deny))) {
                finish()
            } else {
                open(owner)
            }
        }
    }

    private fun open(owner: String) {
        val request = incoming(intent, shared)
        if (request == null) {
            finish()
            return
        }
        val source = request.text
        if (shared) {
            val open = Intent(this, MainActivity::class.java)
                .setAction(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, source)
            startActivity(open)
            finish()
            return
        }
        editable = request.editable
        val deps = dependencies()
        val writer = Writer(applicationContext, deps.engine(), deps.store())
        val draft = Draft(source, owner, mode)
        val session = ReviewSession(this, lifecycleScope, writer, draft, this, editable)
        review = session
        val panel = reviewView(session.state, session::action)
        val layout = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        )
        setContentView(FrameLayout(this).apply { addView(panel, layout) })
        session.begin(quick = false)
    }

    override suspend fun commit(text: String, answer: JSONObject, quick: Boolean): Outcome {
        if (!editable || isFinishing) return Outcome.Abort
        editable = false
        setResult(Activity.RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, text))
        finish()
        return Outcome.Returned
    }

    override fun reveal() = Unit

    override suspend fun undo() = false

    override fun close() = finish()

    override fun onDestroy() {
        review?.stop()
        review = null
        super.onDestroy()
    }
}
