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
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.GRID, s.view.section)
        s.key(KEYCODE_DPAD_UP); assertEquals(Section.DOCK, s.view.section)
        s.key(KEYCODE_DPAD_UP); assertEquals(Section.TOP, s.view.section)
        s.key(KEYCODE_BACK); assertEquals(Section.DOCK, s.view.section)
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
        val s = Stage() // 17 uygulama: 5+5+5+2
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

    @Test fun `icerik satiri uygulamalarla izgara arasindadir ve icerigi acar`() {
        val s = Stage(watch = 4)
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.WATCH, s.view.section)
        s.key(KEYCODE_DPAD_RIGHT); s.key(KEYCODE_DPAD_CENTER)
        assertEquals(listOf("watch:Bozkırın Sesi"), s.host.log)
        s.view.resumeScene(); s.settle()
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.GRID, s.view.section)
        s.key(KEYCODE_DPAD_UP); assertEquals(Section.WATCH, s.view.section)
        s.view.setWatch(emptyList()); assertEquals(Section.DOCK, s.view.section)
    }

    @Test fun `girisler satiri senin icin ile izgara arasindadir ve girisi acar`() {
        val s = Stage(watch = 4)
        s.view.setInputs(s.demoInputs()); s.settle()
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.WATCH, s.view.section)
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.INPUTS, s.view.section)
        s.key(KEYCODE_DPAD_RIGHT); s.key(KEYCODE_DPAD_CENTER)
        assertEquals(listOf("input:HDMI 1"), s.host.log)
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.GRID, s.view.section)
        s.key(KEYCODE_DPAD_UP); assertEquals(Section.INPUTS, s.view.section)
        // Satır boşalınca odak uygulamaya iner.
        s.view.setInputs(emptyList()); assertEquals(Section.DOCK, s.view.section)
    }

    @Test fun `senin icin yokken girisler satirina dogrudan inilir ve basili tutmak menu acar`() {
        val s = Stage()
        s.view.setInputs(s.demoInputs()); s.settle()
        s.key(KEYCODE_DPAD_DOWN); assertEquals(Section.INPUTS, s.view.section)
        s.hold(KEYCODE_DPAD_CENTER)
        assertEquals(listOf("inputmenu:Canlı TV"), s.host.log)
    }

    @Test fun `TV, HDMI, kaynak ve uretici tuslari hicbir durumda yakalanmaz`() {
        val ours = setOf(
            KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER, KEYCODE_BACK, KEYCODE_MENU,
            android.view.KeyEvent.KEYCODE_ENTER, android.view.KeyEvent.KEYCODE_NUMPAD_ENTER, android.view.KeyEvent.KEYCODE_BUTTON_A,
            android.view.KeyEvent.KEYCODE_ESCAPE, android.view.KeyEvent.KEYCODE_BUTTON_B, android.view.KeyEvent.KEYCODE_SEARCH,
        )
        // Üreticiler Android'de tanımlı olmayan kodlar da kullanır.
        val others = (0..android.view.KeyEvent.getMaxKeyCode() + 200).filter { it !in ours }
        for (code in listOf(android.view.KeyEvent.KEYCODE_TV, android.view.KeyEvent.KEYCODE_TV_INPUT, android.view.KeyEvent.KEYCODE_TV_INPUT_HDMI_1,
            android.view.KeyEvent.KEYCODE_TV_SATELLITE, android.view.KeyEvent.KEYCODE_HOME, android.view.KeyEvent.KEYCODE_CHANNEL_UP)) assertTrue(code in others)
        fun passes(s: Stage, state: String, codes: List<Int> = others) {
            for (code in codes) {
                assertFalse("$state: $code", s.view.onKeyDown(code, android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code)))
                assertFalse("$state: $code", s.view.onKeyUp(code, android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code)))
            }
        }
        val s = Stage()
        passes(s, "ana ekran")
        s.view.panel.push(PanelPage("Ayarlar", null) { listOf(PanelRow(R.drawable.ic_info, "a") {}) })
        passes(s, "panel")
        s.key(KEYCODE_BACK)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(181, java.util.concurrent.TimeUnit.SECONDS)
        assertTrue(s.view.isAmbient)
        passes(s, "bekleme"); assertTrue(s.view.isAmbient)
        s.key(KEYCODE_BACK); s.settle()
        s.view.openSearch(s.entries.take(3)) {}
        // Aramada harf ve rakamlar yazı girer; TV tuşlarının harf karşılığı yoktur.
        passes(s, "arama", others.filter { it != android.view.KeyEvent.KEYCODE_DEL && android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, it).unicodeChar == 0 })
        s.key(KEYCODE_BACK); s.settle()
        s.key(KEYCODE_DPAD_CENTER)
        passes(s, "acilis")
        assertEquals(listOf("open:YouTube"), s.host.log)
    }

    @Test fun `uygulama acilirken tuslar yutulur, donuste odak ayni yerde kalir`() {
        val s = Stage()
        s.key(KEYCODE_DPAD_RIGHT, 3)
        s.key(KEYCODE_DPAD_CENTER)
        s.key(KEYCODE_DPAD_RIGHT); s.key(KEYCODE_DPAD_CENTER)
        assertEquals(listOf("open:Disney+"), s.host.log)
        s.settle(); assertFalse(s.view.animating)
        s.view.goHome(); s.view.resumeScene(); s.settle()
        assertEquals("Disney+", s.view.focusedApp()?.label)
        s.view.goHome()
        assertEquals("YouTube", s.view.focusedApp()?.label)
    }

    @Test fun `acilmayan uygulama ekrani kilitlemez`() {
        val s = Stage()
        s.key(KEYCODE_DPAD_CENTER)
        s.key(KEYCODE_BACK)
        s.key(KEYCODE_DPAD_RIGHT); s.key(KEYCODE_DPAD_CENTER)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(7, java.util.concurrent.TimeUnit.SECONDS)
        s.key(KEYCODE_DPAD_RIGHT)
        assertEquals("Prime Video", s.view.focusedApp()?.label)
    }

    @Test fun `bekleme ekrani uc dakikada gelir, ilk tus yalnizca kapatir`() {
        val s = Stage()
        val later = { sec: Long -> org.robolectric.shadows.ShadowLooper.idleMainLooper(sec, java.util.concurrent.TimeUnit.SECONDS) }
        later(120); s.key(KEYCODE_DPAD_RIGHT)
        later(120); assertFalse(s.view.isAmbient)
        later(61); assertTrue(s.view.isAmbient)
        s.settle(); assertFalse(s.view.animating)
        s.key(KEYCODE_DPAD_CENTER)
        assertFalse(s.view.isAmbient)
        assertTrue(s.host.log.isEmpty())
        s.view.ambientEnabled = false
        later(600); assertFalse(s.view.isAmbient)
    }

    @Test fun `yavas cihazda suslemeler kapanir, hizlida acik kalir`() {
        val s = Stage()
        assertFalse(s.view.lite)
        repeat(12) { s.key(if (it % 2 == 0) KEYCODE_DPAD_RIGHT else KEYCODE_DPAD_LEFT); repeat(12) { s.frame(40) } }
        assertTrue(s.view.lite)
    }

    @Test fun `on afisli icerik satiri 1080p'de bir bucuk megabayti asmaz`() {
        val s = Stage(watch = 10)
        s.key(KEYCODE_DPAD_DOWN)
        repeat(10) { s.settle(); s.key(KEYCODE_DPAD_RIGHT) }
        s.settle()
        s.store.retain(s.watchEntries)
        assertTrue(s.watchEntries.all { it.card != null })
        assertTrue("${s.store.memoryBytes}", s.store.memoryBytes in 1..1536 * 1024)
        s.watchEntries.forEach { assertEquals(it.card!!.bitmap.byteCount, it.card!!.bytes) }
    }

    /** 720p'de kart 247 piksel çıkar; tek sayılı genişlikte 16 bit görsel gerçek cihazda eğik çiziliyordu. */
    @Test @Config(qualifiers = "tr-w1280dp-h720dp-land-mdpi") fun `720p'de kart genisligi cifttir`() {
        val s = Stage(1280, 720, watch = 1)
        assertEquals(248, s.watchEntries[0].card!!.bitmap.width)
    }

    @Test fun `ust bolum odaktaki uygulamanin iceriklerini gosterir, tamam icerigi acar`() {
        val s = Stage(shelf = 2)
        assertEquals("YouTube", s.host.shelf)
        s.key(KEYCODE_DPAD_UP); s.key(KEYCODE_DPAD_RIGHT)
        assertEquals(HomeView.Section.SHELF, s.view.section)
        s.key(KEYCODE_DPAD_CENTER)
        assertEquals("watch:Bozkırın Sesi", s.host.log.last())
        s.view.resumeScene(); s.settle()
        s.key(KEYCODE_DPAD_RIGHT, 20); s.key(KEYCODE_DPAD_UP); assertEquals(HomeView.Section.TOP, s.view.section)
        s.key(KEYCODE_DPAD_DOWN, 2); assertEquals(HomeView.Section.DOCK, s.view.section)
        // Sağdaki uygulamaya geçip beklemeden yukarı basınca önceki uygulamanın içeriğine gidilmez.
        s.key(KEYCODE_DPAD_RIGHT); s.key(KEYCODE_DPAD_UP)
        assertEquals("Netflix", s.host.shelf)
        assertEquals(HomeView.Section.SHELF, s.view.section)
        s.key(KEYCODE_DPAD_CENTER); assertEquals("watch:Bozkırın Sesi", s.host.log.last()); s.view.resumeScene()
        // İçeriği olmayan uygulamada yukarı tuşu doğrudan üst çubuğa çıkar.
        s.key(KEYCODE_DPAD_DOWN); s.key(KEYCODE_DPAD_RIGHT); s.settle(); s.key(KEYCODE_DPAD_UP)
        assertEquals(HomeView.Section.TOP, s.view.section)
        s.settle(); assertFalse(s.view.animating)
    }

    @Test fun `icerikler kalkinca odak uygulamaya iner`() {
        val s = Stage(shelf = 1)
        s.key(KEYCODE_DPAD_UP); assertEquals(HomeView.Section.SHELF, s.view.section)
        s.view.setShelves(emptyMap()); s.settle()
        assertEquals(HomeView.Section.DOCK, s.view.section)
        assertEquals("YouTube", s.view.focusedApp()?.label)
    }

    private fun Stage.search(vararg keys: Char) {
        view.openSearch(entries.take(4), null)
        for (k in keys) view.search.type(k)
        settle()
    }

    @Test fun `arama turkce harflere takilmaz ve en iyi eslesmeyi one alir`() {
        val s = Stage(watch = 4)
        s.search('g', 'a', 'i'); s.key(KEYCODE_DPAD_RIGHT, 6)
        assertEquals("GAİN", s.view.focusedApp()?.label)
        assertEquals("disney trt izle", SearchIndex.fold("  Disney+  TRT İZLE!"))
        assertEquals("isik cocuk", SearchIndex.fold("IŞIK ÇOCUK"))
        assertEquals("isik", SearchIndex.fold("ışık"))
        val index = SearchIndex(s.entries + s.watchEntries)
        // Adı "t" ile başlayanlar, içinde geçenlerden önce.
        assertEquals(setOf("tabii", "TRT İzle", "Tarayıcı", "Twitch"), index.find("t").take(4).map { (it as AppEntry).label }.toSet())
        assertEquals("Gece Treni", (index.find("treni").single() as WatchEntry).title)
        assertEquals(setOf('v'), index.next("prime "))
        assertTrue(index.next("zzz").isEmpty())
        assertTrue(index.next("").containsAll("abcdefghi".toList()))
    }

    @Test(timeout = 60_000) fun `aramada kumandayla yazilir, sonuc acilir, geri tusu adim adim kapatir`() {
        val s = Stage()
        s.search()
        s.key(KEYCODE_DPAD_DOWN); s.key(KEYCODE_DPAD_RIGHT, 5); s.key(KEYCODE_DPAD_CENTER) // l
        assertEquals("l", s.view.search.query)
        s.key(KEYCODE_DPAD_DOWN, 5); s.key(KEYCODE_DPAD_LEFT); s.key(KEYCODE_DPAD_CENTER) // Sil
        assertEquals("", s.view.search.query)
        s.view.onKeyDown(android.view.KeyEvent.KEYCODE_K, android.view.KeyEvent(0, android.view.KeyEvent.KEYCODE_K))
        assertEquals("k", s.view.search.query)
        s.key(KEYCODE_DPAD_RIGHT, 2)
        assertEquals("Kodi", s.view.focusedApp()?.label)
        s.key(KEYCODE_DPAD_CENTER)
        assertEquals("open:Kodi", s.host.log.last())
        s.settle(); s.view.resumeScene(); s.settle()
        assertTrue(s.view.search.isOpen)
        s.key(KEYCODE_BACK); assertTrue(s.view.search.isOpen)
        s.key(KEYCODE_BACK); assertFalse(s.view.search.isOpen)
        s.settle(); assertFalse(s.view.animating)
    }

    @Test fun `aramadayken uygulama kalkarsa odak gecerli kalir, ana ekran tusu aramayi kapatir`() {
        val s = Stage()
        s.search(); s.key(KEYCODE_DPAD_RIGHT, 8)
        assertTrue(s.view.search.inHits)
        s.view.setApps(emptyList(), emptyList()); s.settle()
        assertFalse(s.view.search.inHits)
        s.key(KEYCODE_DPAD_RIGHT, 8); s.key(KEYCODE_DPAD_CENTER); s.settle()
        s.view.goHome(); assertFalse(s.view.search.isOpen)
        s.key(android.view.KeyEvent.KEYCODE_SEARCH)
        assertEquals("top:1", s.host.log.last())
    }

    @Test fun `binlerce rastgele tusta cokmez ve sonunda durulur`() {
        val s = Stage(watch = 6, shelf = 4)
        val shelves = s.entries.take(4).associate { a -> a.pkg to List(5) { s.demoWatch(it, a) } }
        val keys = intArrayOf(KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER, KEYCODE_BACK, KEYCODE_MENU)
        val r = java.util.Random(7)
        repeat(6000) { i ->
            when {
                i % 400 == 0 -> s.view.openSearch(s.entries.take(5)) {}
                i % 151 == 0 -> s.view.setApps(s.entries.shuffled(r).take(r.nextInt(8)), s.entries.shuffled(r).take(r.nextInt(17)))
                i % 97 == 0 -> s.view.setWatch(s.watchEntries.take(r.nextInt(7)))
                i % 83 == 0 -> s.view.setInputs(if (r.nextBoolean()) s.demoInputs().take(1 + r.nextInt(4)) else emptyList())
                i % 71 == 0 -> s.view.setShelves(shelves.filter { r.nextBoolean() }.mapValues { it.value.take(1 + r.nextInt(5)) })
                i % 53 == 0 -> s.view.goHome()
                r.nextInt(12) == 0 -> s.hold(KEYCODE_DPAD_CENTER)
                else -> s.key(keys[r.nextInt(keys.size)])
            }
            if (s.host.log.lastOrNull()?.let { it.startsWith("open") || it.startsWith("watch") } == true) { s.view.resumeScene(); s.host.log.clear() }
            if (i % 15 == 0) s.frame()
        }
        s.settle(); s.settle()
        assertFalse(s.view.animating)
        assertTrue(s.store.memoryBytes <= 10 * 1024 * 1024)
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
        s.view.resumeScene(); s.settle()
        s.key(KEYCODE_DPAD_DOWN, 4); s.settle()
        // Izgaraya inilmişken eski ana ekran sırasının yeri artık bir ızgara kartıdır.
        s.tap(200f, 664f)
        assertEquals(Section.GRID, s.view.section)
        assertEquals("open:Spotify", s.host.log.last())
        s.view.resumeScene(); s.settle()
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
        val store = ArtStore(s.activity, bad, hardware = false).apply { configure(20, 32, 18, 60, 34) }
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
        assertTrue(s.store.memoryBytes in 1..10 * 1024 * 1024)
        s.view.trimMemory(true)
        assertEquals(0, s.store.memoryBytes)
        s.settle()
        assertTrue(s.store.memoryBytes > 0)
    }
}
