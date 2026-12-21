package app.iris.onboarding

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import app.iris.designsystem.Heading
import app.iris.designsystem.InkButton
import app.iris.designsystem.Note
import app.iris.designsystem.Stamp
import app.iris.designsystem.Title
import app.iris.models.ModelAction
import app.iris.models.ModelPicker
import app.iris.models.Shelf

enum class Step { Enable, Model, Practice, Complete }
enum class SetupAction { Accessibility, Battery, Next, Previous }

@Immutable
data class Setup(
    val step: Step = Step.Enable,
    val menu: Boolean = false,
    val service: Boolean = false,
    val manufacturer: String = ""
)

fun Step.next(hasModel: Boolean): Step = when (this) {
    Step.Enable -> Step.Model
    Step.Model -> if (hasModel) Step.Practice else Step.Model
    Step.Practice -> Step.Complete
    Step.Complete -> Step.Complete
}

const val PRACTICE =
    "Kal mai @Asha se mila. She go to school every day. See https://example.org/iris"

@Composable
fun GuidedSetup(
    state: Setup,
    shelf: Shelf,
    setup: (SetupAction) -> Unit,
    command: (ModelAction) -> Unit,
    practice: @Composable () -> Unit
) {
    when (state.step) {
        Step.Enable -> Enable(state, setup)
        Step.Model -> {
            Title("2 / 3")
            Heading("Pick an offline model")
            Note("One download from Hugging Face. Your writing stays here.")
            ModelPicker(shelf, command)
            Stamp("Try a sentence", enabled = shelf.models.any { it.installed }) {
                setup(SetupAction.Next)
            }
        }
        Step.Practice -> {
            Title("3 / 3")
            Note("Tap Fix. Check that the mention and link stay intact, then try Replace and Undo.")
            practice()
            Stamp("Finish setup") { setup(SetupAction.Next) }
        }
        Step.Complete -> practice()
    }
    if (state.step == Step.Model || state.step == Step.Practice) {
        InkButton("Previous step") { setup(SetupAction.Previous) }
    }
}

@Composable
private fun Enable(state: Setup, setup: (SetupAction) -> Unit) {
    Title("1 / 3")
    Heading("Write wherever you are")
    Note("Select text in a compatible app. Choose Iris Fix or Iris Tone in its selection menu.")
    Note(if (state.menu) "Both menu actions verified." else "Selection menu actions unavailable.")
    Heading("Optional floating flower")
    Note("Accessibility lets Iris read a focused editor after a tap and replace text on request.")
    Note("Double-tap for a small fix. Password fields and excluded apps are blocked.")
    val status = if (state.service) "Manage accessibility" else "Open accessibility settings"
    InkButton(status) { setup(SetupAction.Accessibility) }
    Note(
        "If ${state.manufacturer} stops the flower, allow Iris background use in battery settings."
    )
    InkButton("Battery settings") { setup(SetupAction.Battery) }
    Stamp("Choose a model") { setup(SetupAction.Next) }
}
