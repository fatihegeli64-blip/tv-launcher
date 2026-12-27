package tv.dalga.launcher

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.KeyEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

/** HOME tuşunu Eftv'ye bağlayan isteğe bağlı servis. TV'nin ana ekranı varsayılanken denenir. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "tr-w960dp-h540dp-land-xhdpi")
class HomeKeyTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()
    private val pm = ctx.packageManager
    private val prefs = Prefs(ctx)
    private val eftv = ComponentName(ctx.packageName, "tv.dalga.launcher.Home")
    private val stock = ComponentName("tv.stock", "tv.stock.Launcher")
    private lateinit var running: ServiceController<HomeKeyService>

    @After fun stop() { if (::running.isInitialized) running.destroy() }

    private fun choose(cn: ComponentName) {
        val home = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT) }
        shadowOf(pm).addActivityIfNotPresent(stock)
        shadowOf(pm).addIntentFilterForActivity(stock, home)
        @Suppress("DEPRECATION")
        for (p in listOf(ctx.packageName, stock.packageName)) @Suppress("DEPRECATION") pm.clearPackagePreferredActivities(p)
        @Suppress("DEPRECATION")
        pm.addPreferredActivity(home, IntentFilter.MATCH_CATEGORY_EMPTY, arrayOf(eftv, stock), cn)
    }

    private fun service(): HomeKeyService {
        running = Robolectric.buildService(HomeKeyService::class.java).create()
        return running.get().also { it.onServiceConnected(); Work.io.submit {}.get(20, TimeUnit.SECONDS) }
    }

    private fun boots(n: Int) = Settings.Global.putInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, n)

    private fun pass(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)

    private fun opened(): String? = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity?.component?.className

    private fun HomeKeyService.key(action: Int, code: Int = KeyEvent.KEYCODE_HOME, repeat: Int = 0, flags: Int = 0) =
        onKeyEvent(KeyEvent(0, 0, action, code, repeat, 0, 0, 0, flags))

    @Test fun `ayarlar kapali gelir ve kapaliyken HOME TV'ye kalir`() {
        choose(stock)
        assertFalse(prefs.homeKey || prefs.openAtBoot)
        val s = service()
        assertFalse(s.key(KeyEvent.ACTION_DOWN))
        assertFalse(s.key(KeyEvent.ACTION_UP))
        ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON)); pass(30_000)
        assertNull(opened())
    }

    @Test fun `HOME'a kisa basinca Eftv acilir`() {
        choose(stock); prefs.homeKey = true
        val s = service()
        assertTrue(s.key(KeyEvent.ACTION_DOWN)); pass(100)
        assertNull(opened())
        assertTrue(s.key(KeyEvent.ACTION_UP)); pass(0)
        assertEquals("tv.dalga.launcher.HomeActivity", opened())
        pass(2_000)
        assertNull(opened())
    }

    @Test fun `HOME basili tutulunca TV'nin kendi ekrani acilir, birakinca Eftv gelmez`() {
        choose(stock); prefs.homeKey = true
        val s = service()
        s.key(KeyEvent.ACTION_DOWN); pass(HomeKeyService.HOLD_MS + 10)
        assertEquals(stock.className, opened())
        assertTrue(s.key(KeyEvent.ACTION_DOWN, repeat = 3))
        assertTrue(s.key(KeyEvent.ACTION_UP))
        assertNull(opened())
    }

    @Test fun `TV'nin ekrani bulunamazsa uzun basis sistemin HOME'una duser`() {
        prefs.homeKey = true
        shadowOf(pm).addActivityIfNotPresent(ComponentName("tv.settings", "tv.settings.FallbackHome"))
        pm.setComponentEnabledSetting(eftv, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        val s = service()
        assertTrue(s.key(KeyEvent.ACTION_DOWN)); pass(HomeKeyService.HOLD_MS + 10)
        assertNull(opened())
        assertEquals(listOf(AccessibilityService.GLOBAL_ACTION_HOME), shadowOf(s).globalActionsPerformed)
    }

    @Test fun `diger tuslar ve yarim kalan basis hicbir sey acmaz`() {
        choose(stock); prefs.homeKey = true
        val s = service()
        for (code in listOf(KeyEvent.KEYCODE_TV_INPUT, KeyEvent.KEYCODE_TV_INPUT_HDMI_1, KeyEvent.KEYCODE_TV, KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_POWER)) {
            assertFalse(s.key(KeyEvent.ACTION_DOWN, code))
            assertFalse(s.key(KeyEvent.ACTION_UP, code))
        }
        s.key(KeyEvent.ACTION_DOWN)
        assertTrue(s.key(KeyEvent.ACTION_UP, flags = KeyEvent.FLAG_CANCELED))
        // Basışı servis açılmadan önce olan tuşun bırakışı sisteme ait.
        assertFalse(s.key(KeyEvent.ACTION_UP))
        pass(2_000)
        assertNull(opened())
    }

    @Test fun `tusa yanit verirken sisteme soru sorulmaz`() {
        choose(stock); prefs.homeKey = true
        val s = service()
        // Karar önceden verilmiş: varsayılan tam o anda değişse de bu basış beklemeden yanıtlanır, sonraki yeni duruma uyar.
        choose(eftv)
        assertTrue(s.key(KeyEvent.ACTION_DOWN)); assertTrue(s.key(KeyEvent.ACTION_UP)); pass(0)
        Work.io.submit {}.get(20, TimeUnit.SECONDS)
        assertFalse(s.key(KeyEvent.ACTION_DOWN))
    }

    @Test fun `Android secimi uyguluyorsa tusa karismaz`() {
        choose(eftv); prefs.homeKey = true
        assertTrue(Device.isDefaultHome(ctx))
        assertFalse(service().key(KeyEvent.ACTION_DOWN))
    }

    @Test fun `TV yeniden baslayinca Eftv acilir, servis ayni acilista yeniden baglanirsa acilmaz`() {
        choose(stock); prefs.openAtBoot = true; prefs.bootSeen = 4; boots(5)
        service()
        assertEquals("tv.dalga.launcher.HomeActivity", opened())
        // Bu testte ekran hiç gelmiyor: TV'nin ekranı üste çıkmış gibi, sınırlı sayıda yeniden dener.
        pass(60_000)
        repeat(HomeKeyService.BOOT_RETRY.size) { assertEquals("tv.dalga.launcher.HomeActivity", opened()) }
        assertNull(opened())
        running.destroy()
        service(); pass(60_000)
        assertNull(opened())
    }

    @Test fun `acilista bir tusa basilinca Eftv bir daha one gelmez`() {
        choose(stock); prefs.openAtBoot = true; boots(6)
        val s = service()
        assertEquals("tv.dalga.launcher.HomeActivity", opened())
        assertFalse(s.key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
        pass(60_000)
        assertNull(opened())
    }

    @Test fun `kumandadan acilinca Eftv gelir, kapanirken gelmez`() {
        choose(stock); prefs.openAtBoot = true; boots(7); prefs.bootSeen = 7
        service()
        assertNull(opened())
        ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF)); pass(10_000)
        assertNull(opened())
        ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON)); pass(0)
        assertEquals("tv.dalga.launcher.HomeActivity", opened())
        // Açan güç tuşunun bırakılması sayılmaz: TV'nin ekranı üste çıkarsa Eftv yine gelir.
        running.get().key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_POWER)
        pass(HomeKeyService.WAKE_RETRY[0])
        assertEquals("tv.dalga.launcher.HomeActivity", opened())
        assertFalse(running.get().key(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)); pass(60_000)
        assertNull(opened())
        ctx.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF)); pass(10_000)
        assertNull(opened())
    }

    @Test fun `TV'nin adayligi silmesi ile adayligin kapali olmasi ayirt edilir`() {
        assertFalse(Device.tvBlocksHome(ctx))
        shadowOf(pm).clearIntentFilterForActivity(eftv)
        assertTrue(Device.tvBlocksHome(ctx))
        pm.setComponentEnabledSetting(eftv, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        assertFalse(Device.tvBlocksHome(ctx))
    }
}
