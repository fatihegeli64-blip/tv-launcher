package tv.dalga.launcher

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.ActivityOptions
import android.app.SearchManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.os.UserHandle
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.View
import android.view.accessibility.AccessibilityManager
import java.util.Date
import java.util.Locale
import java.lang.ref.WeakReference

class HomeActivity : Activity(), HomeView.Host {
    private lateinit var prefs: Prefs
    private lateinit var repo: AppRepository
    private lateinit var store: ArtStore
    private lateinit var view: HomeView
    private lateinit var network: NetworkWatch
    private lateinit var forYou: ForYou

    /** Üst üste çökmeden sonraki açılış: uygulamalardan gelen içerikler yüklenmez. */
    private var safe = false
    @Volatile private var content = Content.EMPTY
    private lateinit var launcherApps: LauncherApps

    /** Kurulu olanların tümü; gizliler dahil. */
    private var apps = emptyList<AppEntry>()

    /** TV'nin bildirdiği bütün girişler; kullanıcının gizledikleri dahil. */
    private var allInputs = emptyList<InputEntry>()

    private val ticker = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = updateClock()
    }

    private val packages = object : LauncherApps.Callback() {
        override fun onPackageAdded(p: String, u: UserHandle) = rescan()
        override fun onPackageChanged(p: String, u: UserHandle) = rescan()
        override fun onPackageRemoved(p: String, u: UserHandle) = rescan()
        override fun onPackagesAvailable(p: Array<out String>, u: UserHandle, r: Boolean) = rescan()
        override fun onPackagesUnavailable(p: Array<out String>, u: UserHandle, r: Boolean) = rescan()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Android, simgeden ve Ana Ekran tuşundan açılışı ayrı görevlere koyar; ikinci kopya bellekte kalmasın.
        live?.get()?.finishAndRemoveTask()
        live = WeakReference(this)
        prefs = Prefs(this)
        val renderer = ArtRenderer(this, resources.getFont(R.font.body_bold))
        repo = AppRepository(applicationContext, renderer)
        store = ArtStore(this, renderer)
        view = HomeView(this, store, this).apply {
            wallpaper = prefs.wallpaper
            palette = prefs.palette.on(prefs.wallpaper)
            motion = prefs.motion
            ambientEnabled = prefs.ambient
        }
        setContentView(view)
        view.requestFocus()
        @Suppress("DEPRECATION")
        view.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        // Sahne opak; ilk kareden sonra pencere zemini her karede boşuna boyanmasın.
        view.post { window.setBackgroundDrawable(null) }

        updateTop()
        apps = repo.loadSnapshot()
        if (apps.isNotEmpty()) publish()
        if (prefs.safeStart) {
            prefs.safeStart = false
            safe = true
            view.flash(getString(R.string.msg_safe_start))
        }

        forYou = ForYou(applicationContext, renderer) { loadForYou() }
        network = NetworkWatch(this) { icon, label ->
            view.setNetwork(icon, getString(label))
            if (icon != R.drawable.ic_offline) retryPosters()
        }
        launcherApps = getSystemService(LauncherApps::class.java)
        launcherApps.registerCallback(packages, Work.main)
        rescan()
    }

    private val release = Runnable { view.trimMemory(true) }

    override fun onDestroy() {
        Work.main.removeCallbacks(release)
        launcherApps.unregisterCallback(packages)
        if (live?.get() === this) live = null
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        Work.main.removeCallbacks(release)
        registerReceiver(ticker, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        updateClock()
        network.start()
        if (prefs.forYou && !safe) forYou.start()
        loadForYou()
        loadInputs()
    }

    override fun onStop() {
        unregisterReceiver(ticker)
        network.stop()
        forYou.stop()
        // HOME servisi bağlıyken süreç hiç "önbellekte" sayılmaz ve sistem belleği geri istemez; izlenen uygulamaya kendimiz bırakalım.
        if (HomeKeyService.live != null) Work.main.postDelayed(release, RELEASE_MS)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // İzin ekran açıkken, kurulum betiğiyle verilmiş olabilir.
        if (prefs.forYou && !safe && forYou.start()) loadForYou()
        inFront = true
        view.speak = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()
        view.resumeScene()
        // Sistem ayarlarından dönülmüş olabilir.
        view.panel.refresh()
        view.invalidate()
    }

    override fun onPause() {
        inFront = false
        view.pauseScene()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        view.goHome()
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        // Dil değişmişse adlar ve metinler yeniden okunsun.
        if (c.locales[0] != locale) recreate()
    }

    private val locale: Locale by lazy { Locale.getDefault() }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        @Suppress("DEPRECATION")
        when {
            level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> view.trimMemory(true)
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> view.trimMemory(false)
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> view.trimMemory(false)
        }
    }

    // ---- Veri ----

    private var scanning = false
    private var scanAgain = false

    private fun rescan() {
        // Toplu güncellemede her paket için ayrı tarama yapma.
        if (scanning) { scanAgain = true; return }
        scanning = true
        val known = apps
        Work.io.execute {
            val found = repo.scan(known)
            val same = found.size == known.size && found.indices.all { found[it] === known[it] }
            if (!same) Work.main.post {
                apps = found
                store.retain(found + content.all)
                publish()
                loadForYou()
            }
            val changed = repo.analyze(found) { Work.main.post { view.artAnalyzed() } }
            if (!same || changed) {
                repo.saveSnapshot(found)
                store.prune(found, false)
            }
            Work.main.post {
                scanning = false
                if (scanAgain) { scanAgain = false; rescan() }
            }
        }
    }

    private fun publish() {
        val hidden = prefs.hidden
        val visible = apps.filter { it.pkg !in hidden }
        val order = prefs.dock ?: AppRepository.defaultDock(visible).also { if (it.isNotEmpty()) prefs.dock = it }
        val byPkg = visible.associateBy { it.pkg }
        view.setApps(order.mapNotNull { byPkg[it] }, visible)
    }

    private fun loadForYou() {
        // Uygulama listesi gelmeden içeriklerin sahibi bilinmez; liste gelince yeniden çağrılır.
        if (!prefs.forYou || safe || apps.isEmpty()) {
            setContent(Content.EMPTY)
            return
        }
        val hidden = prefs.hidden
        val shown = apps.filter { it.pkg !in hidden }
        val dock = prefs.dock.orEmpty()
        Work.net.execute {
            val found = forYou.load(shown, dock, content.all)
            Work.main.post { if (prefs.forYou) setContent(found) }
            val all = found.all
            while (true) {
                // Üst bölümde o an görünen uygulamanın afişleri öne geçer.
                val w = all.firstOrNull { it.thumb == null && it.app.pkg == shelfPkg } ?: all.firstOrNull { it.thumb == null } ?: break
                forYou.prepare(w)
                Work.main.post { view.artAnalyzed() }
            }
            forYou.prune(all)
            store.prune(all, true)
        }
    }

    private fun setContent(c: Content) {
        if (c.row == content.row && c.shelves == content.shelves) return
        content = c
        store.retain(apps + c.all)
        view.setWatch(c.row)
        view.setShelves(c.shelves)
    }

    private fun loadInputs() {
        Work.io.execute {
            val all = Inputs.load(applicationContext)
            Work.main.post { allInputs = all; applyInputs() }
        }
    }

    /** Ayarlardaki gizleme ve satır tercihi uygulanmış haliyle girişleri ekrana verir. */
    private fun applyInputs() {
        val hidden = prefs.hiddenInputs
        view.setInputs(if (prefs.inputRow) allInputs.filter { it.key !in hidden } else emptyList())
    }

    /** TV açılırken Wi-Fi çoğunlukla Eftv'den sonra bağlanır; o arada inemeyen afişleri yeniden ister. */
    private fun retryPosters() {
        Work.net.execute {
            for (w in content.all) if (w.poster != null && !w.file.exists() && w.thumb != null) {
                forYou.prepare(w)
                if (!w.file.exists()) continue
                Work.main.post { store.forget(w); view.artAnalyzed() }
            }
        }
    }

    /** Üst bölümde gösterilen uygulama. */
    @Volatile private var shelfPkg = ""

    override fun shelfShown(a: AppEntry) {
        shelfPkg = a.pkg
        if (a.pkg !in content.shelves && forYouOn() && a.pkg !in prefs.asked) {
            prefs.asked += a.pkg
            Work.net.execute { forYou.ask(a.pkg) }
        }
    }

    private fun updateTop() {
        val items = ArrayList<Pair<Int, String>>()
        items += HomeView.TOP_SEARCH to getString(R.string.top_search)
        items += HomeView.TOP_NETWORK to getString(R.string.net_none)
        items += HomeView.TOP_SETTINGS to getString(R.string.top_settings)
        view.setTop(items)
    }

    private fun updateClock() {
        val now = Date()
        val pattern = DateFormat.getBestDateTimePattern(locale, "dMMMMEEEE")
        view.setClock(DateFormat.getTimeFormat(this).format(now), DateFormat.format(pattern, now).toString())
    }

    // ---- HomeView.Host ----

    override fun open(a: AppEntry) {
        prefs.markOpened(a.pkg, System.currentTimeMillis())
        if (prefs.cleanOnLaunch) {
            val list = apps
            Work.io.execute { Device.freeMemory(applicationContext, list, a.pkg) }
        }
        if (!launch(AppRepository.launchIntent(a))) {
            view.launchFailed()
            view.flash(getString(R.string.msg_cannot_open, a.label))
            rescan()
        }
    }

    override fun open(w: WatchEntry) {
        prefs.markOpened(w.app.pkg, System.currentTimeMillis())
        // İçerik kaldırılmışsa en azından uygulamanın kendisi açılsın.
        if (!launch(w.intent) && !launch(AppRepository.launchIntent(w.app))) {
            view.launchFailed()
            view.flash(getString(R.string.msg_cannot_open, w.title))
        }
    }

    override fun open(i: InputEntry) {
        // Açma yolları en olasıdan başlayarak sırayla denenir; TV yazılımı birini kabul etmezse sonraki denenir.
        for (intent in i.launch) if (launch(Intent(intent))) return
        view.flash(getString(R.string.msg_cannot_open, i.label))
    }

    /** Eftv'nin açılış ekranının üstüne yumuşak geçişle açar. */
    private fun launch(i: Intent) = start(i, ActivityOptions.makeCustomAnimation(this, android.R.anim.fade_in, 0).toBundle())

    override fun lastOpened(a: AppEntry): String? {
        val t = prefs.lastOpened(a.pkg)
        if (t == 0L) return null
        if (System.currentTimeMillis() - t < DateUtils.MINUTE_IN_MILLIS) return getString(R.string.just_now)
        return DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
    }

    override fun dockReordered(order: List<AppEntry>) {
        // Şu an kurulu olmayan (ör. güncellenen) sabitlenmiş uygulamalar listeden düşmesin.
        val shown = order.map { it.pkg }
        prefs.dock = shown + prefs.dock.orEmpty().filter { it !in shown }
    }

    override fun top(id: Int) {
        when (id) {
            HomeView.TOP_SEARCH -> openSearch()
            HomeView.TOP_NETWORK -> openNetwork()
            HomeView.TOP_SETTINGS -> openSettings()
        }
    }

    private fun openSearch() {
        val hidden = prefs.hidden
        val shown = apps.filter { it.pkg !in hidden }
        val opened = shown.filter { prefs.lastOpened(it.pkg) > 0 }.sortedByDescending { prefs.lastOpened(it.pkg) }
        val dock = prefs.dock.orEmpty().mapNotNull { pkg -> shown.firstOrNull { it.pkg == pkg } }
        val system = Device.searchIntent(this)
        view.openSearch((opened + dock).distinct().take(9), system?.let { i -> { q -> start(Intent(i).putExtra(SearchManager.QUERY, q)) } })
    }

    override fun addToDock() {
        val pick = { apps.filter { it.pkg !in prefs.dock.orEmpty() && it.pkg !in prefs.hidden } }
        if (pick().isEmpty()) {
            view.flash(getString(R.string.msg_dock_empty))
            return
        }
        view.panel.push(PanelPage(getString(R.string.add_app), null) {
            pick().map { a -> PanelRow(0, a.label, app = a) { pin(a); view.panel.close() } }
        })
        view.invalidate()
    }

    override fun menu(a: AppEntry) {
        view.panel.push(PanelPage(a.label, null, a) {
            val pinned = a.pkg in prefs.dock.orEmpty()
            buildList {
                add(PanelRow(R.drawable.ic_open, getString(R.string.menu_open)) { view.panel.close(); open(a) })
                if (pinned) {
                    add(PanelRow(R.drawable.ic_move, getString(R.string.menu_move)) { view.panel.close(); view.startMove(a) })
                    add(PanelRow(R.drawable.ic_pin, getString(R.string.menu_unpin)) { unpin(a); view.panel.close() })
                } else {
                    add(PanelRow(R.drawable.ic_pin, getString(R.string.menu_pin)) { pin(a); view.panel.close() })
                }
                add(PanelRow(R.drawable.ic_hide, getString(R.string.menu_hide), getString(R.string.menu_hide_sub)) {
                    prefs.hidden = prefs.hidden + a.pkg
                    view.panel.close()
                    publish()
                })
                add(PanelRow(R.drawable.ic_info, getString(R.string.menu_info)) {
                    settings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.pkg, null))
                })
                if (!a.system) add(PanelRow(R.drawable.ic_delete, getString(R.string.menu_uninstall)) {
                    view.panel.close()
                    @Suppress("DEPRECATION")
                    start(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.fromParts("package", a.pkg, null)))
                })
            }
        })
    }

    override fun inputMenu(i: InputEntry) {
        view.panel.push(PanelPage(i.label, null) {
            listOf(
                PanelRow(R.drawable.ic_open, getString(R.string.menu_open)) { view.panel.close(); open(i) },
                PanelRow(R.drawable.ic_hide, getString(R.string.input_hide), getString(R.string.input_hide_sub)) {
                    prefs.hiddenInputs = prefs.hiddenInputs + i.key
                    view.panel.close()
                    applyInputs()
                },
            )
        })
        view.invalidate()
    }

    private fun pin(a: AppEntry) {
        prefs.dock = prefs.dock.orEmpty() + a.pkg
        publish()
        loadForYou()
    }

    private fun unpin(a: AppEntry) {
        prefs.dock = prefs.dock.orEmpty() - a.pkg
        publish()
    }

    // ---- Ayarlar ----

    private fun openSettings() {
        view.panel.push(PanelPage(getString(R.string.top_settings), null) {
            val mem = Device.memory(this)
            val on = getString(R.string.on)
            val off = getString(R.string.off)
            buildList {
                add(PanelRow(R.drawable.ic_theme, getString(R.string.set_theme), value = getString(prefs.palette.nameRes)) { openThemes() })
                add(PanelRow(R.drawable.ic_photo, getString(R.string.set_wallpaper), value = getString(prefs.wallpaper.nameRes)) { openWallpapers() })
                val home = Device.defaultHome(this@HomeActivity)
                val name = if (home?.packageName == packageName) getString(R.string.app_name) else home?.loadLabel(packageManager)?.toString()
                add(PanelRow(R.drawable.ic_home, getString(R.string.set_default),
                    when {
                        Device.tvBlocksHome(this@HomeActivity) ->
                            getString(if (keyOn()) R.string.set_default_key else R.string.set_default_blocked)
                        name == null -> getString(R.string.set_default_none)
                        home?.packageName != packageName && Device.isHomeChosen(this@HomeActivity) -> getString(R.string.set_default_ignored, name)
                        else -> getString(R.string.set_default_now, name)
                    }) { if (Device.tvBlocksHome(this@HomeActivity)) view.flash(getString(R.string.msg_home_blocked)) else chooseHome() })
                // Android seçimi uyguluyorsa ikisine de gerek yok.
                if (home?.packageName != packageName) {
                    val wait = getString(R.string.set_key_wait)
                    fun state(v: Boolean) = if (!v) off else if (HomeKeyService.live == null) wait else on
                    add(PanelRow(R.drawable.ic_home, getString(R.string.set_key), getString(R.string.set_key_sub), state(prefs.homeKey)) {
                        prefs.homeKey = !prefs.homeKey
                        keyChanged(prefs.homeKey)
                    })
                    add(PanelRow(R.drawable.ic_tv, getString(R.string.set_boot), getString(R.string.set_boot_sub), state(prefs.openAtBoot)) {
                        prefs.openAtBoot = !prefs.openAtBoot
                        // Ayar açılır açılmaz değil, TV'nin sonraki gerçek açılışında çalışsın.
                        prefs.bootSeen = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)
                        keyChanged(prefs.openAtBoot)
                    })
                }
                add(PanelRow(R.drawable.ic_tv, getString(R.string.set_tv), getString(R.string.set_tv_sub)) { settings(Settings.ACTION_SETTINGS) })
                add(PanelRow(R.drawable.ic_wifi, getString(R.string.set_network)) { openNetwork() })
                add(PanelRow(R.drawable.ic_clean, getString(R.string.set_clean), getString(R.string.set_clean_sub, mem.freeMb, mem.totalMb)) { clean() })
                add(PanelRow(R.drawable.ic_clean, getString(R.string.set_clean_launch), getString(R.string.set_clean_launch_sub), if (prefs.cleanOnLaunch) on else off) {
                    prefs.cleanOnLaunch = !prefs.cleanOnLaunch
                    view.panel.refresh()
                })
                add(PanelRow(R.drawable.ic_motion, getString(R.string.set_motion), getString(R.string.set_motion_sub), if (prefs.motion) on else off) {
                    prefs.motion = !prefs.motion
                    view.motion = prefs.motion
                    view.panel.refresh()
                })
                add(PanelRow(
                    R.drawable.ic_open, getString(R.string.set_foryou),
                    getString(if (forYouOn() && content.all.isEmpty()) R.string.set_foryou_empty else R.string.set_foryou_sub), if (forYouOn()) on else off,
                ) { toggleForYou() })
                add(PanelRow(R.drawable.ic_tv, getString(R.string.set_inputs), getString(R.string.set_inputs_sub), if (prefs.inputRow) on else off) {
                    prefs.inputRow = !prefs.inputRow
                    applyInputs()
                    view.panel.refresh()
                })
                if (prefs.hiddenInputs.isNotEmpty()) {
                    add(PanelRow(R.drawable.ic_hide, getString(R.string.set_inputs_hidden), value = prefs.hiddenInputs.size.toString()) { openHiddenInputs() })
                }
                add(PanelRow(R.drawable.ic_tv, getString(R.string.set_ambient), getString(R.string.set_ambient_sub), if (prefs.ambient) on else off) {
                    prefs.ambient = !prefs.ambient
                    view.ambientEnabled = prefs.ambient
                    view.panel.refresh()
                })
                add(PanelRow(R.drawable.ic_hide, getString(R.string.set_hidden), value = prefs.hidden.size.toString()) { openHidden() })
                add(PanelRow(R.drawable.ic_back, getString(R.string.set_stock)) { openStockHome() })
                add(PanelRow(R.drawable.ic_info, getString(R.string.set_about, BuildConfig.VERSION_NAME), enabled = false) {})
            }
        })
        view.invalidate()
    }

    private fun keyOn() = prefs.homeKey && HomeKeyService.live != null

    private fun keyChanged(on: Boolean) {
        HomeKeyService.live?.listen()
        view.panel.refresh()
        if (!on || HomeKeyService.live != null) return
        view.panel.push(PanelPage(getString(R.string.key_page), getString(R.string.key_page_sub)) {
            listOf(
                PanelRow(R.drawable.ic_settings, getString(R.string.key_open), getString(R.string.key_open_sub)) { settings(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                PanelRow(R.drawable.ic_info, getString(R.string.key_adb), getString(R.string.key_adb_sub), enabled = false) {},
            )
        })
    }

    private fun forYouOn() = prefs.forYou && !safe && ForYou.allowed(this)

    private fun toggleForYou() {
        if (forYouOn()) {
            prefs.forYou = false
            forYou.stop()
            loadForYou()
        } else {
            prefs.forYou = true
            safe = false
            if (ForYou.allowed(this)) startForYou() else requestPermissions(arrayOf(ForYou.PERMISSION), 2)
        }
        view.panel.refresh()
    }

    private fun startForYou() {
        forYou.start()
        loadForYou()
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, results: IntArray) {
        if (ForYou.allowed(this)) startForYou() else view.flash(getString(R.string.msg_no_permission))
        view.panel.refresh()
    }

    private fun openThemes() = view.panel.push(PanelPage(getString(R.string.set_theme), null) {
        Palette.all.map { p ->
            PanelRow(0, getString(p.nameRes), value = if (p.id == prefs.palette.id) "•" else null, swatch = p) {
                prefs.palette = p
                view.palette = p.on(prefs.wallpaper)
                view.panel.refresh()
            }
        }
    })

    private fun openWallpapers() {
        val pictures = Wallpaper.all.map { w ->
            val p = prefs.palette
            Picture(if (w === Wallpaper.waves) Wallpaper.tone(p.high, p.wave) else Wallpaper.tone(w.top, w.bottom))
        }
        val page = PanelPage(getString(R.string.set_wallpaper), getString(R.string.set_wallpaper_sub), clear = true) {
            Wallpaper.all.mapIndexed { i, w ->
                val sub = when {
                    w === Wallpaper.waves -> getString(R.string.wall_waves_sub)
                    w.by != null -> getString(R.string.wall_by, w.by)
                    else -> null
                }
                PanelRow(0, getString(w.nameRes), sub, value = if (w === prefs.wallpaper) getString(R.string.wall_chosen) else null, picture = pictures[i]) {
                    prefs.wallpaper = w
                    view.wallpaper = w
                    view.palette = prefs.palette.on(w)
                    view.panel.refresh()
                }
            }
        }
        page.index = Wallpaper.all.indexOf(prefs.wallpaper)
        view.panel.push(page)
        // Küçük resimler sırayla gelir. Son istenen önce işlendiği için ekrandaki satırlar en sona yazılır.
        for (i in Wallpaper.all.indices.sortedByDescending { kotlin.math.abs(it - page.index) }) {
            val w = Wallpaper.all[i]
            if (w.photo == 0) continue
            Work.art.execute {
                val b = Wallpaper.decode(resources, w.photo, 8) ?: return@execute
                Work.main.post { pictures[i].image = b; view.invalidate() }
            }
        }
    }

    private fun openHidden() {
        if (prefs.hidden.isEmpty()) {
            view.flash(getString(R.string.set_hidden_none))
            return
        }
        view.panel.push(PanelPage(getString(R.string.set_hidden), getString(R.string.set_hidden_sub)) {
            apps.filter { it.pkg in prefs.hidden }.map { a ->
                PanelRow(0, a.label, app = a) {
                    prefs.hidden = prefs.hidden - a.pkg
                    publish()
                    if (apps.any { it.pkg in prefs.hidden }) view.panel.refresh() else view.panel.pop()
                }
            }
        })
    }

    private fun openHiddenInputs() {
        // Giriş artık bildirilmiyorsa (cihaz değişmiş olabilir) kaydı sessizce temizle.
        if (allInputs.none { it.key in prefs.hiddenInputs }) {
            prefs.hiddenInputs = emptySet()
            view.panel.refresh()
            return
        }
        view.panel.push(PanelPage(getString(R.string.set_inputs_hidden), getString(R.string.set_hidden_sub)) {
            allInputs.filter { it.key in prefs.hiddenInputs }.map { i ->
                PanelRow(i.icon, i.label) {
                    prefs.hiddenInputs = prefs.hiddenInputs - i.key
                    applyInputs()
                    if (allInputs.any { it.key in prefs.hiddenInputs }) view.panel.refresh() else view.panel.pop()
                }
            }
        })
    }

    private fun clean() {
        val before = Device.memory(this).freeMb
        val list = apps
        Work.io.execute {
            Device.freeMemory(applicationContext, list)
            // Süreçlerin kapanıp belleğin geri dönmesi için kısa bir süre.
            Work.main.postDelayed({
                val freed = Device.memory(this).freeMb - before
                view.flash(if (freed > 5) getString(R.string.msg_cleaned, freed) else getString(R.string.msg_clean_none))
                view.panel.refresh()
            }, 900)
        }
    }

    private fun openNetwork() {
        if (!start(Intent(Settings.ACTION_WIFI_SETTINGS))) settings(Settings.ACTION_WIRELESS_SETTINGS)
    }

    /** Seçimi her zaman Android'in kendi ekranı yapar ve kullanıcı onaylar. */
    private fun chooseHome() {
        if (Build.VERSION.SDK_INT >= 29 && !(declined && Device.homeSettings(this) != null)) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST_HOME)
                    askedAt = SystemClock.elapsedRealtime()
                    return
                } catch (e: Exception) {
                    // TV yazılımında rol ekranı çıkarılmış olabilir; ayar ekranını dene.
                }
            }
        }
        openHomeSettings()
    }

    private var askedAt = 0L

    /** "Bir daha sorma" denmişse soru hiç görünmez; vazgeçildikten sonraki basışta doğrudan ayar sayfası açılır. */
    private var declined = false

    private fun openHomeSettings() {
        val screen = Device.homeSettings(this)
        if (screen == null || !start(screen)) view.flash(getString(R.string.msg_no_home_setting))
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        declined = result != RESULT_OK
        // Bu kadar çabuk dönmüşse soru gösterilmemiştir.
        if (declined && SystemClock.elapsedRealtime() - askedAt < 800) openHomeSettings()
        // Üretici launcher'ı yüksek öncelikle kayıtlıysa sistem seçimi kabul eder ama uygulamaz.
        if (result == RESULT_OK && !Device.isDefaultHome(this)) view.flash(getString(R.string.msg_home_ignored))
        view.panel.refresh()
    }

    private fun openStockHome() {
        val home = Device.stockHome(this)
        if (home == null || !start(home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) view.flash(getString(R.string.msg_no_stock))
    }

    private fun settings(action: String, data: Uri? = null) {
        if (!start(Intent(action, data))) view.flash(getString(R.string.msg_no_settings))
    }

    private fun start(i: Intent, options: Bundle? = null): Boolean = try {
        startActivity(i, options)
        true
    } catch (e: Exception) {
        // ActivityNotFound, ya da dışa açık olmayan ekran için SecurityException.
        false
    }

    companion object {
        private const val REQUEST_HOME = 1
        private const val RELEASE_MS = 20_000L
        private var live: WeakReference<HomeActivity>? = null

        /** Eftv şu an ekranda mı? */
        var inFront = false
            private set

        /** İzin, Ayarlar açıkken telefondan verilmiş olabilir. */
        fun refreshPanel() {
            val a = live?.get() ?: return
            a.view.panel.refresh()
            a.view.invalidate()
        }
    }
}
