package tv.dalga.launcher

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_MENU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.dalga.launcher.HomeView.Section

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "tr-w960dp-h540dp-land-xhdpi")
class HomeViewTest {
    @Test fun `bolumler arasinda yukari asagi gezilir`() {
        val s = Stage()
        assertEquals(Section.DOCK, s.view.section)
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.INPUTS, s.view.section)
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.GRID, s.view.section)
        s.key(KEYCODE_DPAD_UP, 3); assertEquals(Section.TOP, s.view.section)
        s.key(KEYCODE_BACK); assertEquals(Section.DOCK, s.view.section)
    }

    @Test fun `giris yoksa satir atlanir`() {
        val s = Stage(inputs = 0)
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.GRID, s.view.section)
        s.key(KEYCODE_DPAD_UP); assertEquals(Section.DOCK, s.view.section)
    }

    @Test fun `tamam odaktaki uygulamayi acar`() {
        val s = Stage()
        s.key(KEYCODE_DPAD_RIGHT, 2)
        s.key(KEYCODE_DPAD_CENTER)
        assertEquals(listOf("open:Prime Video"), s.host.log)
    }

    @Test fun `basili tutmak menu acar, uygulamayi acmaz`() {
        val s = Stage()
        s.hold(KEYCODE_DPAD_CENTER)
        assertEquals(listOf("menu:YouTube"), s.host.log)
        s.key(KEYCODE_MENU)
        assertEquals("menu:YouTube", s.host.log.last())

        // Bazı kumandalar basılı tutmayı süreyle değil tek bir FLAG_LONG_PRESS olayıyla bildirir.
        val code = KEYCODE_DPAD_CENTER
        s.host.log.clear()
        s.view.onKeyDown(code, android.view.KeyEvent(5, 5, 0, code, 0))
        s.view.onKeyDown(code, android.view.KeyEvent(5, 5, 0, code, 1, 0, -1, 0, android.view.KeyEvent.FLAG_LONG_PRESS))
        s.view.onKeyUp(code, android.view.KeyEvent(5, 5, 1, code, 0))
        assertEquals(listOf("menu:YouTube"), s.host.log)
    }

    @Test fun `eksik son satirda asagi son uygulamaya iner ve disari tasmaz`() {
        val s = Stage(inputs = 0) // 17 uygulama: 5+5+5+2
        s.key(KEYCODE_DPAD_DOWN)
        s.key(KEYCODE_DPAD_RIGHT, 9)
        s.key(KEYCODE_DPAD_DOWN, 9)
        assertEquals(s.entries.sortedBy { it.label }.last(), s.view.focusedApp())
        s.key(KEYCODE_DPAD_RIGHT, 3)
        assertEquals(s.entries.sortedBy { it.label }.last(), s.view.focusedApp())
    }

    @Test fun `tasima sirayi degistirir ve bir kez kaydeder`() {
        val s = Stage(dockSize = 3)
        s.view.startMove(s.entries[0])
        assertTrue(s.view.moving)
        s.key(KEYCODE_DPAD_RIGHT, 5) // sondaki "ekle" kutusunu geçemez
        s.key(KEYCODE_DPAD_CENTER)
        assertFalse(s.view.moving)
        assertEquals(listOf("order:Netflix,Prime Video,YouTube"), s.host.log)
    }

    @Test fun `dock sonunda ekleme kutusu vardir`() {
        val s = Stage(dockSize = 2)
        s.key(KEYCODE_DPAD_RIGHT, 9)
        s.key(KEYCODE_DPAD_CENTER)
        assertEquals(listOf("add"), s.host.log)
    }

    @Test fun `liste yenilenince odak ayni uygulamada kalir`() {
        val s = Stage()
        s.key(KEYCODE_DPAD_RIGHT, 3)
        val a = s.view.focusedApp()!!
        s.view.setApps(s.entries.drop(1).take(6), s.entries)
        assertEquals(a, s.view.focusedApp())
        s.view.setApps(emptyList(), emptyList())
        s.key(KEYCODE_DPAD_DOWN, 4); s.key(KEYCODE_DPAD_LEFT); s.key(KEYCODE_DPAD_CENTER); s.settle()
    }

    @Test fun `panel tuslari yakalar ve geri ile kapanir`() {
        val s = Stage()
        var hits = 0
        s.view.panel.push(PanelPage("Ayarlar", null) {
            listOf(PanelRow(R.drawable.ic_info, "a", enabled = false) { hits += 100 }, PanelRow(R.drawable.ic_info, "b") { hits++ }, PanelRow(R.drawable.ic_info, "c") { hits += 10 })
        })
        s.key(KEYCODE_DPAD_CENTER)
        s.key(KEYCODE_DPAD_DOWN); s.key(KEYCODE_DPAD_CENTER)
        s.key(KEYCODE_DPAD_UP, 4); s.key(KEYCODE_DPAD_CENTER)
        assertEquals(12, hits)
        s.key(KEYCODE_BACK)
        assertFalse(s.view.panel.isOpen)
        assertTrue(s.host.log.isEmpty())
    }

    private fun Stage.tap(x: Float, y: Float) {
        val t = android.os.SystemClock.uptimeMillis()
        val e = android.view.MotionEvent.obtain(t, t + 30, android.view.MotionEvent.ACTION_UP, x, y, 0)
        view.onTouchEvent(e)
        e.recycle()
    }

    @Test fun `fare kaydirilmis ekranda gorunen karta tiklar`() {
        val s = Stage()
        s.tap(200f, 664f)
        assertEquals("open:YouTube", s.host.log.last())
        s.key(KEYCODE_DPAD_DOWN, 4); s.settle()
        // Izgaraya inilmişken eski ana ekran sırasının yeri artık bir ızgara kartıdır.
        s.tap(200f, 664f)
        assertEquals(Section.GRID, s.view.section)
        assertEquals("open:Spotify", s.host.log.last())
        s.settle()
        val n = s.host.log.size
        s.tap(1900f, 1070f)
        assertEquals(n, s.host.log.size)
    }

    @Test fun `bozuk ikon launcher'i dusurmez`() {
        val s = Stage()
        val bad = object : ArtRenderer(s.activity, android.graphics.Typeface.DEFAULT) {
            override fun icon(a: AppEntry) = object : android.graphics.drawable.ColorDrawable() {
                override fun draw(c: android.graphics.Canvas) = throw IllegalStateException("bozuk")
            }
        }
        val a = AppEntry("x.bad", "x.bad.M", "Bozuk", 1, false, false)
        bad.analyze(a)
        val store = ArtStore(s.activity, bad, hardware = false).apply { configure(20, 32, 18) }
        store.get(a, ArtStore.Kind.CARD)
        Work.art.submit {}.get()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(null, store.get(a, ArtStore.Kind.CARD))
    }

    @Test fun `duragan ekranda kare istenmez`() {
        val s = Stage()
        assertFalse(s.view.animating)
        s.key(KEYCODE_DPAD_RIGHT)
        s.frame()
        assertTrue(s.view.animating)
        s.settle()
        assertFalse(s.view.animating)
    }

    @Test fun `kart bellegi sinirin altinda kalir ve birakilabilir`() {
        val s = Stage()
        s.key(KEYCODE_DPAD_DOWN, 5)
        s.settle()
        assertTrue(s.store.memoryBytes in 1..14 * 1024 * 1024)
        s.view.trimMemory(true)
        assertEquals(0, s.store.memoryBytes)
        s.settle()
        assertTrue(s.store.memoryBytes > 0)
    }
}
