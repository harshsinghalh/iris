package app.iris.overlay

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import app.iris.designsystem.Press
import app.iris.designsystem.colors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal suspend fun formatAnswer(context: Context, result: JSONObject): AnnotatedString =
    withContext(Dispatchers.Default) {
        val config = context.resources.configuration
        val mask = config.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val night = mask == Configuration.UI_MODE_NIGHT_YES
        val palette = colors(if (night) Press.Dark else Press.Paper)
        val added = SpanStyle(
            color = palette.plate.pink,
            background = palette.plate.wash,
            fontWeight = FontWeight.Bold
        )
        val removed = SpanStyle(
            color = palette.plate.strike,
            textDecoration = TextDecoration.LineThrough
        )
        val verdict = result.getJSONObject("verdict")
        if (result.getBoolean("translated")) {
            return@withContext AnnotatedString(verdict.getString("text"))
        }
        val parts = verdict.getJSONArray("segments")
        buildAnnotatedString {
            repeat(parts.length()) { index ->
                val item = parts.getJSONObject(index)
                val text = item.getString("text")
                when (item.getString("kind")) {
                    "added" -> withStyle(added) { append(text) }
                    "removed" -> withStyle(removed) { append(text) }
                    else -> append(text)
                }
            }
        }
    }
