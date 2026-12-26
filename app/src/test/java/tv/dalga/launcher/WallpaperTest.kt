package tv.dalga.launcher

import android.content.Context
import android.graphics.Color
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "tr-w960dp-h540dp-land-xhdpi")
class WallpaperTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()

    @Test fun `kimlikler tek, bilinmeyen kimlik dalgalara doner`() {
        assertEquals(Wallpaper.all.size, Wallpaper.all.map { it.id }.toSet().size)
        assertSame(Wallpaper.waves, Wallpaper.byId("silinmis"))
        assertSame(Wallpaper.waves, Prefs(ctx).wallpaper)
        assertTrue(Wallpaper.all.filter { it.photo != 0 }.all { !it.by.isNullOrEmpty() })
    }

    /** Her fotoğraf ve düz renkte, dört temanın hepsinde. */
    @Test fun `yazilar her arka planda okunur`() {
        val bad = ArrayList<String>()
        for (w in Wallpaper.all) {
            if (w === Wallpaper.waves) continue
            val b = if (w.photo != 0) Wallpaper.decode(ctx.resources, w.photo)!! else Wallpaper.flat(w)
            if (w.photo != 0) assertEquals(w.id, 1280 to 720, b.width to b.height)
            val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
            for (base in Palette.all) {
                val p = base.on(w)
                fun need(what: String, l: Int, t: Int, r: Int, bottom: Int, ink: Int, min: Float) {
                    val c = contrast(px, b.width, l, t, r, bottom, ink)
                    if (c < min) bad += "${w.id}/${p.id} $what %.2f < $min".format(c)
                }
                need("tarih", 48, 34, 330, 62, p.muted, 4.5f)
                need("ad", 48, 170, 580, 225, p.text, 4.5f)
                need("alt satır", 48, 228, 420, 248, p.muted, 4.5f)
                need("satır başlığı", 48, 425, 330, 455, p.text, 4.5f)
                need("ızgara adları", 48, 330, 912, 530, p.text, 3f)
            }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    /** Harf boyundaki (8x8) karelerin ortalaması; bir yıldız ya da şehir ışığı yazıyı okunmaz yapmaz. */
    private fun contrast(px: IntArray, wide: Int, l: Int, t: Int, r: Int, b: Int, ink: Int): Float {
        // Arka plan yüzde 5 büyük çizilir ve o kadar sola, yukarı kayabilir.
        val k = wide / 960f / 1.05f
        val a = Color.luminance(ink)
        var worst = 99f
        for (y in (t * k).toInt()..((b + 27) * k).toInt() - 8 step 4) for (x in (l * k).toInt()..((r + 48) * k).toInt() - 8 step 4) {
            var s = 0f
            for (j in 0 until 8 step 2) for (i in 0 until 8 step 2) s += Color.luminance(px[(y + j) * wide + x + i])
            worst = minOf(worst, (a + .05f) / (s / 16 + .05f))
        }
        return worst
    }

    @Test fun `fotograf odak degisince yeniden cizilmez, dalgalara donulebilir`() {
        val s = Stage()
        val photo = Wallpaper.byId("ridge")
        fun put(w: Wallpaper) { s.view.wallpaper = w; s.view.palette = Palette.all[0].on(w); s.settle() }
        val waves = shown(s)
        put(photo)
        val first = shown(s)
        assertEquals(1280, first.width)
        s.key(KEYCODE_DPAD_RIGHT, 3); s.settle()
        assertSame(first, shown(s))
        put(Wallpaper.byId("navy"))
        assertNotSame(first, shown(s))
        put(Wallpaper.waves)
        assertEquals(waves.width, shown(s).width)
    }

    private fun shown(s: Stage): android.graphics.Bitmap {
        val f = HomeView::class.java.getDeclaredField("backdrop").apply { isAccessible = true }
        return (f.get(s.view) as Backdrop).current!!.also { assertNotNull(it) }
    }

    @Test fun shots() {
        val s = Stage(watch = 6, shelf = 2)
        for (w in listOf("beach", "ridge", "plum").map(Wallpaper::byId)) {
            s.view.wallpaper = w
            s.view.palette = Palette.all[0].on(w)
            s.settle(); s.shot("d-${w.id}")
        }
        s.view.wallpaper = Wallpaper.byId("milkyway")
        s.view.palette = Palette.all[0].on(s.view.wallpaper)
        s.key(KEYCODE_DPAD_RIGHT, 3); s.settle(); s.shot("e1-iceriksiz")
        s.key(KEYCODE_DPAD_DOWN, 2); s.settle(); s.shot("e2-izgara")
        s.key(KEYCODE_BACK); s.settle()
        s.view.openSearch(s.entries.take(9)) {}
        s.settle(); s.shot("e3-arama")
    }
}
