package app.iris.designsystem

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private const val PRESS_STIFFNESS = 1400f
private const val BLOOM_DAMPING = 0.84f
private const val BLOOM_STIFFNESS = 460f
private const val DISABLED = 0.52f

fun bloomSpring() = spring<Float>(dampingRatio = BLOOM_DAMPING, stiffness = BLOOM_STIFFNESS)

@Composable
fun Title(text: String, modifier: Modifier = Modifier) {
    val ink = LocalPress.current
    val ghost = with(LocalDensity.current) { Offset(1.5.dp.toPx(), 1.dp.toPx()) }
    Text(
        text = text,
        modifier = modifier,
        color = ink.ink.primary,
        style = TextStyle(
            fontFamily = Lettering.brush,
            fontSize = 42.sp,
            lineHeight = 46.sp,
            shadow = Shadow(ink.plate.pink, ghost, 0f)
        )
    )
}

@Composable
fun Stamp(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    action: () -> Unit
) {
    val ink = LocalPress.current
    val interactions = remember { MutableInteractionSource() }
    val down by interactions.collectIsPressedAsState()
    val distance by animateFloatAsState(
        targetValue = if (down) 1f else 0f,
        animationSpec = spring(dampingRatio = 1f, stiffness = PRESS_STIFFNESS),
        label = "Press"
    )
    val host = LocalView.current
    val shape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier.plate(ink.plate.pink, ink.paper.shadow).clickable(
            interactionSource = interactions,
            indication = null,
            enabled = enabled,
            role = Role.Button
        ) {
            val feedback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
            host.performHapticFeedback(feedback)
            action()
        }
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                translationX = 2.dp.toPx() * distance
                translationY = translationX
                alpha = if (enabled) 1f else DISABLED
            }.background(ink.plate.pink, shape).border(1.5.dp, ink.ink.primary, shape)
                .sizeIn(
                    minWidth = 48.dp,
                    minHeight = 48.dp
                ).padding(horizontal = 18.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                label,
                color = colors(Press.Paper).ink.primary,
                fontFamily = Lettering.mono,
                fontSize = 16.sp
            )
        }
    }
}
