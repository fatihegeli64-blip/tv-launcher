package tv.dalga.launcher

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.app.ActivityOptions
import android.app.SearchManager
import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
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

class HomeActivity : Activity(), HomeView.Host {
    private lateinit var prefs: Prefs
    private lateinit var repo: AppRepository
    private lateinit var store: ArtStore
    private lateinit var view: HomeView
    private lateinit var inputs: Inputs
    private lateinit var network: NetworkWatch
    private lateinit var forYou: ForYou
    @Volatile private var content = Content.EMPTY
    private lateinit var launcherApps: LauncherApps

    /** Kurulu olanların tümü; gizliler dahil. */
    private var apps = emptyList<AppEntry>()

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
        prefs = Prefs(this)
        val renderer = ArtRenderer(this, resources.getFont(R.font.body_bold))
        repo = AppRepository(applicationContext, renderer)
        store = ArtStore(this, renderer)
        view = HomeView(this, store, this).apply {
            palette = prefs.palette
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
        if (prefs.steppedAside) {
            prefs.steppedAside = false
            view.flash(getString(R.string.msg_stepped_aside))
        }

        inputs = Inputs(this) { loadInputs() }
        forYou = ForYou(applicationContext, renderer) { loadForYou() }
        network = NetworkWatch(this) { icon, label ->
            view.setNetwork(icon, getString(label))
            if (icon != R.drawable.ic_offline) retryPosters()
        }
        launcherApps = getSystemService(LauncherApps::class.java)
        launcherApps.registerCallback(packages, Work.main)
        rescan()
    }

