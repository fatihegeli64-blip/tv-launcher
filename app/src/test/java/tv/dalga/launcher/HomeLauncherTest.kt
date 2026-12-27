package tv.dalga.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.view.KeyEvent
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Eftv'nin Android 13'te gerçek bir ana ekran uygulaması gibi davrandığını denetler. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "tr-w960dp-h540dp-land-xhdpi")
class HomeLauncherTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()
    private val pm = ctx.packageManager
    private val eftv = ComponentName(ctx.packageName, "tv.dalga.launcher.Home")
    private val stock = ComponentName("tv.stock", "tv.stock.Launcher")
    private val homeFilter = IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_HOME); addCategory(Intent.CATEGORY_DEFAULT) }

    private fun main(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)

    private fun install(cn: ComponentName, filter: IntentFilter) {
        shadowOf(pm).addActivityIfNotPresent(cn)
        shadowOf(pm).addIntentFilterForActivity(cn, filter)
    }

    /** Kullanıcının Android'in seçim ekranında [cn]'yi seçmesi. */
    @Suppress("DEPRECATION")
    private fun choose(cn: ComponentName) {
        for (p in listOf(ctx.packageName, "tv.stock")) pm.clearPackagePreferredActivities(p)
        pm.addPreferredActivity(homeFilter, IntentFilter.MATCH_CATEGORY_EMPTY, arrayOf(eftv, stock), cn)
    }

    @Test fun `MAIN HOME DEFAULT adayidir`() {
        val found = pm.queryIntentActivities(main(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY).map { it.activityInfo }
        assertEquals(listOf(eftv.className), found.map { it.name })
        assertEquals("tv.dalga.launcher.HomeActivity", found[0].targetActivity)
        assertTrue(found[0].exported)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TASK, pm.getActivityInfo(ComponentName(ctx, HomeActivity::class.java), 0).launchMode)
    }

    @Test fun `LEANBACK_LAUNCHER olarak listelenir`() {
        val found = pm.queryIntentActivities(main(Intent.CATEGORY_LEANBACK_LAUNCHER), 0).map { it.activityInfo }
        assertEquals(listOf("tv.dalga.launcher.HomeActivity"), found.map { it.name })
        assertTrue(found[0].exported)
        assertTrue(ctx.applicationInfo.loadBanner(pm) != null)
    }

    @Test fun `varsayilan ana ekran dogru okunur`() {
        install(stock, homeFilter)
        shadowOf(pm).setShouldShowActivityChooser(true)
        assertNull(Device.defaultHome(ctx))
        assertFalse(Device.isDefaultHome(ctx))
        choose(stock)
        assertEquals("tv.stock", Device.defaultHome(ctx)?.packageName)
        assertFalse(Device.isDefaultHome(ctx))
        choose(eftv)
        assertTrue(Device.isDefaultHome(ctx))
    }

    @Test fun `ayarlar varsayilani gosterir ve secimi Android'in ekranina birakir`() {
        install(stock, homeFilter)
        choose(stock)
        val screen = ComponentName("tv.settings", "tv.settings.Home")
        install(screen, IntentFilter(android.provider.Settings.ACTION_HOME_SETTINGS).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        val c = start()
        val view = view(c)
        press(view, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        val row = view.panel.page!!.rows.first { it.title == ctx.getString(R.string.set_default) }
        assertEquals(ctx.getString(R.string.set_default_now, pm.getActivityInfo(stock, 0).loadLabel(pm)), row.sub)
        while (shadowOf(c.get()).nextStartedActivity != null) Unit
        row.action()
        val asked = shadowOf(c.get()).nextStartedActivity
        assertTrue("$asked", asked.action == "android.app.role.action.REQUEST_ROLE" || asked.component == screen)
        // Kullanıcı onaylamadan hiçbir şey değişmez.
        assertEquals("tv.stock", Device.defaultHome(ctx)?.packageName)
    }

    @Test fun `TV secimi uygulamiyorsa satir bunu soyler`() {
        install(stock, homeFilter)
        choose(stock)
        shadowOf(ctx.getSystemService(android.app.role.RoleManager::class.java)).addHeldRole(android.app.role.RoleManager.ROLE_HOME)
        assertTrue(Device.isHomeChosen(ctx))
        assertFalse(Device.isDefaultHome(ctx))
        val view = view(start())
        press(view, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        val row = view.panel.page!!.rows.first { it.title == ctx.getString(R.string.set_default) }
        assertEquals(ctx.getString(R.string.set_default_ignored, pm.getActivityInfo(stock, 0).loadLabel(pm)), row.sub)
    }

    @Test fun `hicbir sey gostermeyen bos ayar ekrani secim sayfasi sayilmaz`() {
        fun screen(cls: String, action: String) =
            install(ComponentName("tv.settings", cls), IntentFilter(action).apply { addCategory(Intent.CATEGORY_DEFAULT) })
        assertNull(Device.homeSettings(ctx))
        screen("tv.settings.EmptyStubActivity", android.provider.Settings.ACTION_HOME_SETTINGS)
        assertNull(Device.homeSettings(ctx))
        screen("tv.settings.DefaultApps", android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
        assertEquals("tv.settings.DefaultApps", Device.homeSettings(ctx)?.component?.className)
    }

    @Test fun `TV'nin dil listesinde Ingilizce ikinci siradaysa bile arayuz Turkce kalir`() {
        fun title(vararg tags: String) = ctx.createConfigurationContext(android.content.res.Configuration(ctx.resources.configuration).apply {
            setLocales(android.os.LocaleList.forLanguageTags(tags.joinToString(",")))
        }).getString(R.string.set_default)
        assertEquals("Varsayılan ana ekran", title("tr-TR"))
        assertEquals("Varsayılan ana ekran", title("tr-TR", "en-US"))
        assertEquals("Default home app", title("en-US", "tr-TR"))
        assertEquals("Default home app", title("de-DE"))
    }

    @Test fun `ana ekran tusu acik olan Eftv'yi basa dondurur`() {
        app("a.one"); app("a.two")
        val c = start()
        val view = view(c)
        press(view, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(view.panel.isOpen)
        c.pause().newIntent(main(Intent.CATEGORY_HOME)).resume(); idle()
        assertFalse(view.panel.isOpen)
        assertEquals(HomeView.Section.DOCK, view.section)
    }

    @Test fun `simgeden ve Ana Ekran tusundan acilinca bellekte tek kopya kalir`() {
        val icon = Robolectric.buildActivity(HomeActivity::class.java, main(Intent.CATEGORY_LEANBACK_LAUNCHER)).setup()
        val home = start()
        assertTrue(icon.get().isFinishing)
        icon.pause().stop().destroy()
        assertFalse(home.get().isFinishing)
        assertTrue(start().get().let { !it.isFinishing } && home.get().isFinishing)
    }

    @Test fun `uygulama acilir, geri donunce ekran ve odak yerindedir`() {
        app("a.one"); app("a.two")
        val c = start()
        val view = view(c)
        press(view, KeyEvent.KEYCODE_DPAD_RIGHT)
        val focused = view.focusedApp()!!
        while (shadowOf(c.get()).nextStartedActivity != null) Unit
        press(view, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals(focused.pkg, shadowOf(c.get()).nextStartedActivity.component!!.packageName)
        c.pause().stop(); c.restart().start().resume(); idle()
        assertEquals(focused.pkg, view.focusedApp()?.pkg)
        press(view, KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(view.focusedApp()!!.pkg != focused.pkg)
    }

    @Test fun `giris ve canli tv koduna, fazla servise ya da izne yer yok`() {
        val info = pm.getPackageInfo(ctx.packageName, PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PERMISSIONS)
        assertEquals(setOf("tv.dalga.launcher.HomeActivity", eftv.className), info.activities!!.map { it.name }.toSet())
        assertEquals(listOf("tv.dalga.launcher.HomeKeyService"), info.services!!.map { it.name })
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", info.services!![0].permission)
        // Servis ekranda ne olduğunu göremez: pencere içeriği kapalı, hiçbir olay türü istenmiyor.
        val key = File("src/main/res/xml/home_key.xml").readText()
        assertTrue("canRetrieveWindowContent=\"false\"" in key)
        assertFalse("accessibilityEventTypes" in key)
        assertEquals(PERMISSIONS, info.requestedPermissions!!.toSet())
        val banned = Regex("TvView|TvInput|KEYCODE_TV|KEYCODE_STB|KEYCODE_AVR|HDMI|passthrough|AccessibilityNodeInfo|rootInActiveWindow|setComponentEnabledSetting\\([^)]*DISABLED", RegexOption.IGNORE_CASE)
        val bad = File("src/main").walk().filter { it.extension in setOf("kt", "xml") }
            .flatMap { f ->
                f.readLines().map(String::trim).filter { !it.startsWith("*") && !it.startsWith("//") && !it.startsWith("import ") }
                    .filter(banned::containsMatchIn).map { "${f.name}: $it" }
            }.toList()
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun `eski surumde kapatilan ana ekran adayligi geri gelir, tercihler korunur`() {
        val sp = ctx.getSharedPreferences("dalga", Context.MODE_PRIVATE)
        sp.edit().putInt("version", 0).putString("dock", "a.two\na.one").putStringSet("hidden", setOf("a.x")).putString("theme", "moss")
            .putBoolean("inputs", true).putString("route_live", "x/y").putBoolean("stepped_aside", true).commit()
        pm.setComponentEnabledSetting(eftv, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
        assertFalse(Device.canBeHome(ctx))
        Device.upgrade(ctx)
        assertTrue(Device.canBeHome(ctx))
        val p = Prefs(ctx)
        assertEquals(listOf("a.two", "a.one"), p.dock)
        assertEquals(setOf("a.x"), p.hidden)
        assertEquals("moss", p.palette.id)
        assertTrue(sp.all.keys.none { it in setOf("inputs", "route_live", "stepped_aside") })
    }

    @Test fun `yeniden acilinca favoriler, sira ve tercihler durur`() {
        app("a.one"); app("a.two"); app("a.three")
        Prefs(ctx).apply { dock = listOf("a.three", "a.one"); hidden = setOf("a.two"); palette = Palette.byId("ember"); motion = false }
        val first = start()
        assertEquals("a.three", view(first).focusedApp()?.pkg)
        first.pause().stop().destroy()
        val again = view(start())
        assertEquals("a.three", again.focusedApp()?.pkg)
        press(again, KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals("a.one", again.focusedApp()?.pkg)
        assertEquals("ember", again.palette.id)
        assertFalse(again.motion)
        assertEquals(setOf("a.two"), Prefs(ctx).hidden)
    }

    @Test fun `arka plan ayarlardan secilir ve yeniden acilinca durur`() {
        app("a.one")
        val c = start()
        val view = view(c)
        fun open(title: Int) = view.panel.page!!.rows.first { it.title == ctx.getString(title) }.action()
        press(view, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        open(R.string.set_wallpaper); idle()
        assertEquals(Wallpaper.all.size, view.panel.page!!.rows.size)
        assertEquals(0, view.panel.page!!.index)
        // Küçük resimler geldi, tam boy fotoğraf yüklenmedi.
        assertEquals(160, view.panel.page!!.rows[1].picture!!.image.width)
        snap(view, "e4-secim")
        press(view, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("ridge", Prefs(ctx).wallpaper.id)
        assertEquals("Seçili", view.panel.page!!.rows[2].value)
        snap(view, "e5-secildi")
        c.pause().stop().destroy()
        val again = view(start())
        assertEquals("ridge", again.wallpaper.id)
        assertEquals("deep", again.palette.id)
    }

    private fun snap(v: HomeView, name: String) {
        val b = android.graphics.Bitmap.createBitmap(1920, 1080, android.graphics.Bitmap.Config.ARGB_8888)
        repeat(60) { Thread.sleep(16); v.draw(android.graphics.Canvas(b)) }
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun app(pkg: String) = install(
        ComponentName(pkg, "$pkg.Main"),
        IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER); addCategory(Intent.CATEGORY_DEFAULT) },
    )

    private fun start(): ActivityController<HomeActivity> =
        Robolectric.buildActivity(HomeActivity::class.java, main(Intent.CATEGORY_HOME)).setup().also { idle() }

    private fun view(c: ActivityController<HomeActivity>) =
        c.get().findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0) as HomeView

    private fun press(v: HomeView, vararg codes: Int) {
        for (code in codes) {
            v.onKeyDown(code, KeyEvent(KeyEvent.ACTION_DOWN, code))
            v.onKeyUp(code, KeyEvent(KeyEvent.ACTION_UP, code))
            idle()
        }
    }

    private fun idle() = repeat(3) {
        for (e in listOf(Work.io, Work.net, Work.art)) e.submit {}.get(20, java.util.concurrent.TimeUnit.SECONDS)
        ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS)
    }

    private companion object {
        val PERMISSIONS = setOf(
            "android.permission.ACCESS_NETWORK_STATE", "android.permission.INTERNET", "android.permission.READ_TV_LISTINGS",
            "android.permission.KILL_BACKGROUND_PROCESSES", "android.permission.REQUEST_DELETE_PACKAGES",
        )
    }
}
