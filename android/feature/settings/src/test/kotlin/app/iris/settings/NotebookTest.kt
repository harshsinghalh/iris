package app.iris.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import app.iris.apps.Profile
import app.iris.apps.Profiles
import app.iris.designsystem.Action
import app.iris.designsystem.IrisTheme
import app.iris.designsystem.Press
import app.iris.designsystem.ReviewState
import app.iris.designsystem.ReviewText
import app.iris.models.Command
import app.iris.models.ModelAction
import app.iris.models.ModelItem
import app.iris.models.Shelf
import app.iris.onboarding.Setup
import app.iris.onboarding.Step
import app.iris.panel.Writing
import app.iris.tones.RuleEdit
import app.iris.tones.Tone
import app.iris.words.WordEdit
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotebookTest {
    private val complete = Home(ready = true, setup = Setup(step = Step.Complete))

    @Test fun storageConsentAndProtectedApp() = runComposeUiTest {
        val app = Profile("com.x8bit.bitwarden", "Bitwarden", true, true, "fix")
        val profiles = Profiles(persistentListOf(app))
        val screen = mutableStateOf(complete.copy(profiles = profiles, page = Page.Apps))
        setContent { IrisTheme(Press.Paper) { Notebook(screen.value) {} } }
        onNodeWithText("Always excluded · Bitwarden").assertIsOn().assertIsNotEnabled()
        runOnIdle { screen.value = complete.copy(page = Page.Settings) }
        onNodeWithText("Off · On-device model").performScrollTo().assertExists()
        onNodeWithText("Enable for Playground").assertIsNotEnabled()
    }

    @Test fun editAndSaveWord() = runComposeUiTest {
        val events = mutableListOf<UiEvent>()
        setContent {
            IrisTheme(Press.Dark) { Notebook(complete.copy(page = Page.Words), events::add) }
        }
        onNodeWithText("New word or phrase").performTextInput("Iris")
        onNodeWithText("Match exact case").assertIsOff().performClick()
        onNodeWithText("Save word").performScrollTo().performClick()
        runOnIdle {
            assertEquals(UiEvent.Word(WordEdit.Save("", "Iris", true)), events.single())
        }
    }

    @Test fun newToneRequiresBothFields() = runComposeUiTest {
        val events = mutableListOf<UiEvent>()
        setContent {
            IrisTheme(Press.Paper) { Notebook(complete.copy(page = Page.Tones), events::add) }
        }
        onNodeWithText("Tone name").performTextInput("Concise")
        onNodeWithText("Save tone").assertIsNotEnabled()
        onNodeWithText("Writing instructions").performTextInput("Keep it brief.")
        onNodeWithText("Save tone").performScrollTo().performClick()
        runOnIdle {
            val tone = Tone("", "Concise", "Keep it brief.")
            assertEquals(UiEvent.Rule(RuleEdit.ToneChange(tone)), events.single())
        }
    }

    @Test fun runningDownloadAllowsPause() = runComposeUiTest {
        val events = mutableListOf<UiEvent>()
        val item = ModelItem("tiny", "Tiny", "471 MB", installed = false, progress = 30)
        val shelf = Shelf(models = persistentListOf(item))
        setContent {
            IrisTheme(Press.Dark) {
                Notebook(complete.copy(page = Page.Models, shelf = shelf), events::add)
            }
        }
        onNodeWithText("Pause").performScrollTo().performClick()
        runOnIdle {
            assertEquals(UiEvent.Model(ModelAction(Command.Pause, "tiny")), events.single())
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun translationCanBeCopiedButNotAppliedToReadOnlyText() = runComposeUiTest {
        val events = mutableListOf<UiEvent>()
        val text = ReviewText("नमस्ते", AnnotatedString("Hello"), translation = true)
        val review = ReviewState(text, ready = true)
        val input = Writing(draft = text.source, review = review)
        setContent {
            IrisTheme(Press.Paper) { Notebook(complete.copy(writing = input), events::add) }
        }
        onNodeWithText("Original").assertExists()
        onNodeWithText("English").assertExists()
        onNodeWithText("Replace").assertDoesNotExist()
        onNodeWithText("Copy").performScrollTo().performClick()
        runOnIdle {
            assertEquals(UiEvent.Review(Action.Copy, ""), events.single())
        }
    }

    @Test fun playgroundAndSetup() = runComposeUiTest {
        val events = mutableListOf<UiEvent>()
        val screen = mutableStateOf(complete.copy(writing = Writing(draft = "She go home.")))
        setContent { IrisTheme(Press.Oled) { Notebook(screen.value, events::add) } }
        onNodeWithText("Fix").performScrollTo().performClick()
        runOnIdle {
            assertEquals(UiEvent.Run("fix"), events.single())
            screen.value = complete.copy(setup = Setup(step = Step.Model))
        }
        onNodeWithText("Try a sentence").assertIsNotEnabled()
    }
}
