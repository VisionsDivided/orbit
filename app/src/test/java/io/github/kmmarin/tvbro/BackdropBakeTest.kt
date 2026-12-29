// Copyright 2026 The Orbit authors
// SPDX-License-Identifier: Apache-2.0
package io.github.kmmarin.tvbro

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import io.github.kmmarin.tvbro.ui.orbit5.BackdropBake
import io.github.kmmarin.tvbro.ui.orbit5.MeshColors
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropBakeTest {
    private val colors = MeshColors(Color(0xFF1B7FA3), Color(0xFFD8F3FF))
    private fun art() = Bitmap.createBitmap(960, 540, Bitmap.Config.ARGB_8888).also { it.eraseColor(0xFFFF0000.toInt()) }.asImageBitmap()

    @Test fun artworkSitsTopRightAndFadesOut() {
        val b = BackdropBake.paint(art(), colors, false, 1280, 720).asAndroidBitmap()
        fun red(x: Int, y: Int) = android.graphics.Color.red(b.getPixel(x, y))
        for (x in intArrayOf(0, 640, 1279)) for (y in intArrayOf(0, 360, 719)) assertEquals("opaque", 255, android.graphics.Color.alpha(b.getPixel(x, y)))
        assertTrue("artwork at full strength", red(1200, 250) > 240)
        assertTrue("none left of it", red(300, 250) < 60)
        assertTrue("fades in from the left", red(500, 250) in 20..200)
        assertTrue("gone at the bottom", red(1200, 640) < 60)
    }

    @Test fun noLineAtTheArtworksEdges() {
        for ((w, h) in listOf(1280 to 720, 1279 to 719, 576 to 1280)) {
            val b = BackdropBake.paint(art(), colors, false, w, h).asAndroidBitmap()
            fun red(x: Int, y: Int) = android.graphics.Color.red(b.getPixel(x, y))
            val e = (w * 0.26f).toInt()
            for (x in e - 3..e + 3) assertTrue("column $x of $w", kotlin.math.abs(red(x, h / 3) - red(x - 1, h / 3)) <= 6)
            val low = (h * 0.84f).toInt()
            for (y in low - 3..low + 3) assertTrue("row $y of $h", kotlin.math.abs(red(w * 4 / 5, y) - red(w * 4 / 5, y - 1)) <= 6)
        }
    }

    @Test fun paintedOnceAndNoLargerThanNeeded() = runBlocking {
        val size = IntSize(1920, 1080); val a = art()
        val one = BackdropBake.of("https://example.com/a.jpg", a, colors, false, size)
        assertEquals(1280, one.width); assertEquals(720, one.height)
        assertSame(one, BackdropBake.of("https://example.com/a.jpg", a, colors, false, size))
        val phone = BackdropBake.of(null, null, colors, true, IntSize(1080, 2400))
        assertEquals(1280, phone.height)
    }
}