    override fun onDestroy() {
        launcherApps.unregisterCallback(packages)
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        registerReceiver(ticker, IntentFilter(Intent.ACTION_TIME_TICK).apply {
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        updateClock()
        network.start()
        if (prefs.inputs) {
            inputs.start()
            loadInputs()
        }
        if (prefs.forYou) forYou.start()
        loadForYou()
    }

    override fun onStop() {
        stoppedAt = SystemClock.elapsedRealtime()
        unregisterReceiver(ticker)
        network.stop()
        inputs.stop()
        forYou.stop()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Ekran geçişi bitmeden yeni ekran açılmasın.
        Work.main.post(::routeReturned)
        // İzin ekran açıkken verilmiş olabilir: kurulum betiği verirken koruma Eftv'yi çoktan öne getirmiş olur.
        if (prefs.forYou && forYou.start()) loadForYou()
        view.speak = getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN).isNotEmpty()
        view.resumeScene()
        // Sistem ayarlarından dönülmüş olabilir.
        view.panel.refresh()
        view.invalidate()
    }

    override fun onPause() {
        view.pauseScene()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Ana Ekran tuşuyla dönüldü; bekleyen yol denenmesin.
        routes.clear()
        homePressed = true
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

    private fun loadInputs() = Work.io.execute {
        val list = if (prefs.inputs) inputs.load() else emptyList()
        Work.main.post { view.setInputs(list) }
    }

    private fun loadForYou() {
        // Uygulama listesi gelmeden içeriklerin sahibi bilinmez; liste gelince yeniden çağrılır.
        if (!prefs.forYou || apps.isEmpty()) {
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

    /** Açılmakta olan giriş; açılamazsa diğer yollar bunun için gösterilir. */
    private var opening: InputEntry? = null

    override fun open(i: InputEntry) {
        opening = i
        val live = i.uri == null
        routes.clear()
        // Kullanıcının seçtiği yol, sonra TV'nin kendi uygulaması: görüntü ayarları ve teletekst orada.
        val chosen = prefs.route(live)
        picked = null
        if (chosen != Inputs.OWN) {
            chosen?.let(ComponentName::unflattenFromString)?.let { routes += Inputs.screen(it.packageName, it.className, i.uri) }
            routes += Inputs.viewers(this, i)
        }
        if (!live || chosen == Inputs.OWN) return nextRoute()
        Work.io.execute {
            val found = Inputs.liveApps(this)
            Work.main.post { if (opening === i) { routes += found; nextRoute() } }
        }
    }

    /** Sırada bekleyen açma yolları. TV'nin bir ekranı açılıp hemen kapanırsa sıradaki denenir. */
    private val routes = ArrayDeque<Intent>()
    private var trying: Intent? = null

    /** Kullanıcının panelden seçtiği yol; bir süre kullanılırsa kalıcı olur. */
    private var picked: String? = null
    private var stoppedAt = 0L
    private var homePressed = false

    private fun nextRoute() {
        val i = opening ?: return
        trying = null
        while (true) {
            val intent = routes.removeFirstOrNull() ?: break
            val name = intent.component!!.flattenToShortString()
            if (!start(intent)) { prefs.note("${i.label}|$name −"); continue }
            prefs.note("${i.label}|$name")
            trying = intent
            stoppedAt = 0
            return
        }
        // Kanal listesi, öneriler satırıyla aynı izinle okunur.
        if (i.uri == null && !ForYou.allowed(this)) requestPermissions(arrayOf(ForYou.PERMISSION), REQUEST_CHANNELS) else play(i)
    }

    /** Eftv yeniden önde: denenen ekran gerçekten açılmış mıydı? */
    private fun routeReturned() {
        if (trying == null && picked == null) { homePressed = false; return }
        val away = if (stoppedAt == 0L) 0L else SystemClock.elapsedRealtime() - stoppedAt
        if (trying != null && away < 1500 && !homePressed) {
            prefs.note("${opening?.label}|${trying?.component?.flattenToShortString()} ×")
            picked = null
            nextRoute()
            return
        }
        // Kanal adresi isteyen ekranlar her seferinde yeniden bulunur; adı tek başına yetmez.
        val worked = picked ?: trying?.takeIf { it.data == null }?.component?.flattenToString()
        if (away > 20_000 && worked != null) prefs.setRoute(opening?.uri == null, worked)
        trying = null
        picked = null
        homePressed = false
    }

    override fun menu(i: InputEntry) {
        opening = i
        inputFailed(i, getString(R.string.live_ways))
    }

    private fun pick(i: InputEntry, a: ActivityInfo?) {
        view.panel.close()
        opening = i
        routes.clear()
        if (a != null) routes += Inputs.screen(a.packageName, a.name, i.uri)
        picked = a?.let { ComponentName(it.packageName, it.name).flattenToString() } ?: Inputs.OWN
        nextRoute()
    }

    private fun play(i: InputEntry) {
        @Suppress("DEPRECATION")
        startActivityForResult(InputActivity.intent(this, i), REQUEST_INPUT)
    }

    private fun inputFailed(i: InputEntry, sub: String = getString(R.string.live_failed)) {
        Work.io.execute {
            val found = Inputs.screens(this).take(6).map { it to it.loadLabel(packageManager).toString() }
            Work.main.post { if (!isDestroyed && !view.panel.isOpen) showWays(i, sub, found) }
        }
    }

    private fun showWays(i: InputEntry, sub: String, found: List<Pair<ActivityInfo, String>>) {
        view.panel.push(PanelPage(i.label, sub) {
            buildList {
                for ((a, name) in found) add(PanelRow(R.drawable.ic_tv, name, a.name.substringAfterLast('.')) { pick(i, a) })
                add(PanelRow(R.drawable.ic_back, getString(R.string.live_with_stock), getString(R.string.live_with_stock_sub)) { view.panel.close(); openStockHome() })
                add(PanelRow(R.drawable.ic_motion, getString(R.string.live_with_own)) { pick(i, null) })
                add(PanelRow(R.drawable.ic_info, getString(R.string.set_report), getString(R.string.set_report_sub)) { openReport() })
            }
        })
        view.invalidate()
    }

    /** Ayarlar'daki sayfa: girişler ana ekranda görünmese de buradan açılır. */
    private fun openInputs() = Work.io.execute {
        val list = inputs.load()
        Work.main.post {
            if (isDestroyed || !view.panel.isOpen) return@post
            view.panel.push(PanelPage(getString(R.string.set_inputs), null) {
                buildList {
                    for (i in list) add(PanelRow(i.icon, i.label, i.sub) { view.panel.close(); open(i) })
                    add(PanelRow(R.drawable.ic_home, getString(R.string.set_inputs_home), value = getString(if (prefs.inputs) R.string.on else R.string.off)) {
                        prefs.inputs = !prefs.inputs
                        if (prefs.inputs) inputs.start() else inputs.stop()
                        loadInputs()
                        view.panel.refresh()
                    })
                    add(PanelRow(R.drawable.ic_info, getString(R.string.set_report), getString(R.string.set_report_sub)) { openReport() })
                }
            })
            view.invalidate()
        }
    }

    private fun openReport() {
        Work.io.execute {
            val rows = Inputs.report(this, inputs.load()).map { (name, value) -> PanelRow(R.drawable.ic_info, name, value) {} }
            Work.main.post {
                if (isDestroyed || !view.panel.isOpen) return@post
                view.panel.push(PanelPage(getString(R.string.set_report), null) { rows })
                view.invalidate()
            }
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
            val isHome = Device.isDefaultHome(this)
            buildList {
                add(PanelRow(R.drawable.ic_hdmi, getString(R.string.set_inputs), getString(R.string.set_inputs_sub)) { openInputs() })
                add(PanelRow(R.drawable.ic_theme, getString(R.string.set_theme), value = getString(prefs.palette.nameRes)) { openThemes() })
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
                add(PanelRow(R.drawable.ic_tv, getString(R.string.set_ambient), getString(R.string.set_ambient_sub), if (prefs.ambient) on else off) {
                    prefs.ambient = !prefs.ambient
                    view.ambientEnabled = prefs.ambient
                    view.panel.refresh()
                })
                add(PanelRow(R.drawable.ic_hide, getString(R.string.set_hidden), value = prefs.hidden.size.toString()) { openHidden() })
                val owns = Device.ownsHomeKey(this@HomeActivity)
                add(PanelRow(R.drawable.ic_home, getString(R.string.set_home_key), getString(R.string.set_home_key_sub), getString(if (owns) R.string.app_name else R.string.home_key_tv)) {
                    Device.setHomeKey(this@HomeActivity, !owns)
                    view.flash(getString(if (owns) R.string.msg_home_key_tv else R.string.msg_home_key_eftv))
                    view.panel.refresh()
                })
                // Görev TV'deyken varsayılan yapmanın ve korumanın bir etkisi olmaz.
                if (owns) {
                    add(
                        if (isHome) PanelRow(R.drawable.ic_pin, getString(R.string.set_default_on), enabled = false) {}
                        else PanelRow(R.drawable.ic_pin, getString(R.string.set_default)) { requestHome() },
                    )
                    add(PanelRow(R.drawable.ic_shield, getString(R.string.set_guard), getString(R.string.set_guard_sub), if (Device.isGuardOn(this@HomeActivity)) on else off) {
                        settings(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    })
                }
                add(PanelRow(R.drawable.ic_back, getString(R.string.set_stock)) { openStockHome() })
                add(PanelRow(R.drawable.ic_info, getString(R.string.set_about, BuildConfig.VERSION_NAME), enabled = false) {})
            }
        })
        view.invalidate()
    }

    private fun forYouOn() = prefs.forYou && ForYou.allowed(this)

    private fun toggleForYou() {
        if (forYouOn()) {
            prefs.forYou = false
            forYou.stop()
            loadForYou()
        } else {
            prefs.forYou = true
            if (ForYou.allowed(this)) startForYou() else requestPermissions(arrayOf(ForYou.PERMISSION), 2)
        }
        view.panel.refresh()
    }

    private fun startForYou() {
        forYou.start()
        loadForYou()
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<out String>, results: IntArray) {
        if (request == REQUEST_CHANNELS) {
            opening?.let { if (ForYou.allowed(this)) play(it) else inputFailed(it) }
            return
        }
        if (ForYou.allowed(this)) startForYou() else view.flash(getString(R.string.msg_no_permission))
        view.panel.refresh()
    }

    private fun openThemes() = view.panel.push(PanelPage(getString(R.string.set_theme), null) {
        Palette.all.map { p ->
            PanelRow(0, getString(p.nameRes), value = if (p.id == prefs.palette.id) "•" else null, swatch = p) {
                prefs.palette = p
                view.palette = p
                view.panel.refresh()
            }
        }
    })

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

    private fun requestHome() {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = getSystemService(RoleManager::class.java)
            if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                try {
                    startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), REQUEST_HOME)
                    return
                } catch (e: Exception) {
                    // TV yazılımında rol ekranı çıkarılmış olabilir; ayar ekranını dene.
                }
            }
        }
        if (!start(Intent(Settings.ACTION_HOME_SETTINGS))) view.flash(getString(R.string.msg_no_home_setting))
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(request: Int, result: Int, data: Intent?) {
        if (request == REQUEST_INPUT) {
            val i = opening ?: return
            val byHand = picked != null
            // Görüntü hiç gelmediyse bu yol kalıcı olmasın.
            if (result != RESULT_OK) picked = null
            when (result) {
                // Yayını TV'nin kendi arayüzü her zaman açabilir; arada bir şey sorulmasın.
                InputActivity.RESULT_FAILED -> if (i.uri != null || byHand || !openStockHome()) inputFailed(i)
                InputActivity.RESULT_ASKED -> inputFailed(i, getString(R.string.live_ways))
            }
            return
        }
        // Üretici launcher'ı yüksek öncelikle kayıtlıysa sistem seçimi kabul eder ama uygulamaz.
        if (result == RESULT_OK && !Device.isDefaultHome(this)) view.flash(getString(R.string.msg_home_ignored))
        view.panel.refresh()
    }

    private fun openStockHome(): Boolean {
        val home = AppRepository.otherHomes(this).firstOrNull()
        HomeGuardService.allowStockHome()
        val opened = home != null &&
            start(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(home.packageName, home.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (!opened) view.flash(getString(R.string.msg_no_stock))
        return opened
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

    private companion object {
        const val REQUEST_HOME = 1
        const val REQUEST_CHANNELS = 3
        const val REQUEST_INPUT = 4
    }
}
