package app.iris.designsystem

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.unit.dp
import kotlin.random.Random

private const val GRAIN_EDGE = 96
private const val MAX_DENSITY = 12
private const val ALPHA_SHIFT = 24
private const val GRAIN = """
    half4 main(float2 p) {
        float2 q = floor(p);
        float n = fract(52.982 * fract(dot(q, float2(0.06711056,0.00583715))));
        return half4(0.0, 0.0, 0.0, n * 0.045);
    }
"""

private val fiber by lazy {
    val rng = Random(GRAIN_EDGE)
    val pixels = IntArray(GRAIN_EDGE * GRAIN_EDGE) { rng.nextInt(MAX_DENSITY) shl ALPHA_SHIFT }
    Bitmap.createBitmap(pixels, GRAIN_EDGE, GRAIN_EDGE, Bitmap.Config.ARGB_8888)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun shader(): Shader = RuntimeShader(GRAIN)

fun Modifier.paperTexture(palette: Palette): Modifier = drawWithCache {
    val texture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        shader()
    } else {
        BitmapShader(fiber, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }
    val brush = ShaderBrush(texture)
    onDrawBehind {
        drawRect(palette.paper.canvas)
        drawRect(brush)
    }
}

internal fun Modifier.plate(color: Color, shadow: Color): Modifier = drawWithCache {
    val offset = Offset(1.5.dp.toPx(), 1.dp.toPx())
    val depth = Offset(3.dp.toPx(), 3.dp.toPx())
    val radius = CornerRadius(9.dp.toPx())
    onDrawBehind {
        drawRoundRect(shadow, topLeft = depth, size = size, cornerRadius = radius)
        drawRoundRect(color, topLeft = offset, size = size, cornerRadius = radius)
    }
}
