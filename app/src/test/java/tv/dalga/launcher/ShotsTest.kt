package tv.dalga.launcher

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
