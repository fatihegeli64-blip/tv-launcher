package tv.dalga.launcher

import android.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class BackdropTest {
    /** Bembeyaz ya da sapsarı ikonlu uygulamada bile başlık ve saat okunmalı. */
    @Test fun `yazi alanlari en parlak ikonda bile okunur`() {
        val px = IntArray(BackdropPainter.W * BackdropPainter.H)
        for (p in Palette.all) for (light in intArrayOf(Color.WHITE, Color.YELLOW)) {
            val b = BackdropPainter.paint(p, IntArray(AppEntry.THUMB * AppEntry.THUMB) { light }, 12345)
            b.getPixels(px, 0, BackdropPainter.W, 0, 0, BackdropPainter.W, BackdropPainter.H)
            // Saat ve tarih, uygulama adı, alt satır: 960x540 sahnesinde (sol, üst, sağ, alt) ve en düşük karşıtlık.
            check(px, p, "tarih", 48, 34, 330, 62, p.muted, 4.5f)
            check(px, p, "ad", 48, 170, 548, 225, p.text, 3f)
            check(px, p, "alt satır", 48, 228, 420, 248, p.muted, 4.5f)
        }
    }

    private fun check(px: IntArray, p: Palette, what: String, l: Int, t: Int, r: Int, b: Int, ink: Int, min: Float) {
        var worst = 99f
        val k = BackdropPainter.W / 960f
        for (y in (t * k).toInt()..(b * k).toInt()) for (x in (l * k).toInt()..(r * k).toInt()) {
            val a = Color.luminance(ink); val c = Color.luminance(px[y * BackdropPainter.W + x])
            worst = minOf(worst, (maxOf(a, c) + .05f) / (minOf(a, c) + .05f))
        }
        assertTrue("${p.id} $what karşıtlık $worst < $min", worst >= min)
    }
}
