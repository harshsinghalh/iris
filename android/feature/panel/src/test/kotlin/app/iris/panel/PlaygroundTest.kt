package app.iris.panel

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import app.iris.designsystem.Action
import app.iris.designsystem.IrisTheme
import app.iris.designsystem.ReviewState
import app.iris.designsystem.ReviewText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w840dp-h840dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlaygroundTest {
    @Test fun physicalKeyboardStartsOnlyNonemptyDrafts() = runComposeUiTest {
        val runs = mutableListOf<String>()
        val state = mutableStateOf(Writing())
        setContent { IrisTheme { Playground(state.value, {}, runs::add) { _, _ -> } } }
        val editor = onNodeWithText("Your text")
        editor.performClick().performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.I) } }
        runOnIdle {
            assertTrue(runs.isEmpty())
            state.value = Writing(draft = "She go home.")
        }
        editor.performKeyInput {
            withKeyDown(Key.AltLeft) {
                pressKey(Key.I)
                withKeyDown(Key.CtrlLeft) { pressKey(Key.G) }
            }
        }
        runOnIdle { assertEquals(listOf("fix", "fix"), runs) }
    }

    @Test fun enterRequiresAnEditableReadyReview() = runComposeUiTest {
        val events = mutableListOf<Action>()
        val text = ReviewText("She go home.")
        val review = ReviewState(text, ready = true)
        val state = mutableStateOf(Writing(text.source, review))
        setContent {
            IrisTheme { Playground(state.value, {}, {}) { action, _ -> events.add(action) } }
        }
        val editor = onNodeWithText("Your text")
        editor.performClick().performKeyInput { pressKey(Key.Enter) }
        runOnIdle {
            assertTrue(events.isEmpty())
            state.value = state.value.copy(review = review.copy(editable = true, busy = true))
        }
        editor.performKeyInput { pressKey(Key.Enter) }
        runOnIdle {
            assertTrue(events.isEmpty())
            state.value = state.value.copy(review = review.copy(editable = true))
        }
        editor.performKeyInput {
            pressKey(Key.Enter)
            pressKey(Key.Escape)
        }
        runOnIdle { assertEquals(listOf(Action.Replace, Action.Close), events) }
    }
}
