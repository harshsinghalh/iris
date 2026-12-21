package app.iris.models

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import app.iris.designsystem.IrisTheme
import kotlinx.collections.immutable.persistentListOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelPickerTest {
    private val tiny = ModelItem("tiny", "Tiny", "471 MB", installed = true)

    @Test fun removalNeedsAnExplicitConfirmation() = runComposeUiTest {
        val events = mutableListOf<ModelAction>()
        val shelf = Shelf(persistentListOf(tiny), selected = tiny.id)
        setContent { IrisTheme { Column { ModelPicker(shelf, events::add) } } }
        onNodeWithText("Use model").assertDoesNotExist()
        onNodeWithText("Delete").performClick()
        onNodeWithText("Keep").performClick()
        onNodeWithText("Confirm deletion").assertDoesNotExist()
        runOnIdle { assertTrue(events.isEmpty()) }
        onNodeWithText("Delete").performClick()
        onNodeWithText("Confirm deletion").performClick()
        runOnIdle { assertEquals(ModelAction(Command.Delete, tiny.id), events.single()) }
    }

    @Test fun interruptedFileHasResumeAndDiscardActions() = runComposeUiTest {
        val events = mutableListOf<ModelAction>()
        val partial = tiny.copy(installed = false, partial = true)
        val shelf = Shelf(persistentListOf(partial))
        setContent { IrisTheme { Column { ModelPicker(shelf, events::add) } } }
        onNodeWithText("Use model").assertDoesNotExist()
        onNodeWithText("Resume").performClick()
        onNodeWithText("Discard partial").performClick()
        runOnIdle {
            val expected = listOf(Command.Download, Command.Cancel).map { ModelAction(it, tiny.id) }
            assertEquals(expected, events)
        }
    }

    @Test fun emptyShelfBlocksAccelerationAndEviction() = runComposeUiTest {
        val events = mutableListOf<ModelAction>()
        setContent { IrisTheme { Column { Models(Shelf(), events::add) { _, _ -> } } } }
        onNodeWithText("Free memory now").assertIsNotEnabled()
        onNodeWithText("Vulkan acceleration").assertIsNotEnabled()
        runOnIdle { assertTrue(events.isEmpty()) }
    }
}
