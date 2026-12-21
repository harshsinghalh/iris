package app.iris.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import app.iris.designsystem.Change
import app.iris.designsystem.Choices
import app.iris.designsystem.IrisTheme
import app.iris.designsystem.LocalPress
import app.iris.designsystem.Press
import app.iris.designsystem.ReviewCard
import app.iris.designsystem.ReviewState
import app.iris.designsystem.ReviewText
import app.iris.designsystem.paperTexture
import app.iris.models.ModelItem
import app.iris.models.Shelf
import app.iris.onboarding.Setup
import app.iris.onboarding.Step
import app.iris.panel.Writing
import app.iris.words.WordBook
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private enum class Sheet { Setup, Review, Translation, Words, Tones, Models }

private const val HINGE = 26

private fun review(translation: Boolean): ReviewState {
    val edits = persistentListOf(
        Change(0, "we ", "we "),
        Change(1, "was", "were"),
        Change(0, " in the room", " in the room")
    )
    val text = if (translation) {
        ReviewText(
            "Kal main @Asha se mila.",
            AnnotatedString("I met @Asha yesterday."),
            "English translation",
            translation = true
        )
    } else {
        ReviewText("we was in the room", status = "1 word changed", choices = Choices(edits))
    }
    val modes = persistentMapOf(
        "fix" to "Fix",
        "professional" to "Professional",
        "friendly" to "Friendly",
        "shorter" to "Shorter",
        "clearer" to "Clearer",
        "funny" to "Funny"
    )
    return ReviewState(text, modes, editable = true, ready = true)
}

private fun fixture(sheet: Sheet, hinge: Int): Home {
    val ready = Home(ready = true, setup = Setup(Step.Complete))
    val words = WordBook(persistentMapOf("Iris" to "true", "QA-71" to "false"))
    val tiny = ModelItem("tiny", "Tiny", "471 MB", true, recommended = true)
    val models = Shelf(persistentListOf(tiny), "tiny", "12 GB", "tiny", "App memory · 311 MB PSS")
    return when (sheet) {
        Sheet.Setup -> Home(ready = true, setup = Setup(menu = true, manufacturer = "Android"))
        Sheet.Review, Sheet.Translation -> {
            val result = review(sheet == Sheet.Translation)
            ready.copy(writing = Writing(result.text.source, result, hinge = hinge))
        }
        Sheet.Words -> ready.copy(page = Page.Words, book = words)
        Sheet.Tones -> ready.copy(page = Page.Tones)
        Sheet.Models -> ready.copy(page = Page.Models, shelf = models)
    }
}

@Composable
private fun Sample(sheet: Sheet, theme: Press, folder: String) {
    val rtl = folder == "arabic"
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val density = Density(LocalDensity.current.density, fontScale = if (rtl) 2f else 1f)
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalLayoutDirection provides direction
    ) {
        IrisTheme(theme) {
            val compact = folder != "fold" && folder != "desktop"
            if (sheet == Sheet.Review || (compact && sheet == Sheet.Translation)) {
                Box(
                    Modifier.fillMaxSize().paperTexture(LocalPress.current),
                    contentAlignment = Alignment.BottomCenter
                ) { ReviewCard(review(sheet == Sheet.Translation)) { _, _ -> } }
            } else {
                val gap = if (folder == "fold") HINGE else 0
                Notebook(fixture(sheet, gap)) {}
            }
        }
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VisualMatrixTest {
    private fun capture(folder: String, theme: Press) = runComposeUiTest {
        val root = File(checkNotNull(System.getProperty("iris.snapshots")), folder)
        val current = mutableStateOf(Sheet.Setup)
        setContent { key(current.value) { Sample(current.value, theme, folder) } }
        for (sheet in Sheet.entries) {
            runOnIdle { current.value = sheet }
            waitForIdle()
            if (sheet == Sheet.Translation) {
                onNodeWithText("I met @Asha yesterday.").assertIsDisplayed()
            }
            if (sheet == Sheet.Review) onNodeWithText("1 word changed").assertIsDisplayed()
            onRoot().captureRoboImage(File(root, "${sheet.name}.png").path)
        }
    }

    @Test fun paperPhone() = capture("paper", Press.Paper)

    @Test fun darkPhone() = capture("dark", Press.Dark)

    @Test fun oledPhone() = capture("oled", Press.Oled)

    @Test
    @Config(qualifiers = "w840dp-h840dp-mdpi")
    fun foldingDevice() = capture("fold", Press.Paper)

    @Test
    @Config(qualifiers = "w1280dp-h800dp-mdpi")
    fun desktop() = capture("desktop", Press.Dark)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w360dp-h800dp-mdpi")
    fun arabicLargeText() = capture("arabic", Press.Paper)
}
