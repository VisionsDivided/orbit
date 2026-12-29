// Copyright 2026 The Orbit authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro.ui.orbit5

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What a page's backdrop shows: the focused title's artwork and, when the catalog has them, its two colours. */
@Immutable
data class BackdropSpec(val image: String?, val colors: List<String>? = null)

/**
 * Finished backdrops: mesh, artwork, mask and vignette painted once into one picture. Drawing them live cost four
 * full-screen gradients, a saved layer and three scrims in every frame of every animation (22 ms of a Sony BRAVIA's
 * GPU time per frame), while the picture only changes with the title.
 */
internal object BackdropBake {
    /** Longest side, px. The artwork is decoded 960 px wide and fills 74% of the width, so nothing is lost. */
    private const val LONG = 1280
    private data class Key(val image: String?, val colors: MeshColors, val dim: Boolean, val w: Int, val h: Int)
    private val cache = object : android.util.LruCache<Key, ImageBitmap>(16 * 1024) {
        override fun sizeOf(key: Key, value: ImageBitmap) = value.width * value.height * 4 / 1024
    }

    private fun key(image: String?, colors: MeshColors, dim: Boolean, size: IntSize): Key {
        val f = (LONG.toFloat() / maxOf(size.width, size.height)).coerceAtMost(1f)
        return Key(image, colors, dim, (size.width * f).toInt().coerceAtLeast(1), (size.height * f).toInt().coerceAtLeast(1))
    }

    fun cached(image: String?, colors: MeshColors, dim: Boolean, size: IntSize): ImageBitmap? = cache.get(key(image, colors, dim, size))

    /** [url] names [art] in the cache; pass null for both when there is no artwork. */
    suspend fun of(url: String?, art: ImageBitmap?, colors: MeshColors, dim: Boolean, size: IntSize): ImageBitmap {
        val k = key(url, colors, dim, size)
        return cache.get(k) ?: withContext(Dispatchers.Default) {
            paint(art, colors, dim, k.w, k.h).also { it.asAndroidBitmap().prepareToDraw(); cache.put(k, it) }
        }
    }

    internal fun paint(art: ImageBitmap?, colors: MeshColors, dim: Boolean, w: Int, h: Int): ImageBitmap {
        val out = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(out), Size(w.toFloat(), h.toFloat())) {
            drawRect(O5.Bg)
            drawMesh(colors)
            if (art != null) drawArt(art)
            drawVignette(dim)
        }
        return out
    }
}

/**
 * The colour-matched backdrop of every direction-5 page (spec section 6): mesh in the title's colours, the artwork
 * top right fading into it, then the vignette. A new [spec] waits [settleMs] (focus moving quickly through a row
 * changes nothing), loads, is painted once ([BackdropBake]), then fades in over the last one. No blur.
 *
 * [spec] null shows the Orbit mesh alone. [dim] is the stronger bottom scrim of text-heavy pages (the guide).
 */
@Composable
fun CinematicBackdrop(spec: BackdropSpec?, modifier: Modifier = Modifier, dim: Boolean = false, settleMs: Long = 250, empty: MeshColors = MeshColors.Orbit) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var under by remember { mutableStateOf<ImageBitmap?>(null) }
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(spec, size, dim) {
        if (size.width <= 0 || size.height <= 0) return@LaunchedEffect
        if (shown != null) delay(settleMs)
        val url = spec?.image?.takeIf { it.isNotEmpty() }
        val art = url?.let { io.github.kmmarin.tvbro.ui.Logos.load(it, ImgSize.BACKDROP)?.asImageBitmap() }
        val colors = TitleColors.of(spec?.image, spec?.colors) ?: if (spec?.image == null) empty else MeshColors.Neutral
        val next = BackdropBake.of(url.takeIf { art != null }, art, colors, dim, size)
        if (next === shown) return@LaunchedEffect
        fade.snapTo(0f)
        under = shown; shown = next
    }
    // on its own, so a focus move during the fade does not leave it half-way
    LaunchedEffect(shown) {
        if (shown == null) return@LaunchedEffect
        fade.animateTo(1f, tween(if (under == null) 300 else 900, easing = FastOutSlowInEasing))
        under = null
    }
    Box(modifier.background(O5.Bg).onSizeChanged { size = it }.drawBehind {
        val to = IntSize(this.size.width.toInt(), this.size.height.toInt())
        under?.let { drawImage(it, dstSize = to) }
        shown?.let { drawImage(it, dstSize = to, alpha = fade.value) }
    })
}

