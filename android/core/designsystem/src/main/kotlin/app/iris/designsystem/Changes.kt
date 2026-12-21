package app.iris.designsystem

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf

@Immutable
data class Change(val id: Int, val before: String, val after: String) {
    fun describe(rejected: Boolean): String = when {
        id == 0 -> before
        rejected -> "Kept $before"
        before.isEmpty() -> "Added $after"
        after.isEmpty() -> "Removed $before"
        else -> "Removed $before, added $after"
    }
}

@Immutable
data class Choices(
    val parts: PersistentList<Change> = persistentListOf(),
    val rejected: PersistentSet<Int> = persistentSetOf()
) {
    fun toggle(id: Int): Choices {
        if (id <= 0 || parts.none { it.id == id }) return this
        val next = if (id in rejected) rejected.remove(id) else rejected.add(id)
        return copy(rejected = next)
    }

    fun selected(): String = parts.joinToString("") {
        if (it.id == 0 || it.id in rejected) it.before else it.after
    }
}

private fun Choices.annotate(ink: Palette, toggle: (Int) -> Unit): AnnotatedString {
    val removed = SpanStyle(color = ink.plate.strike, textDecoration = TextDecoration.LineThrough)
    val added = SpanStyle(
        color = ink.ink.primary,
        background = ink.plate.wash,
        fontWeight = FontWeight.Bold,
        textDecoration = TextDecoration.Underline
    )
    val kept = SpanStyle(color = ink.plate.cobalt, textDecoration = TextDecoration.Underline)
    return buildAnnotatedString {
        parts.forEach { change ->
            if (change.id == 0) {
                append(change.before)
            } else {
                val link = LinkAnnotation.Clickable(change.id.toString()) { toggle(change.id) }
                withLink(link) {
                    if (change.id in rejected) {
                        withStyle(kept) { append(change.before.ifEmpty { "↶" }) }
                    } else {
                        withStyle(removed) { append(change.before) }
                        if (change.before.isNotEmpty() && change.after.isNotEmpty()) {
                            append('\u2009')
                        }
                        withStyle(added) { append(change.after) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun EditPreview(choices: Choices, toggle: (Int) -> Unit) {
    val palette = LocalPress.current
    val text = remember(choices, palette, toggle) { choices.annotate(palette, toggle) }
    val description = remember(choices) {
        choices.parts.joinToString(" ") { it.describe(it.id in choices.rejected) }
    }
    val actions = remember(choices, toggle) {
        choices.parts.filter { it.id != 0 }.map {
            val label = if (it.id in choices.rejected) "Restore change" else "Keep original"
            CustomAccessibilityAction("$label · ${it.describe(false)}") {
                toggle(it.id)
                true
            }
        }
    }
    Text(
        text,
        modifier = Modifier.semantics {
            contentDescription = description
            customActions = actions
        },
        fontFamily = Lettering.mono,
        fontSize = 17.sp,
        lineHeight = 27.sp,
        color = palette.ink.primary
    )
    Text(
        "Tap a change to keep the original. Tap again to restore the edit.",
        fontFamily = Lettering.note,
        color = palette.ink.secondary,
        fontSize = 18.sp
    )
}

@Composable
internal fun Bilingual(text: ReviewText) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 480.dp) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Language("Original", text.source, Modifier.weight(1f))
                Language("English", text.body.text, Modifier.weight(1f))
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Language("Original", text.source)
                Language("English", text.body.text)
            }
        }
    }
}

@Composable
private fun Language(label: String, body: String, modifier: Modifier = Modifier) {
    val colors = LocalPress.current
    Column(modifier) {
        Text(label, fontFamily = Lettering.brush, color = colors.plate.cobalt, fontSize = 23.sp)
        Text(
            body,
            modifier = Modifier.padding(top = 6.dp),
            fontFamily = Lettering.mono,
            color = colors.ink.primary,
            fontSize = 16.sp,
            lineHeight = 26.sp
        )
    }
}
