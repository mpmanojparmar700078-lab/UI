package com.uiagent.mobile.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas

private val BgBase = Color(0xFF090D18)
private val BgDepth = Color(0xFF0C0F20)
private val BgBottom = Color(0xFF070A12)

// --glow-teal: rgba(14, 78, 94, 0.72) -> rgba(12, 64, 78, 0.24) -> transparent
private val GlowTealStops = arrayOf(
    0.00f to Color(0xB80E4E5E),
    0.48f to Color(0x3D0C404E),
    0.78f to Color.Transparent,
)

// --glow-indigo: rgba(46, 31, 102, 0.68) -> rgba(36, 25, 81, 0.22) -> transparent
private val GlowIndigoStops = arrayOf(
    0.00f to Color(0xAD2E1F66),
    0.50f to Color(0x38241951),
    0.80f to Color.Transparent,
)

// --glow-teal-soft: rgba(15, 58, 76, 0.48) -> rgba(15, 54, 71, 0.18) -> transparent
private val GlowTealSoftStops = arrayOf(
    0.00f to Color(0x7A0F3A4C),
    0.50f to Color(0x2E0F3647),
    0.80f to Color.Transparent,
)

// --glow-indigo-soft: rgba(38, 28, 81, 0.46) -> rgba(38, 28, 81, 0.18) -> transparent
private val GlowIndigoSoftStops = arrayOf(
    0.00f to Color(0x75261C51),
    0.52f to Color(0x2E261C51),
    0.82f to Color.Transparent,
)

// Edge vignette: transparent 42% -> rgba(4, 6, 12, 0.52) 100%
private val VignetteStops = arrayOf(
    0.00f to Color.Transparent,
    0.42f to Color.Transparent,
    1.00f to Color(0x8504060C),
)

@Composable
fun AmbientDarkMeshBackground(modifier: Modifier = Modifier) {
    val grainPaint = remember {
        val bitmap = createFilmGrainBitmap(sizePx = 160)
        val shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        android.graphics.Paint().apply {
            isAntiAlias = false
            this.shader = shader
            alpha = (0.035f * 255f).toInt().coerceIn(0, 255)
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Base vertical linear gradient: #0c0f20 0% -> #090d18 52% -> #070a12 100%
        drawRect(
            brush = Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to BgDepth,
                    0.52f to BgBase,
                    1.00f to BgBottom,
                ),
                startY = 0f,
                endY = h,
            )
        )

        // Elliptical glow 1: 68% x 46% at (14%, 18%)
        drawEllipticalGlow(
            center = Offset(w * 0.14f, h * 0.18f),
            radiusX = w * 0.68f,
            radiusY = h * 0.46f,
            colorStops = GlowTealStops,
        )

        // Elliptical glow 2: 62% x 44% at (88%, 16%)
        drawEllipticalGlow(
            center = Offset(w * 0.88f, h * 0.16f),
            radiusX = w * 0.62f,
            radiusY = h * 0.44f,
            colorStops = GlowIndigoStops,
        )

        // Elliptical glow 3: 70% x 48% at (18%, 84%)
        drawEllipticalGlow(
            center = Offset(w * 0.18f, h * 0.84f),
            radiusX = w * 0.70f,
            radiusY = h * 0.48f,
            colorStops = GlowTealSoftStops,
        )

        // Elliptical glow 4: 64% x 46% at (84%, 82%)
        drawEllipticalGlow(
            center = Offset(w * 0.84f, h * 0.82f),
            radiusX = w * 0.64f,
            radiusY = h * 0.46f,
            colorStops = GlowIndigoSoftStops,
        )

        // Subtle tiled film grain (::before) to eliminate circular color banding
        drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawRect(0f, 0f, w, h, grainPaint)
        }

        // Edge vignette (::after) for crisp text contrast
        val vignetteRadius = maxOf(w, h) * 0.72f
        drawRect(
            brush = Brush.radialGradient(
                colorStops = VignetteStops,
                center = Offset(w * 0.5f, h * 0.5f),
                radius = vignetteRadius,
            )
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawEllipticalGlow(
    center: Offset,
    radiusX: Float,
    radiusY: Float,
    colorStops: Array<Pair<Float, Color>>,
) {
    if (radiusX <= 0f || radiusY <= 0f) return
    val scaleY = radiusY / radiusX
    scale(scaleX = 1f, scaleY = scaleY, pivot = center) {
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = colorStops,
                center = center,
                radius = radiusX,
            ),
            radius = radiusX,
            center = center,
        )
    }
}

private fun createFilmGrainBitmap(sizePx: Int): Bitmap {
    val pixels = IntArray(sizePx * sizePx)
    var seed = 0x5A17C3E1
    for (i in pixels.indices) {
        // Deterministic xorshift32 for subtle monochromatic film grain
        seed = seed xor (seed shl 13)
        seed = seed xor (seed ushr 17)
        seed = seed xor (seed shl 5)
        val luma = seed and 0xFF
        pixels[i] = (0xFF shl 24) or (luma shl 16) or (luma shl 8) or luma
    }
    return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
}
