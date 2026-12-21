package app.iris.designsystem

import android.content.Context
import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

private const val PETALS = 6
private const val TURN = 360f

fun Context.petalView(
    tap: () -> Unit,
    quick: () -> Unit,
    drag: (Float, Float) -> Unit,
    snap: () -> Unit
): View = ComposeView(this).apply {
    setContent {
        IrisTheme {
            Petal(tap, quick, drag, snap)
        }
    }
}

@Composable
private fun Petal(
    tap: () -> Unit,
    quick: () -> Unit,
    drag: (Float, Float) -> Unit,
    snap: () -> Unit
) {
    val inks = LocalPress.current
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { open = true }
    val zoom by animateFloatAsState(if (open) 1f else 0f, bloomSpring(), label = "Open flower")
    val touch = Modifier.size(56.dp).graphicsLayer {
        scaleX = zoom
        scaleY = zoom
    }.semantics {
        role = Role.Button
        contentDescription = "Iris writing tools"
        onClick("Review and change tone") {
            tap()
            true
        }
        customActions = listOf(
            CustomAccessibilityAction("Quick fix") {
                quick()
                true
            }
        )
    }.pointerInput(tap, quick) {
        detectTapGestures(onTap = { tap() }, onDoubleTap = { quick() })
    }.pointerInput(drag, snap) {
        detectDragGestures(onDragEnd = snap, onDragCancel = snap) { change, delta ->
            change.consume()
            drag(delta.x, delta.y)
        }
    }
    Canvas(touch) {
        drawCircle(inks.paper.shadow, 24.dp.toPx(), center + Offset(1.dp.toPx(), 2.dp.toPx()))
        drawCircle(inks.paper.card, 23.dp.toPx())
        repeat(PETALS) {
            rotate(it * TURN / PETALS) {
                drawOval(
                    inks.plate.pink,
                    topLeft = center - Offset(7.dp.toPx(), 20.dp.toPx()),
                    size = Size(14.dp.toPx(), 20.dp.toPx())
                )
            }
        }
        drawCircle(inks.ink.primary, 6.dp.toPx())
        drawCircle(inks.paper.card, 2.dp.toPx())
    }
}
