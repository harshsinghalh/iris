package app.iris.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Heading(label: String) {
    Text(
        label,
        fontFamily = Lettering.poster,
        fontSize = 28.sp,
        lineHeight = 32.sp,
        color = LocalPress.current.ink.primary
    )
}

@Composable
fun Note(label: String) {
    Text(
        label,
        fontFamily = Lettering.mono,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        color = LocalPress.current.ink.secondary
    )
}

@Composable
fun InkButton(label: String, enabled: Boolean = true, action: () -> Unit) {
    TextButton(
        enabled = enabled,
        onClick = action,
        modifier = Modifier.sizeIn(minHeight = 48.dp, minWidth = 48.dp)
    ) {
        Text(label, fontFamily = Lettering.mono, color = LocalPress.current.ink.primary)
    }
}

@Composable
fun Entry(label: String, value: String, lines: Int = 1, change: (String) -> Unit) {
    OutlinedTextField(
        value,
        change,
        modifier = Modifier.fillMaxWidth().background(LocalPress.current.paper.card),
        label = { Text(label, fontFamily = Lettering.mono) },
        minLines = lines,
        singleLine = lines == 1
    )
}

@Composable
fun Toggle(label: String, value: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(value, enabled = enabled, role = Role.Switch, onValueChange = change)
            .sizeIn(minHeight = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) { Note(label) }
        Switch(checked = value, onCheckedChange = null, enabled = enabled)
    }
}