/** A resolved backdrop without loading or cross-fade (previews, tests): mesh, artwork and vignette. */
@Composable
fun BackdropStill(image: ImageBitmap?, colors: MeshColors, modifier: Modifier = Modifier, dim: Boolean = false) {
    Box(modifier.background(O5.Bg)) {
        BackdropLayer(image, colors)
        Box(Modifier.fillMaxSize().drawBehind { drawVignette(dim) })
    }
}

@Composable
private fun BackdropLayer(image: ImageBitmap?, colors: MeshColors) {
    Box(Modifier.fillMaxSize().drawBehind { drawMesh(colors); if (image != null) drawArt(image) })
}

/** Draws an elliptical radial gradient (CSS `radial-gradient(rx ry at cx cy, color, transparent stop)`). */
private fun DrawScope.ellipse(rx: Float, ry: Float, cx: Float, cy: Float, brush: Brush) {
    withTransform({ scale(1f, ry / rx, Offset(cx, cy)) }) {
        drawRect(brush, topLeft = Offset(cx - rx, cy - rx), size = Size(2 * rx, 2 * rx))
    }
}

private fun radial(c: Color, alpha: Float, cx: Float, cy: Float, r: Float, stop: Float) =
    Brush.radialGradient(0f to c.copy(alpha = alpha), stop to c.copy(alpha = 0f), center = Offset(cx, cy), radius = r)

/** The four-gradient mesh of spec section 6, bottom layer first. */
private fun DrawScope.drawMesh(c: MeshColors) {
    val w = size.width; val h = size.height
    drawRect(c.mb)
    clipRect {
        ellipse(0.60f * w, 0.60f * h, w, h, radial(c.m2, 0.16f, w, h, 0.60f * w, 0.70f))
        ellipse(0.60f * w, 0.55f * h, 0f, 0f, radial(c.m1, 0.40f, 0f, 0f, 0.60f * w, 0.70f))
        ellipse(0.55f * w, 0.65f * h, 0f, h, radial(c.m2, 0.22f, 0f, h, 0.55f * w, 0.72f))
        ellipse(0.72f * w, 0.82f * h, w, 0f, radial(c.m1, 0.88f, w, 0f, 0.72f * w, 0.70f))
    }
}

/**
 * The artwork in the top right (74% x 84%), cropped to fill from its top right corner, with its mask: two linear
 * fades, no ellipse and no rounded edge (owner feedback 2026-11-14: the curved cut looked hard). The left edge fades
 * in over 40% of the width, the bottom fades out over the last 35% of the height.
 */
private fun DrawScope.drawArt(image: ImageBitmap) {
    // whole pixels: a column the picture covers but the mask only partly does shows as a line down the page
    val x = kotlin.math.floor(size.width * 0.26f); val h = kotlin.math.floor(size.height * 0.84f)
    val w = size.width - x
    val k = maxOf(w / image.width, h / image.height)
    val sw = (w / k).toInt().coerceIn(1, image.width); val sh = (h / k).toInt().coerceIn(1, image.height)
    drawIntoCanvas { it.saveLayer(Rect(x, 0f, size.width, h), Paint()) }
    drawImage(
        image, srcOffset = IntOffset(image.width - sw, 0), srcSize = IntSize(sw, sh),
        dstOffset = IntOffset(x.toInt(), 0), dstSize = IntSize(w.toInt(), h.toInt()),
    )
    val at = Offset(x, 0f); val area = Size(w, h)
    drawRect(Brush.horizontalGradient(0f to Color.Transparent, 0.40f to Color.Black, startX = x, endX = size.width), at, area, blendMode = BlendMode.DstIn)
    drawRect(Brush.verticalGradient(0.65f to Color.Black, 1f to Color.Transparent, startY = 0f, endY = h), at, area, blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }
}

/** Left and bottom vignette plus the top-bar scrim (spec section 6, layer 3). */
private fun DrawScope.drawVignette(dim: Boolean) {
    val h = size.height
    drawRect(
        if (dim) Brush.horizontalGradient(0f to Color(0x80000000), 0.60f to Color.Transparent)
        else Brush.horizontalGradient(0f to Color(0x80000000), 0.45f to Color(0x29000000), 0.70f to Color.Transparent)
    )
    drawRect(
        if (dim) Brush.verticalGradient(0.28f to Color.Transparent, 0.52f to Color(0xB804050A), 1f to Color(0xE604050A), startY = 0f, endY = h)
        else Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0x8C000000), startY = 0f, endY = h)
    )
    drawRect(topScrim(h))
}

/** `linear-gradient(180deg, rgba(0,0,0,.5), transparent 16%)`: keeps the top bar legible on any artwork. */
fun topScrim(h: Float): Brush = Brush.verticalGradient(0f to Color(0x80000000), 0.16f to Color.Transparent, startY = 0f, endY = h)
