package app.iris.settings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import app.iris.apps.Profile
import app.iris.apps.Profiles
import app.iris.designsystem.IrisTheme
import app.iris.designsystem.Press
import app.iris.onboarding.Setup
import app.iris.onboarding.Step
import app.iris.panel.Writing
import app.iris.words.WordEdit
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotebookTest {
    @get:Rule val ui = createComposeRule()
    private val complete = Home(ready = true, setup = Setup(step = Step.Complete))

    @Test fun storageConsentAndProtectedApp() {
        val app = Profile("com.x8bit.bitwarden", "Bitwarden", true, true, "fix")
        val profiles = Profiles(persistentListOf(app))
        val screen = mutableStateOf(complete.copy(profiles = profiles, page = Page.Apps))
        ui.setContent { IrisTheme(Press.Paper) { Notebook(screen.value) {} } }
        ui.onNodeWithText("Always excluded · Bitwarden").assertIsOn().assertIsNotEnabled()
        ui.runOnIdle { screen.value = complete.copy(page = Page.Settings) }
        ui.onNodeWithText("Off · On-device model").performScrollTo().assertExists()
        ui.onNodeWithText("Enable for Playground").assertIsNotEnabled()
    }

    @Test fun editAndSaveWord() {
        val events = mutableListOf<UiEvent>()
        ui.setContent {
            IrisTheme(Press.Dark) { Notebook(complete.copy(page = Page.Words), events::add) }
        }
        ui.onNodeWithText("New word or phrase").performTextInput("Iris")
        ui.onNodeWithText("Match exact case").assertIsOff().performClick()
        ui.onNodeWithText("Save word").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(UiEvent.Word(WordEdit.Save("", "Iris", true)), events.single())
        }
    }

    @Test fun playgroundAndSetup() {
        val events = mutableListOf<UiEvent>()
        val screen = mutableStateOf(complete.copy(writing = Writing(draft = "She go home.")))
        ui.setContent { IrisTheme(Press.Oled) { Notebook(screen.value, events::add) } }
        ui.onNodeWithText("Fix").performScrollTo().performClick()
        ui.runOnIdle {
            assertEquals(UiEvent.Run("fix"), events.single())
            screen.value = complete.copy(setup = Setup(step = Step.Model))
        }
        ui.onNodeWithText("Try a sentence").assertIsNotEnabled()
    }
}
