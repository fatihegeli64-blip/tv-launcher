package tv.dalga.launcher

import android.graphics.Bitmap
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Gerçek çizim koduyla ekran görüntüleri üretir: app/build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "tr-w960dp-h540dp-land-xhdpi")
class ShotsTest {
    @Test fun home() {
        val s = Stage()
        s.host.opened = "2 saat önce"
        s.view.resumeScene(); s.settle(); s.shot("1-ana")
        s.key(KEYCODE_DPAD_RIGHT); s.settle(); s.shot("2-netflix")
        s.key(KEYCODE_DPAD_RIGHT); repeat(5) { s.frame() }; s.shot("3-gecis")
        s.key(KEYCODE_DPAD_RIGHT, 2); s.settle(); s.shot("4-tabii")
        s.key(KEYCODE_DPAD_UP); s.settle(); s.shot("5-ust")
    }

    @Test fun lower() {
        val s = Stage()
        s.key(KEYCODE_DPAD_DOWN); s.key(KEYCODE_DPAD_RIGHT); s.settle(); s.shot("6-giris")
        s.key(KEYCODE_DPAD_DOWN); s.settle(); s.shot("7-izgara")
        s.key(KEYCODE_DPAD_DOWN, 2); s.settle(); s.shot("7b-izgara-alt")
    }

    @Test fun panels() {
        val s = Stage()
        s.key(KEYCODE_DPAD_RIGHT, 5)
        s.view.panel.push(PanelPage("Exxen", null, s.view.focusedApp()) {
            listOf(
                PanelRow(R.drawable.ic_open, "Aç") {}, PanelRow(R.drawable.ic_move, "Yerini değiştir") {},
                PanelRow(R.drawable.ic_pin, "Ana ekrandan kaldır") {},
                PanelRow(R.drawable.ic_hide, "Gizle", "Ayarlar, Gizli uygulamalar bölümünden geri gelir") {},
                PanelRow(R.drawable.ic_info, "Uygulama bilgisi") {}, PanelRow(R.drawable.ic_delete, "Uygulamayı kaldır") {},
            )
        })
        s.settle(); s.shot("8-menu")
    }

    @Test fun watchRow() {
        val s = Stage(watch = 6)
        s.settle(); s.shot("w1-ana")
        s.key(KEYCODE_DPAD_DOWN, 2); s.settle(); s.shot("w2-senin-icin")
        s.key(KEYCODE_DPAD_RIGHT, 2); s.settle(); s.shot("w3-gece-treni")
        s.key(KEYCODE_DPAD_DOWN); s.settle(); s.shot("w4-izgara")
    }

    @Test fun launch() {
        val s = Stage()
        s.key(KEYCODE_DPAD_RIGHT, 4); s.settle()
        s.key(android.view.KeyEvent.KEYCODE_DPAD_CENTER)
        repeat(7) { s.frame() }; s.shot("l1-aciliyor")
        repeat(60) { s.frame() }; s.shot("l2-acildi")
    }

    @Test fun ambient() {
        val s = Stage(watch = 6)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(181, java.util.concurrent.TimeUnit.SECONDS)
        s.settle(); s.shot("a1-bekleme")
        s.view.setClock("21:43", "26 Aralık Cumartesi"); s.settle(); s.shot("a2-bekleme")
    }

    @Test fun shelf() {
        val s = Stage(inputs = 0, watch = 6, shelf = 5)
        s.shot("u1-youtube")
        s.key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, 2); s.settle(); s.shot("u2-prime")
        s.key(android.view.KeyEvent.KEYCODE_DPAD_UP); s.key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT); s.settle(); s.shot("u3-icerik")
        s.key(android.view.KeyEvent.KEYCODE_DPAD_DOWN, 2); s.settle(); s.shot("u4-senin-icin")
        s.key(android.view.KeyEvent.KEYCODE_BACK); s.key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, 6); s.settle(); s.shot("u5-iceriksiz")
        s.view.setNetwork(R.drawable.ic_offline, "Bağlı değil")
        s.key(android.view.KeyEvent.KEYCODE_BACK); s.settle(); s.shot("u6-agsiz")
        s.key(android.view.KeyEvent.KEYCODE_DPAD_UP, 2); s.key(android.view.KeyEvent.KEYCODE_DPAD_LEFT); s.settle(); s.shot("u7-ag-odakta")
    }

    @Test fun search() {
        val s = Stage(watch = 6)
        s.view.openSearch(s.entries.take(9)) {}
        s.settle(); s.shot("s1-arama")
        s.view.search.type('t'); s.key(android.view.KeyEvent.KEYCODE_DPAD_DOWN, 3); s.settle(); s.shot("s2-harf")
        s.key(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, 7); s.settle(); s.shot("s3-sonuc")
        s.key(android.view.KeyEvent.KEYCODE_BACK); "zq".forEach(s.view.search::type); s.settle(); s.shot("s4-yok")
        val d = s.activity.getDrawable(R.drawable.banner)!!
        val b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 640, 360); d.draw(android.graphics.Canvas(b))
        java.io.File("build/shots/banner.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun themes() {
        for (p in Palette.all.drop(1)) {
            val s = Stage()
            s.view.palette = p
            s.key(KEYCODE_DPAD_RIGHT, 2); s.settle(); s.shot("9-${p.id}")
        }
    }

    @Test @Config(qualifiers = "tr-w1280dp-h720dp-land-mdpi") fun hd() {
        val s = Stage(1280, 720, count = 4, dockSize = 4, inputs = 0)
        s.view.flash("148 MB bellek boşaltıldı"); repeat(40) { s.frame() }; s.shot("10-720p")
    }
}
