package tv.dalga.launcher

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SoundEffectConstants
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Ana ekranın tamamı. Tek bir View; alt görünüm, layout geçişi ve inflate yok. Konumlar her karede yaylardan
 * hesaplanır, durağan ekranda hiç kare çizilmez.
 *
 * Tüm ölçüler 960x540'lık bir sahneye göredir ve [u] ile piksele çevrilir; TV'nin bildirdiği dpi'a güvenilmez.
 */
@SuppressLint("ViewConstructor")
open class HomeView(
    ctx: Context,
    private val art: ArtStore,
    private val host: Host,
    hardware: Boolean = true,
) : View(ctx) {

    interface Host {
        fun open(a: AppEntry)
        fun open(w: WatchEntry)
        fun open(i: InputEntry)
        /** Üst bölüm bu uygulamaya geçti; içeriklerinin afişleri gerekiyor. */
        fun shelfShown(a: AppEntry)
        fun menu(a: AppEntry)
        fun inputMenu(i: InputEntry)
        fun addToDock()
        fun top(id: Int)
        fun dockReordered(order: List<AppEntry>)
        fun lastOpened(a: AppEntry): String?
    }

    /** Yukarıdan aşağıya sırayla. */
    enum class Section { TOP, SHELF, DOCK, WATCH, INPUTS, GRID }

    /** Odaklanabilir bir öğe. f: odak miktarı; sınırlar son çizilen konumdur, fare ve dokunma için. */
    class Cell(
        @JvmField val app: AppEntry?,
        @JvmField val watch: WatchEntry? = null,
        @JvmField val id: Int = 0,
        @JvmField val input: InputEntry? = null,
    ) {
        @JvmField val art: Artwork? = app ?: watch
        @JvmField val f = Spring(0f, 22f)
        @JvmField val box = RectF()
        /** Yer değiştirirken eski konumdan kayma payı. */
        @JvmField val slip = Spring(0f, 22f, 0.1f)
        @JvmField var text = ""
        @JvmField var textW = 0f
        @JvmField var sub = ""
    }

    var palette: Palette = Palette.all[0]
        set(v) {
            field = v
            icons.clear()
            showBackdrop(true)
            invalidate()
        }
    /** [palette] atanınca ekrana gelir; ikisi birlikte değişebilsin diye burada çizim istenmez. */
    var wallpaper: Wallpaper
        get() = backdrop.wallpaper
        set(v) { backdrop.wallpaper = v }
    var motion = true

    private val display: Typeface = resources.getFont(R.font.display)
    private val regular: Typeface = resources.getFont(R.font.body)
    private val bold: Typeface = resources.getFont(R.font.body_bold)
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = display; fontFeatureSettings = "tnum" }
    private val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = regular }
    private val boldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = bold }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val image = Paint(Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val icons = Icons(resources)
    private val backdrop = Backdrop(resources, hardware).apply { onReady = { invalidate() } }
    val panel = Panel(icons, art, TextPaint(titlePaint), TextPaint(boldPaint))
    val search = SearchPane(
        icons, TextPaint(titlePaint), TextPaint(boldPaint),
        SearchPane.Words(
            context.getString(R.string.search_hint), context.getString(R.string.search_recent), context.getString(R.string.search_results),
            context.getString(R.string.search_none), context.getString(R.string.search_none_sub), context.getString(R.string.key_space),
            context.getString(R.string.key_delete), context.getString(R.string.key_clear), context.getString(R.string.search_system),
        ),
        object : SearchPane.Cards {
            override fun cell(a: Artwork) = Cell(a as? AppEntry, watch = a as? WatchEntry).also(::nameCard)
            override fun draw(c: Canvas, cell: Cell, x: Float, y: Float, alpha: Float) = drawCard(c, cell, x + CARD_W / 2, y + CARD_H / 2, 0f, alpha)
        },
    )

    private var u = 2f
    private val src = Rect()
    private val dst = RectF()
    private val glow = makeGlow()

    private var top = emptyList<Cell>()
    private var dock = emptyList<Cell>()
    private var watch = emptyList<Cell>()
    private var inputs = emptyList<Cell>()
    private var grid = emptyList<Cell>()

    /** Ana ekran sırasında üstünde durulan uygulamanın içerikleri. */
    private var shelf = emptyList<Cell>()
    private var shelfApp: AppEntry? = null
    private var shelves = emptyMap<String, List<WatchEntry>>()
    private var networkIcon = R.drawable.ic_offline

    var section = Section.DOCK
        private set
    private var topIndex = 0
    private var shelfIndex = 0
    private var dockIndex = 0
    private var watchIndex = 0
    private var inputsIndex = 0
    private var gridIndex = 0
    var moving = false
        private set

    private val camera = Spring(0f, 16f, 0.1f)
    private val dockScroll = Spring(0f, 18f, 0.1f)
    private val watchScroll = Spring(0f, 18f, 0.1f)
    private val inputsScroll = Spring(0f, 18f, 0.1f)
    private val shelfScroll = Spring(0f, 18f, 0.1f)

    /** Büyük kartların ve yerlerine geçen başlığın görünürlüğü, 0..1. */
    private val shelfT = Spring(0f, 18f)
    private val textT = Spring(1f, 18f)

    /** Odağın yatay yerine göre arka planın ters yöne kayması, 0..1. */
    private val drift = Spring(0f, 8f, 0.004f)

    /** Ana ekran sırasının ilk belirişi. */
    private val intro = Spring(0f, 5f)

    /** Kutudan tam ekrana açılış, 0..1. */
    private val splash = Spring(0f, 13f)
    private var splashCell: Cell? = null
    private val splashFrom = RectF()

    /** Bekleme ekranı, 0..1. */
    private val ambient = Spring(0f, 4f)
    private val ambientClock = Spring(1f, 4f)
    private var ambientStep = 0
    var ambientEnabled = true
        set(v) { field = v; wake() }
    val isAmbient get() = ambient.target == 1f

    private val hero = Spring(1f, 14f)
    private val press = Spring(0f, 30f)
    private val toast = Spring(0f, 18f)

    private var heroTitle = ""
    private var heroSub = ""
    private var toastText = ""
    private var clock = ""
    private var clockPrev = ""
    // Dakika değişince değişen rakam yukarı yuvarlanır; 0 başlar, 1'e gider.
    private val clockRoll = Spring(1f, 9f)
    private var date = ""
    private val allApps = context.getString(R.string.all_apps)
    private val forYou = context.getString(R.string.for_you)
    private val inputsLabel = context.getString(R.string.inputs)
    private val opening = context.getString(R.string.opening)

    /** Cihaz kare yetiştiremiyorsa süslemeler kapanır (bkz. [judge]). */
    var lite = false
        private set
    private var frames = 0
    private var slowFrames = 0
    private val backdropAt = RectF()

    private var lastFrame = 0L
    private val settleBackdrop = Runnable { settleShelf(); showBackdrop(false) }
    private val hideToast = Runnable { toast.target = 0f; invalidate() }
    private val startAmbient = Runnable { enterAmbient() }
    private val giveUpLaunch = Runnable { launchFailed() }

    /** Ekran okuyucu açıksa odak değişimleri seslendirilir. */
    var speak = false

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
        art.onReady = { invalidate() }
    }

    // ---- Veri ----

    /** Odak, sıra değişse de aynı uygulamada kalır. */
    fun setApps(dockApps: List<AppEntry>, all: List<AppEntry>) {
        val dockPkg = dock.getOrNull(dockIndex)?.app?.pkg
        val gridPkg = grid.getOrNull(gridIndex)?.app?.pkg
        dock = dockApps.map { a -> dock.firstOrNull { it.app === a } ?: Cell(a) } +
            (dock.lastOrNull()?.takeIf { it.id == ADD } ?: Cell(null, id = ADD))
        grid = all.map { a -> grid.firstOrNull { it.app === a } ?: Cell(a) }
        dockIndex = dock.indexOfFirst { it.app != null && it.app.pkg == dockPkg }.takeIf { it >= 0 } ?: dockIndex.coerceIn(0, dock.size - 1)
        gridIndex = grid.indexOfFirst { it.app?.pkg == gridPkg }.takeIf { it >= 0 } ?: gridIndex.coerceIn(0, max(0, grid.size - 1))
        if (section == Section.GRID && grid.isEmpty()) section = Section.DOCK
        if (dockApps.isNotEmpty()) intro.target = 1f
        measureLabels()
        if (search.isOpen) search.refresh(searchable())
        focusChanged(false)
    }

    fun setWatch(list: List<WatchEntry>) {
        val old = watch
        watch = list.map { w -> old.firstOrNull { it.watch === w } ?: Cell(null, watch = w) }
        watchIndex = watchIndex.coerceIn(0, max(0, watch.size - 1))
        if (section == Section.WATCH && watch.isEmpty()) section = Section.DOCK
        if (search.isOpen) search.refresh(searchable())
        focusChanged(false)
    }

    /** Canlı TV, HDMI ve AV kısayolları. Boş liste satırı gizler. */
    fun setInputs(list: List<InputEntry>) {
        val key = inputs.getOrNull(inputsIndex)?.input?.key
        inputs = list.map { e -> inputs.firstOrNull { it.input?.key == e.key } ?: Cell(null, input = e) }
        inputsIndex = inputs.indexOfFirst { it.input?.key == key }.takeIf { it >= 0 } ?: inputsIndex.coerceIn(0, max(0, inputs.size - 1))
        if (section == Section.INPUTS && inputs.isEmpty()) section = Section.DOCK
        measureLabels()
        focusChanged(false)
    }

    fun setShelves(map: Map<String, List<WatchEntry>>) {
        shelves = map
        shelfApp?.let { a ->
            shelf = map[a.pkg].orEmpty().map { w -> shelf.firstOrNull { it.watch === w } ?: Cell(null, watch = w).also(::nameBig) }
            shelfIndex = shelfIndex.coerceIn(0, max(0, shelf.size - 1))
            host.shelfShown(a)
        }
        if (section == Section.SHELF && shelf.isEmpty()) section = Section.DOCK
        focusChanged(false)
    }

    /** Büyük kartlar bu anda [app] için gösterilebilir mi? */
    private fun hasShelf(app: AppEntry?) = !moving && section <= Section.DOCK && app != null && !shelves[app.pkg].isNullOrEmpty()

    /** Odak bir uygulamada durdu: üst bölüm ona geçer. Hızlı gezinirken aradakilerin afişleri yüklenmez. */
    private fun settleShelf() {
        val app = dock.getOrNull(dockIndex)?.app ?: return
        if (moving) return
        if (shelfApp?.pkg != app.pkg) {
            shelf = shelves[app.pkg].orEmpty().map { w -> Cell(null, watch = w).also(::nameBig) }
            shelfIndex = 0
            shelfScroll.snap(0f)
            shelfT.snap(0f)
            shelfApp = app
            host.shelfShown(app)
        }
        shelfT.target = if (hasShelf(app)) 1f else 0f
        invalidate()
    }

    /** [items]: soldan sağa üst çubuk düğmeleri, kimlik ve etiket. */
    fun setTop(items: List<Pair<Int, String>>) {
        top = items.map { (id, label) -> Cell(null, id = id).apply { text = label } }
        topIndex = top.size - 1
        measureLabels()
        focusChanged(false)
    }

    fun setNetwork(icon: Int, label: String) {
        networkIcon = icon
        top.firstOrNull { it.id == TOP_NETWORK }?.text = label
        measureLabels()
        invalidate()
    }

    fun setClock(time: String, day: String) {
        if (time == clock && day == date) return
        if (time != clock) {
            if (motion && clock.isNotEmpty() && clock.length == time.length) {
                clockPrev = clock
                clockRoll.snap(0f)
                clockRoll.target = 1f
            } else {
                clockPrev = time
                clockRoll.snap(1f)
            }
            clock = time
        }
        date = day
        if (isAmbient) nextAmbient()
        invalidate()
    }

    fun flash(message: String) {
        toastText = message
        toast.target = 1f
        removeCallbacks(hideToast)
        postDelayed(hideToast, maxOf(2800L, message.length * 65L))
        invalidate()
    }

    fun focusedApp(): AppEntry? = if (search.isOpen) search.current?.app else current()?.app

    // ---- Arama ----

    /** [system]: yazılanla TV'nin kendi aramasını açar; TV'de arama yoksa null. */
    fun openSearch(recents: List<AppEntry>, system: ((String) -> Unit)?) {
        finishMove()
        search.show(searchable(), recents, system)
        searchChanged(true)
    }

    private fun searchable(): List<Artwork> =
        grid.mapNotNull { it.app } + (watch.mapNotNull { it.watch } + shelves.values.flatten()).distinct()

    private fun searchChanged(announce: Boolean) {
        drift.target = if (search.inHits) 1f else 0.2f
        @Suppress("DEPRECATION")
        if (speak && announce) announceForAccessibility(search.spoken())
        removeCallbacks(settleBackdrop)
        postDelayed(settleBackdrop, 130)
        invalidate()
    }

    private fun closeSearch() {
        search.close()
        focusChanged(true)
    }

    /** Ana Ekran tuşu: her şeyi kapat, başa dön. */
    fun goHome() {
        wake()
        panel.close()
        search.close()
        finishMove()
        press.target = 0f
        section = Section.DOCK
        // Uygulamadan dönülüyorsa odak o uygulamada kalır, ana ekrandayken basılırsa başa döner.
        val from = splashCell?.takeIf { splash.target == 1f }?.app
        dockIndex = dock.indexOfFirst { it.app != null && it.app === from }.coerceAtLeast(0)
        focusChanged(true)
    }

    /** Başka bir uygulamadan dönüldü. */
    fun resumeScene() {
        press.snap(0f)
        lastFrame = 0L
        endLaunch()
        wake()
        focusChanged(false)
    }

    /** Ekrandan çıkıldı; bekleme sayacı durur. */
    fun pauseScene() {
        removeCallbacks(startAmbient)
        removeCallbacks(giveUpLaunch)
    }

    fun startMove(a: AppEntry) {
        val i = dock.indexOfFirst { it.app === a }
        if (i < 0) return
        search.close()
        section = Section.DOCK
        dockIndex = i
        moving = true
        focusChanged(false)
    }

    private fun finishMove() {
        if (!moving) return
        moving = false
        host.dockReordered(dock.mapNotNull { it.app })
        focusChanged(false)
    }

    // ---- Açılış geçişi ----

    private fun beginLaunch(cell: Cell) {
        splashCell = cell
        splashFrom.set(cell.box)
        splash.target = 1f
        // Uygulama hiç pencere açmazsa ekran kapalı kalmasın.
        removeCallbacks(giveUpLaunch)
        postDelayed(giveUpLaunch, 6000)
    }

    private fun endLaunch() {
        removeCallbacks(giveUpLaunch)
        splash.target = 0f
        // Kutu hâlâ ekrandaysa uygulama onun içine kapanır, değilse yalnızca söner.
        val c = splashCell
        if (c == null || c !== if (search.isOpen) search.current else current()) splashFrom.setEmpty()
    }

    /** Açma başarısız oldu; ekranı geri getir. */
    fun launchFailed() {
        endLaunch()
        invalidate()
    }

    // ---- Bekleme ekranı ----

    /** Her tuş ve dokunuşta çağrılır. Bekleme ekranı açıksa kapatır ve true döner. */
    private fun wake(): Boolean {
        removeCallbacks(startAmbient)
        if (ambientEnabled) postDelayed(startAmbient, AMBIENT_AFTER_MS)
        if (!isAmbient) return false
        ambient.target = 0f
        intro.snap(0.2f)
        intro.target = 1f
        showBackdrop(false)
        invalidate()
        return true
    }

    private fun enterAmbient() {
        if (moving || splash.target == 1f) { wake(); return }
        panel.close()
        search.close()
        toast.target = 0f
        ambient.target = 1f
        nextAmbient()
    }

    /** Dakikada bir: saat yer değiştirir (panelde iz bırakmasın), arka plan sıradaki görselin rengine geçer. */
    private fun nextAmbient() {
        ambientStep++
        ambientClock.snap(0f)
        ambientClock.target = 1f
        val pool = watch.size + dock.size - 1
        if (pool > 0) {
            val i = ambientStep % pool
            backdrop.show(palette, if (i < watch.size) watch[i].watch else dock[i - watch.size].app)
        }
        invalidate()
    }

    /** Kullanılmayan kartları bırakır. */
    fun trimMemory(all: Boolean) {
        backdrop.trim()
        art.trim(if (all) 0 else 4 * 1024 * 1024)
    }

    // ---- Odak ----

    private fun current(): Cell? = when (section) {
        Section.TOP -> top.getOrNull(topIndex)
        Section.SHELF -> shelf.getOrNull(shelfIndex)
        Section.DOCK -> dock.getOrNull(dockIndex)
        Section.WATCH -> watch.getOrNull(watchIndex)
        Section.INPUTS -> inputs.getOrNull(inputsIndex)
        Section.GRID -> grid.getOrNull(gridIndex)
    }

    /** İçerik satırındayken sahne bu kadar kayar; başlık alanı yerinde kalır, satır onun altına gelir. */
    private fun pin() = if (watch.isEmpty()) 0f else ROW_TOP + FOCUS_H / 2 - 338f

    private fun focusChanged(animateHero: Boolean) {
        val cur = current()
        aim(top, cur); aim(shelf, cur); aim(dock, cur); aim(watch, cur); aim(inputs, cur); aim(grid, cur)
        val on = dock.getOrNull(dockIndex)?.app
        textT.target = if (hasShelf(on)) 0f else 1f
        shelfT.target = if (hasShelf(on) && shelfApp?.pkg == on?.pkg) 1f else 0f

        camera.target = when (section) {
            Section.WATCH -> pin()
            // Girişler satırı, Senin için satırının yaptığı gibi ekranın ortasına oturur.
            Section.INPUTS -> inputsTop() + INPUT_H / 2f - 338f
            Section.GRID -> {
                val row = gridIndex / COLS
                val rows = (grid.size + COLS - 1) / COLS
                val bottom = gridTop() + rows * PITCH + 24f
                // Üstte her zaman bir önceki satır görünür; nerede olduğun belli olur.
                val above = if (row == 0 && (watch.isNotEmpty() || inputs.isNotEmpty())) 112f else PITCH + 44f
                (gridTop() + row * PITCH - above).coerceIn(pin(), max(pin(), bottom - 540f))
            }
            else -> 0f
        }

        // Kutu genişlediği için kaydırma, odak animasyonu bitmiş gibi hesaplanır.
        dockScroll.target = scrollFor(dockScroll.target, dockIndex * (TILE + GAP), FOCUS_W, dock.size * (TILE + GAP) + FOCUS_W - TILE)
        shelfScroll.target = scrollFor(shelfScroll.target, shelfIndex * (SHELF_W + CARD_GAP), SHELF_W, shelf.size * (SHELF_W + CARD_GAP) - CARD_GAP)
        watchScroll.target = scrollFor(watchScroll.target, watchIndex * (FOCUS_W + CARD_GAP), FOCUS_W, watch.size * (FOCUS_W + CARD_GAP) - CARD_GAP)
        inputsScroll.target = scrollFor(inputsScroll.target, inputsIndex * (INPUT_W + GAP), INPUT_W, inputs.size * (INPUT_W + GAP) - GAP)
        drift.target = when (section) {
            Section.TOP -> 1f
            Section.SHELF -> (shelfIndex * (SHELF_W + CARD_GAP) - shelfScroll.target) / 800f
            Section.DOCK -> (dockIndex * (TILE + GAP) - dockScroll.target) / 800f
            Section.WATCH -> (watchIndex * (FOCUS_W + CARD_GAP) - watchScroll.target) / 800f
            Section.INPUTS -> (inputsIndex * (INPUT_W + GAP) - inputsScroll.target) / 800f
            Section.GRID -> (gridIndex % COLS) / (COLS - 1f)
        }.coerceIn(0f, 1f)
        val title: String
        val sub: String
        val app = cur?.app
        when {
            app != null -> {
                title = app.label
                sub = when {
                    moving -> context.getString(R.string.moving)
                    else -> host.lastOpened(app)?.let { context.getString(R.string.last_opened, it) }
                        ?: context.getString(R.string.hold_for_options)
                }
            }
            cur?.watch != null -> { title = cur.watch.title; sub = cur.watch.sub }
            cur?.input != null -> { title = cur.input.label; sub = context.getString(R.string.input_sub) }
            cur?.id == ADD -> { title = context.getString(R.string.add_app); sub = context.getString(R.string.add_app_sub) }
            // Üst çubuktayken kahraman alanı son uygulamayı göstermeye devam eder.
            else -> { title = heroTitle; sub = heroSub }
        }
        if (title != heroTitle || sub != heroSub) {
            if (title != heroTitle && animateHero) { hero.snap(0f); hero.target = 1f }
            heroTitle = title
            heroSub = sub
            fitHero()
        }
        if (speak && animateHero && cur != null) {
            @Suppress("DEPRECATION")
            announceForAccessibility(if (cur.id != 0 && cur.id != ADD) cur.text else "$title. $sub")
        }

        // Hızlı gezinirken her adımda arka plan üretme; odak durunca üret.
        removeCallbacks(settleBackdrop)
        postDelayed(settleBackdrop, 130)
        invalidate()
    }

    private fun aim(cells: List<Cell>, cur: Cell?) {
        for (i in cells.indices) cells[i].f.target = if (cells[i] === cur) 1f else 0f
    }

    private fun scrollFor(old: Float, x: Float, w: Float, total: Float): Float {
        val view = 960f - 2 * MX
        val peek = TILE * 0.7f
        var s = old
        if (x - s < 0f) s = x
        if (x + w - s > view - peek) s = x + w - view + peek
        return s.coerceIn(0f, max(0f, total - view))
    }

    private fun showBackdrop(force: Boolean) {
        if (width == 0 && !force || isAmbient) return
        if (search.isOpen) {
            search.light?.let { backdrop.show(palette, it) }
            return
        }
        // Üst çubuk ve girişlerde son uygulamanın ışığı kalır.
        val a = current()?.art ?: if (section == Section.TOP) dock.getOrNull(dockIndex)?.app else null
        backdrop.show(palette, a)
    }

    /** İkon analizi bitti; odaktaki uygulamanın rengi yeni belli olmuş olabilir. */
    fun artAnalyzed() {
        showBackdrop(false)
        invalidate()
    }

    // ---- Tuşlar ----

    private var longHandled = false
    private var okDown = false

    /**
     * Eftv'nin kullandığı tuşlar. Kalanların hepsi (TV, HDMI, kaynak, kanal, ses, renkli ve üreticiye özel tuşlar)
     * bekleme ekranındayken ya da uygulama açılırken bile TV'nindir.
     */
    private fun handles(code: Int, e: KeyEvent) = when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A,
        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SEARCH -> true
        else -> search.isOpen && !panel.isOpen && (code == KeyEvent.KEYCODE_DEL || e.unicodeChar > 0)
    }

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
        if (!handles(code, e)) return super.onKeyDown(code, e)
        // Bekleme ekranını açan tuş başka bir şey yapmaz.
        if (wake()) return true
        // Uygulama açılırken gelen tuşlar ona aittir; Geri vazgeçirir.
        if (splash.target == 1f) {
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) launchFailed()
            return true
        }
        // Klavye ya da telefon kumandası bağlıysa doğrudan yazılabilir.
        if (search.isOpen && !panel.isOpen) {
            if (code == KeyEvent.KEYCODE_DEL) { search.erase(); searchChanged(false); return true }
            if (e.unicodeChar > 0 && search.type(e.unicodeChar.toChar())) { searchChanged(false); return true }
        }
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> return go(-1, 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> return go(1, 0)
            KeyEvent.KEYCODE_DPAD_UP -> return go(0, -1)
            KeyEvent.KEYCODE_DPAD_DOWN -> return go(0, 1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                if (e.repeatCount == 0) {
                    okDown = true
                    longHandled = false
                    if (!panel.isOpen) { press.target = 1f; invalidate() }
                } else if (okDown && !longHandled && (e.isLongPress || e.eventTime - e.downTime >= LONG_PRESS_MS)) {
                    longHandled = true
                    press.target = 0f
                    longPress()
                }
                return true
            }
            KeyEvent.KEYCODE_SEARCH -> {
                if (!search.isOpen) { panel.close(); host.top(TOP_SEARCH) }
                return true
            }
            KeyEvent.KEYCODE_MENU -> {
                if (panel.isOpen) panel.close() else {
                    finishMove()
                    val a = focusedApp()
                    if (a != null) host.menu(a) else host.top(TOP_SETTINGS)
                }
                invalidate()
                return true
            }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_BUTTON_B -> {
                back()
                return true
            }
        }
        return super.onKeyDown(code, e)
    }

    override fun onKeyUp(code: Int, e: KeyEvent): Boolean {
        when (code) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_BUTTON_A -> {
                press.target = 0f
                if (okDown && !longHandled && !e.isCanceled) click()
                okDown = false
                invalidate()
                return true
            }
        }
        return super.onKeyUp(code, e)
    }

    private fun back() {
        when {
            panel.isOpen -> panel.pop()
            search.isOpen -> if (search.back()) searchChanged(true) else closeSearch()
            moving -> finishMove()
            section != Section.DOCK -> { section = Section.DOCK; focusChanged(true) }
            dockIndex != 0 -> { dockIndex = 0; focusChanged(true) }
        }
        invalidate()
    }

    private fun longPress() {
        if (panel.isOpen || moving) return
        if (search.isOpen) { search.hold(); searchChanged(false) }
        val input = if (!search.isOpen) current()?.input else null
        if (input != null) host.inputMenu(input) else focusedApp()?.let { host.menu(it) }
        invalidate()
    }

    private fun click() {
        if (panel.isOpen) {
            panel.click()
            invalidate()
            return
        }
        if (moving) {
            finishMove()
            return
        }
        if (search.isOpen) {
            playSoundEffect(SoundEffectConstants.CLICK)
            val hit = search.click()
            if (hit == null) searchChanged(false) else launch(hit)
            return
        }
        val cur = current() ?: return
        playSoundEffect(SoundEffectConstants.CLICK)
        when {
            cur.art != null -> launch(cur)
            cur.input != null -> host.open(cur.input)
            cur.id == ADD -> host.addToDock()
            else -> host.top(cur.id)
        }
    }

    private fun launch(cell: Cell) {
        beginLaunch(cell)
        if (cell.app != null) host.open(cell.app) else host.open(cell.watch!!)
    }

    private fun go(dx: Int, dy: Int): Boolean {
        if (panel.isOpen) {
            if (dy != 0 && panel.move(dy)) sound(dx, dy)
            invalidate()
            return true
        }
        if (search.isOpen) {
            if (search.move(dx, dy)) { sound(dx, dy); searchChanged(true) }
            return true
        }
        if (moving) {
            if (dx != 0) shift(dx)
            return true
        }
        val before = current()
        when {
            section != Section.GRID && dy != 0 -> leave(dy)
            section == Section.SHELF -> shelfIndex = (shelfIndex + dx).coerceIn(0, shelf.size - 1)
            section == Section.TOP -> topIndex = (topIndex + dx).coerceIn(0, top.size - 1)
            section == Section.DOCK -> dockIndex = (dockIndex + dx).coerceIn(0, max(0, dock.size - 1))
            section == Section.WATCH -> watchIndex = (watchIndex + dx).coerceIn(0, watch.size - 1)
            section == Section.INPUTS -> inputsIndex = (inputsIndex + dx).coerceIn(0, inputs.size - 1)
            dx < 0 && gridIndex % COLS > 0 -> gridIndex--
            dx > 0 && gridIndex % COLS < COLS - 1 && gridIndex + 1 < grid.size -> gridIndex++
            dy < 0 && gridIndex >= COLS -> gridIndex -= COLS
            dy < 0 -> leave(dy)
            // Son satır eksikse aşağı tuşu son uygulamaya iner.
            dy > 0 && gridIndex / COLS < (grid.size - 1) / COLS -> gridIndex = min(gridIndex + COLS, grid.size - 1)
        }
        if (current() !== before) {
            sound(dx, dy)
            focusChanged(true)
        }
        return true
    }

    /** Yukarı ya da aşağıdaki ilk dolu bölüme geçer. */
    private fun leave(dy: Int) {
        // Odak daha yeni geldiyse büyük kartlar önceki uygulamanındır.
        if (section == Section.DOCK) settleShelf()
        var i = section.ordinal + dy
        while (i in Section.entries.indices && cells(Section.entries[i]).isEmpty()) i += dy
        section = Section.entries.getOrNull(i) ?: return
        if (section == Section.TOP) topIndex = top.size - 1
        if (section == Section.GRID) gridIndex = min(gridIndex % COLS, grid.size - 1)
    }

    private fun min(a: Int, b: Int) = if (a < b) a else b

    private fun shift(dx: Int) {
        val to = dockIndex + dx
        if (to < 0 || dock.getOrNull(to)?.app == null) return
        val list = dock.toMutableList()
        val me = list.removeAt(dockIndex)
        list.add(to, me)
        // Komşu kutu, odaktaki geniş kutunun yerinden kayarak gelir; odaktaki ise bir kutu boyu.
        val other = list[dockIndex]
        other.slip.snap(dx * (FOCUS_W + GAP))
        other.slip.target = 0f
        me.slip.snap(-dx * (TILE + GAP))
        me.slip.target = 0f
        dock = list
        dockIndex = to
        focusChanged(false)
    }

    private fun sound(dx: Int, dy: Int) = playSoundEffect(
        when {
            dx < 0 -> SoundEffectConstants.NAVIGATION_LEFT
            dx > 0 -> SoundEffectConstants.NAVIGATION_RIGHT
            dy < 0 -> SoundEffectConstants.NAVIGATION_UP
            else -> SoundEffectConstants.NAVIGATION_DOWN
        },
    )

    // ---- Fare kumandası ve dokunma ----

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_SCROLL) {
            val v = e.getAxisValue(MotionEvent.AXIS_VSCROLL)
            if (abs(v) > 0f) go(0, if (v > 0) -1 else 1)
            return true
        }
        return super.onGenericMotionEvent(e)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_UP) return true
        if (wake() || splash.target == 1f) return true
        val x = e.x / u
        val y = e.y / u
        if (panel.isOpen) {
            if (panel.select(x, y)) panel.click() else if (x < 590f) panel.pop()
            invalidate()
            return true
        }
        if (search.isOpen) {
            if (search.select(x, y, e.x, e.y)) {
                searchChanged(true)
                if (e.eventTime - e.downTime >= LONG_PRESS_MS) longPress() else click()
            }
            return true
        }
        if (moving) { finishMove(); return true }
        for (s in Section.entries) {
            val cells = cells(s)
            // Yalnızca ekranda olanlar: kaydırılıp çıkmış kutuların son konumu geçersizdir.
            if (s < Section.WATCH && camera.value > 60f || s == Section.WATCH && camera.value > pin() + 60f) continue
            for (i in if (s == Section.GRID) firstCard()..<lastCard() else cells.indices) {
                if (!cells[i].box.contains(e.x, e.y)) continue
                section = s
                when (s) {
                    Section.TOP -> topIndex = i
                    Section.SHELF -> shelfIndex = i
                    Section.DOCK -> dockIndex = i
                    Section.WATCH -> watchIndex = i
                    Section.INPUTS -> inputsIndex = i
                    Section.GRID -> gridIndex = i
                }
                focusChanged(true)
                if (e.eventTime - e.downTime >= LONG_PRESS_MS) longPress() else click()
                return true
            }
        }
        return true
    }

    private fun cells(s: Section) = when (s) {
        Section.TOP -> top
        Section.SHELF -> if (hasShelf(dock.getOrNull(dockIndex)?.app)) shelf else emptyList()
        Section.DOCK -> dock
        Section.WATCH -> watch
        Section.INPUTS -> inputs
        Section.GRID -> grid
    }

    // ---- Çizim ----

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        u = w / 960f
        art.configure((FOCUS_H * u).roundToInt(), (FOCUS_W * u).roundToInt(), (FOCUS_H * u).roundToInt(), (SHELF_W * u).roundToInt(), (SHELF_H * u).roundToInt())
        measureLabels()
        fitHero()
        focusChanged(false)
        showBackdrop(true)
    }

    override fun isOpaque() = true
    override fun hasOverlappingRendering() = false

    /** Senin için satırının (ya da o yoksa ilk içerik satırının) üst kenarı. */
    private fun inputsTop() = if (watch.isEmpty()) ROW_TOP else ROW_TOP + FOCUS_H + 60f

    /** Tüm uygulamalar ızgarasının üst kenarı; üstündeki Senin için ve Girişler satırlarının altında. */
    private fun gridTop() = inputsTop() + if (inputs.isEmpty()) 0f else INPUT_H + 60f

    /** Etiket genişlikleri yalnızca veri değişince ölçülür. */
    private fun measureLabels() {
        boldPaint.textSize = 13 * u
        for (c in top) c.textW = boldPaint.measureText(c.text) / u
        boldPaint.textSize = 14 * u
        for (c in grid) nameCard(c)
        for (c in shelf) nameBig(c)
        for (c in inputs) nameInput(c)
    }

    /** Giriş kutusunun içindeki adı, kutu genişliğine sığdırır. */
    private fun nameInput(c: Cell) {
        boldPaint.textSize = 15 * u
        c.text = TextUtils.ellipsize(c.input!!.label, boldPaint, (INPUT_W - 16f) * u, TextUtils.TruncateAt.END).toString()
    }

    /** Büyük kartın üstündeki iki satır. */
    private fun nameBig(c: Cell) {
        val w = c.watch!!
        boldPaint.textSize = 17 * u
        bodyPaint.textSize = 13 * u
        c.text = TextUtils.ellipsize(w.title, boldPaint, (SHELF_W - 36f) * u, TextUtils.TruncateAt.END).toString()
        c.sub = TextUtils.ellipsize(w.sub, bodyPaint, (SHELF_W - 36f) * u, TextUtils.TruncateAt.END).toString()
    }

    /** Kartın altında görünecek adı, kart genişliğine sığdırır. */
    private fun nameCard(c: Cell) {
        bodyPaint.textSize = 12.5f * u
        c.text = TextUtils.ellipsize(c.app?.label ?: c.watch!!.title, bodyPaint, CARD_W * u, TextUtils.TruncateAt.END).toString()
        c.textW = bodyPaint.measureText(c.text) / u
    }

    private var heroShown = ""
    private var heroSize = 54f

    private fun fitHero() {
        heroSize = 54f
        titlePaint.textSize = heroSize * u
        val room = 500 * u
        val w = titlePaint.measureText(heroTitle)
        if (w > room) heroSize = (heroSize * room / w).coerceAtLeast(34f)
        titlePaint.textSize = heroSize * u
        heroShown = TextUtils.ellipsize(heroTitle, titlePaint, room, TextUtils.TruncateAt.END).toString()
    }


    private fun step(now: Long): Boolean {
        // Uykudan sonraki ilk kare bir ekran karesi kadar sayılır, animasyon sıçramaz.
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.034f)
        if (lastFrame != 0L) judge(now - lastFrame)
        lastFrame = now
        if (!motion || lite) { intro.snap(intro.target); drift.snap(drift.target) }
        if (!motion) {
            shelfScroll.snap(shelfScroll.target); shelfT.snap(shelfT.target); textT.snap(textT.target)
            snap(top); snap(shelf); snap(dock); snap(watch); snap(inputs); snap(grid)
            watchScroll.snap(watchScroll.target); inputsScroll.snap(inputsScroll.target); splash.snap(splash.target); ambient.snap(ambient.target); ambientClock.snap(1f)
            camera.snap(camera.target); dockScroll.snap(dockScroll.target);
            hero.snap(1f); press.snap(0f); toast.snap(toast.target)
        }
        var on = camera.step(dt)
        on = dockScroll.step(dt) or on
        on = watchScroll.step(dt) or on
        on = inputsScroll.step(dt) or on
        on = shelfScroll.step(dt) or on
        on = shelfT.step(dt) or on
        on = textT.step(dt) or on
        on = drift.step(dt) or on
        on = intro.step(dt) or on
        on = splash.step(dt) or on
        on = ambient.step(dt) or on
        on = ambientClock.step(dt) or on
        on = hero.step(dt) or on
        on = press.step(dt) or on
        on = clockRoll.step(dt) or on
        on = toast.step(dt) or on
        on = step(top, dt) or on
        on = step(shelf, dt) or on
        on = step(dock, dt) or on
        on = step(watch, dt) or on
        on = step(inputs, dt) or on
        on = step(grid, dt) or on
        on = backdrop.step(dt, motion) or on
        on = panel.step(dt, motion) or on
        on = search.step(dt, motion) or on
        return on
    }

    /**
     * Zayıf GPU'da akıcılık süslemeden önce gelir: hareketli karelerin yarısından çoğu 25 ms'yi aşıyorsa
     * parıltı, kenar ışığı ve derinlik kayması bu oturum için kapanır.
     */
    private fun judge(ms: Long) {
        if (lite || ms > 500) return
        frames++
        if (ms > 25) slowFrames++
        if (frames < 60) return
        if (slowFrames > 30) lite = true
        frames = 0
        slowFrames = 0
    }

    private fun step(cells: List<Cell>, dt: Float): Boolean {
        var on = false
        for (i in cells.indices) {
            on = cells[i].f.step(dt) or on
            on = cells[i].slip.step(dt) or on
        }
        return on
    }

    private fun snap(cells: List<Cell>) {
        for (i in cells.indices) { cells[i].f.snap(cells[i].f.target); cells[i].slip.snap(0f) }
    }

    private var fading = false

    /** Son çizimden sonra yeni kare istendi mi? */
    var animating = false
        private set
    private var frameDt = 0.016f

    override fun onDraw(c: Canvas) {
        val now = frameTime()
        frameDt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.034f)
        val active = step(now)
        fading = false
        drawScene(c)
        animating = active || fading
        if (animating) postInvalidateOnAnimation() else lastFrame = 0L
    }

    /** Karenin başladığı an; aynı karedeki tüm hareketler aynı zamanı görür. */
    protected open fun frameTime() = drawingTime

    private fun drawScene(c: Canvas) {
        drawBackdrop(c, 255)
        val calm = ambient.value.coerceIn(0f, 1f)
        val cover = splash.value
        // Tamamen örtülü sahne çizilmez; açılış ve bekleme ekranı bu yüzden normal ekrandan ucuzdur.
        if (calm < 0.999f && cover < 0.999f) {
            val find = search.open.value.coerceIn(0f, 1f)
            if (find < 0.999f) drawHome(c)
            if (find > 0.002f) drawSearch(c, find)
            panel.draw(c, u, width.toFloat(), height.toFloat(), palette, backdrop, backdropAt)
        }
        if (calm > 0.002f) drawAmbient(c, calm)
        if (cover > 0.002f) drawSplash(c, cover.coerceAtMost(1f))
        drawToast(c)
    }

    private fun drawSearch(c: Canvas, t: Float) {
        if (t < 0.999f) drawBackdrop(c, (t * 255).toInt())
        fill.color = 0xFF000000.toInt()
        fill.alpha = (t * 84).toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        search.draw(c, u, palette, backdrop, backdropAt, t, press.value)
    }

    private fun drawHome(c: Canvas) {
        val cam = camera.value
        val pin = pin()
        // İçerik satırına kadar başlık alanı yerinde kalır; ızgaraya inerken içerikle birlikte kayıp söner.
        val away = max(0f, cam - pin)
        val fade = (1f - away / 200f).coerceIn(0f, 1f)
        if (fade > 0.01f) {
            c.save()
            c.translate(0f, -away * u)
            // Üst çubuk ekranın kenarında yarım kesilmeden önce söner.
            val bar = (1f - away / 45f).coerceIn(0f, 1f)
            if (bar > 0.01f) drawTop(c, bar)
            val text = textT.value.coerceIn(0f, 1f)
            if (text > 0.01f) drawHero(c, fade * text)
            c.restore()
        }
        c.save()
        c.translate(0f, -cam * u)
        if (pin > 0f) {
            val under = 1f - (cam / 90f).coerceIn(0f, 1f)
            if (under > 0f) { drawShelf(c, under); drawDock(c, under) }
            drawWatch(c, 1f - ((away - 60f) / 150f).coerceIn(0f, 1f))
        } else {
            val under = 1f - ((cam - 160f) / 110f).coerceIn(0f, 1f)
            if (under > 0f) { drawShelf(c, under); drawDock(c, under) }
        }
        drawInputs(c)
        drawGrid(c, cam)
        c.restore()
    }

    private fun drawBackdrop(c: Canvas, alpha: Int) {
        val cur = backdrop.current
        if (cur == null) {
            c.drawColor(palette.low)
            return
        }
        // Görsel ekrandan biraz büyük çizilir ve odağın tersine kayar; önündeki kutular öne çıkar.
        val sx = width * 0.05f
        val sy = height * 0.05f
        val left = -sx * drift.value
        val topY = -sy * (camera.value / 700f).coerceIn(0f, 1f)
        backdropAt.set(left, topY, left + width + sx, topY + height + sy)
        dst.set(backdropAt)
        val prev = backdrop.previous
        val m = backdrop.mix.value.coerceIn(0f, 1f)
        if (m < 1f) {
            if (prev == null) { if (alpha == 255) c.drawColor(palette.low) } else {
                image.alpha = alpha
                crop(prev)
                c.drawBitmap(prev, src, dst, image)
            }
        }
        image.alpha = (m * alpha).roundToInt()
        crop(cur)
        c.drawBitmap(cur, src, dst, image)
    }

    private fun crop(b: Bitmap) = src.set(0, 0, b.width, b.height)

    private fun drawSplash(c: Canvas, t: Float) {
        val cell = splashCell ?: return
        val a = cell.art ?: return
        val base = ArtRenderer.mix(a.color, 0xFF000000.toInt(), 0.32f)
        val w = width.toFloat()
        val h = height.toFloat()
        // Kutu ekranda değilse büyüme yok, yalnızca belirme ve sönme.
        val grow = if (splashFrom.isEmpty) 1f else t
        val f = splashFrom
        dst.set(f.left * (1 - grow), f.top * (1 - grow), f.right + (w - f.right) * grow, f.bottom + (h - f.bottom) * grow)
        val alpha = if (splashFrom.isEmpty) t else (t * 6f).coerceAtMost(1f)
        val r = 22 * u * (1 - grow * grow * grow * grow)
        // Uygulamanın kendi arka planı, üstünde renginden bir katman.
        val glass = backdrop.glass(backdropAt, 0f, 0f)
        if (glass != null) {
            glass.alpha = (alpha * 255).toInt()
            c.drawRoundRect(dst, r, r, glass)
        }
        fill.color = base
        fill.alpha = (alpha * if (glass == null) 255 else 120).toInt()
        c.drawRoundRect(dst, r, r, fill)

        val isApp = cell.app != null
        val fromH = if (f.isEmpty) 100 * u else f.height()
        val size = fromH + ((if (isApp) 112 else 150) * u - fromH) * grow
        val iw = if (isApp) size else size * FOCUS_W / FOCUS_H
        val cx = dst.centerX()
        val cy = dst.centerY() - 26 * u * grow
        if (!lite) {
            src.set(0, 0, glow.width, glow.height)
            glowPaint.color = ArtRenderer.mix(a.color, 0xFFFFFFFF.toInt(), 0.25f)
            glowPaint.alpha = (alpha * grow * 110).toInt()
            dst.set(cx - iw * 1.1f, cy - size * 1.1f, cx + iw * 1.1f, cy + size * 1.1f)
            c.drawBitmap(glow, src, dst, glowPaint)
        }
        c.save()
        c.translate(cx - iw / 2, cy - size / 2)
        drawArt(c, a, if (isApp) ArtStore.Kind.TILE else ArtStore.Kind.CARD, iw, size, 22 * u, alpha)
        c.restore()

        val words = ((grow - 0.6f) / 0.4f).coerceIn(0f, 1f) * alpha
        if (words > 0.01f) {
            val ink = palette.text
            titlePaint.textSize = 26 * u
            titlePaint.color = ink
            titlePaint.alpha = (words * 255).toInt()
            val name = heroShownFor(cell)
            c.drawText(name, (w - titlePaint.measureText(name)) / 2, cy + size / 2 + 46 * u, titlePaint)
            bodyPaint.textSize = 14 * u
            bodyPaint.color = ink
            bodyPaint.alpha = (words * 180).toInt()
            c.drawText(opening, (w - bodyPaint.measureText(opening)) / 2, cy + size / 2 + 70 * u, bodyPaint)
        }
    }

    private fun heroShownFor(cell: Cell) = cell.app?.label ?: cell.watch!!.app.label

    private fun drawAmbient(c: Canvas, t: Float) {
        if (t < 0.999f) drawBackdrop(c, (t * 255).toInt())
        fill.color = 0xFF000000.toInt()
        fill.alpha = (t * 70).toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val a = t * ambientClock.value.coerceIn(0f, 1f)
        titlePaint.textSize = 132 * u
        titlePaint.color = palette.text
        titlePaint.alpha = (a * 235).toInt()
        val cw = titlePaint.measureText(clock) / u
        // Dört köşe arasında gezer.
        val right = ambientStep and 1 == 1
        val low = ambientStep and 2 == 0
        val y = if (low) 452f else 178f
        c.drawText(clock, (if (right) 960f - 64f - cw else 64f) * u, y * u, titlePaint)
        bodyPaint.textSize = 20 * u
        bodyPaint.color = palette.text
        bodyPaint.alpha = (a * 170).toInt()
        val dw = bodyPaint.measureText(date) / u
        c.drawText(date, (if (right) 960f - 68f - dw else 70f) * u, (y + 34f) * u, bodyPaint)
    }

    /** Cam yüzeylerin üst kenarındaki ince ışık. */
    private fun drawEdge(c: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float, alpha: Float) {
        if (lite) return
        val o = 0.5f * u
        ring.strokeWidth = u
        ring.color = palette.text
        ring.alpha = (alpha * 38).toInt()
        c.drawRoundRect(l + o, t + o, r - o, b - o, radius - o, radius - o, ring)
    }

    /** Saat. Dakika değişince değişen rakam(lar) yukarı yuvarlanır; gerisi sabit kalır. */
    private fun drawClock(c: Canvas, x: Float, baseline: Float, size: Float, alpha: Int) {
        titlePaint.textSize = size
        titlePaint.color = palette.text
        val roll = clockRoll.value.coerceIn(0f, 1f)
        if (roll >= 1f || clockPrev.length != clock.length) {
            titlePaint.alpha = alpha
            c.drawText(clock, x, baseline, titlePaint)
            return
        }
        var cx = x
        for (i in clock.indices) {
            val ch = clock[i].toString()
            val w = titlePaint.measureText(ch)
            if (clockPrev[i] == clock[i]) {
                titlePaint.alpha = alpha
                c.drawText(ch, cx, baseline, titlePaint)
            } else {
                c.save()
                c.clipRect(cx, baseline - size * 0.95f, cx + w, baseline + size * 0.28f)
                titlePaint.alpha = (alpha * (1f - roll)).toInt()
                c.drawText(clockPrev[i].toString(), cx, baseline - size * roll, titlePaint)
                titlePaint.alpha = (alpha * roll).toInt()
                c.drawText(ch, cx, baseline + size * (1f - roll), titlePaint)
                c.restore()
            }
            cx += w
        }
    }

    private fun drawTop(c: Canvas, fade: Float) {
        drawClock(c, MX * u, (TOP_CY + 10.5f) * u, 30 * u, (fade * 255).toInt())
        titlePaint.textSize = 30 * u
        val x = MX * u + titlePaint.measureText(clock) + 14 * u
        bodyPaint.textSize = 14 * u
        bodyPaint.color = palette.muted
        bodyPaint.alpha = (fade * 255).toInt()
        c.drawText(date, x, (TOP_CY + 9.5f) * u, bodyPaint)

        var right = 960f - MX
        for (i in top.indices.reversed()) {
            val cell = top[i]
            val f = cell.f.value.coerceIn(0f, 1f)
            // Ağ durumu üstüne gelmeden de görünür: yeşil bağlı, kırmızı bağlı değil.
            val dot = if (cell.id == TOP_NETWORK) 13f else 0f
            val w = PILL + dot + (cell.textW + 12f) * f
            val left = right - w
            cell.box.set(left * u, (TOP_CY - PILL / 2) * u, right * u, (TOP_CY + PILL / 2) * u)
            fill.color = if (f > 0.5f) palette.focus else palette.text
            fill.alpha = ((if (f > 0.5f) f else 0.14f + f * 0.6f) * 255 * fade).toInt()
            c.drawRoundRect(cell.box, PILL / 2 * u, PILL / 2 * u, fill)
            if (f < 0.5f) drawEdge(c, cell.box.left, cell.box.top, cell.box.right, cell.box.bottom, PILL / 2 * u, fade)
            val ink = if (f > 0.5f) palette.onFocus else palette.text
            val icon = when (cell.id) {
                TOP_SEARCH -> R.drawable.ic_search
                TOP_NETWORK -> networkIcon
                else -> R.drawable.ic_settings
            }
            icons.draw(c, icon, (left + PILL / 2) * u, TOP_CY * u, 19 * u, ink, (fade * 255).toInt())
            if (dot > 0f) {
                fill.color = if (networkIcon == R.drawable.ic_offline) OFFLINE else ONLINE
                fill.alpha = (fade * 255).toInt()
                c.drawCircle((left + PILL + 1f) * u, TOP_CY * u, 4 * u, fill)
            }
            if (f > 0.5f) {
                boldPaint.textSize = 13 * u
                boldPaint.color = ink
                boldPaint.alpha = ((f - 0.5f) * 2 * 255 * fade).toInt()
                c.drawText(cell.text, (left + PILL - 3f + dot) * u, (TOP_CY + 4.6f) * u, boldPaint)
            }
            right = left - 10f
        }
    }

    private fun drawHero(c: Canvas, fade: Float) {
        val t = hero.value.coerceIn(0f, 1f)
        val x = (MX - (1f - t) * 14f) * u
        val a = (t * fade * 255).toInt()
        titlePaint.textSize = heroSize * u
        titlePaint.color = palette.text
        titlePaint.alpha = a
        c.drawText(heroShown, x, 214 * u, titlePaint)
        bodyPaint.textSize = 16 * u
        bodyPaint.color = if (moving) palette.accent else palette.muted
        bodyPaint.alpha = a
        c.drawText(heroSub, x, 242 * u, bodyPaint)
    }

    private fun drawShelf(c: Canvas, fade: Float) {
        val t = shelfT.value.coerceIn(0f, 1f)
        if (t < 0.01f) return
        var focused = -1
        val from = MX - shelfScroll.value + (1f - t) * 22f
        for (i in shelf.indices) {
            val x = from + i * (SHELF_W + CARD_GAP)
            if (x > 960f || x + SHELF_W < 0f) { shelf[i].box.setEmpty(); continue }
            if (i == shelfIndex && section == Section.SHELF) focused = i else shelfCard(c, shelf[i], x, t * fade)
        }
        if (focused >= 0) shelfCard(c, shelf[focused], from + focused * (SHELF_W + CARD_GAP), t * fade)
    }

    private fun shelfCard(c: Canvas, cell: Cell, x: Float, fade: Float) {
        val e = cell.watch!!
        val f = cell.f.value.coerceIn(0f, 1.05f)
        val s = 1f + 0.03f * f - 0.03f * press.value * f
        val w = SHELF_W * s
        val h = SHELF_H * s
        val left = x + (SHELF_W - w) / 2
        val topY = SHELF_Y + (SHELF_H - h) / 2 - LIFT * f.coerceAtMost(1f)
        cell.box.set(left * u, topY * u, (left + w) * u, (topY + h) * u)
        if (f > 0.02f) drawGlow(c, left, topY, w, h, e.color, f * fade)
        c.save()
        c.translate(left * u, topY * u)
        drawArt(c, e, ArtStore.Kind.TILE, w * u, h * u, 16 * u, fade)
        drawEdge(c, 0f, 0f, w * u, h * u, 16 * u, fade)
        val base = h - if (e.progress > 0f) 28f else 18f
        // Afişin üstündeki koyu geçişte her temada açık renk okunur.
        boldPaint.textSize = 17 * u
        boldPaint.color = 0xFFF8F6F0.toInt()
        boldPaint.alpha = (fade * 255).toInt()
        c.drawText(cell.text, 18 * u, (base - 19f) * u, boldPaint)
        bodyPaint.textSize = 13 * u
        bodyPaint.color = 0xFFF8F6F0.toInt()
        bodyPaint.alpha = (fade * 190).toInt()
        c.drawText(cell.sub, 18 * u, base * u, bodyPaint)
        if (e.progress > 0f) drawProgress(c, e.progress, 18f, w, h, fade)
        if (f > 0.02f) drawRing(c, w, h, 16f, f * fade)
        c.restore()
    }

    private fun drawDock(c: Canvas, fade: Float) {
        var x = MX - dockScroll.value
        var focused = -1
        var fx = 0f
        for (i in dock.indices) {
            val cell = dock[i]
            val f = cell.f.value.coerceIn(0f, 1.05f)
            val w = TILE + (FOCUS_W - TILE) * f
            val px = x + cell.slip.value
            // Odaktaki en son çizilir ki parıltısı komşularının üstüne düşsün.
            if (cell === current() && section == Section.DOCK) { focused = i; fx = px } else if (px < 960f && px + w > 0f) introTile(c, i, cell, px, w, f, fade)
            x += w + GAP
        }
        if (focused >= 0) {
            val f = dock[focused].f.value.coerceIn(0f, 1.05f)
            introTile(c, focused, dock[focused], fx, TILE + (FOCUS_W - TILE) * f, f, fade)
        }
    }

    /** İlk belirişte kutular soldan sağa sırayla yükselir. */
    private fun introTile(c: Canvas, i: Int, cell: Cell, x: Float, w: Float, f: Float, fade: Float) {
        val t = (intro.value * 1.7f - i * 0.09f).coerceIn(0f, 1f)
        if (t <= 0f) return
        if (t == 1f) { dockTile(c, cell, x, w, f, fade); return }
        c.save()
        c.translate(0f, (1f - t) * (1f - t) * 46f * u)
        dockTile(c, cell, x, w, f, fade * t)
        c.restore()
    }

    private fun dockTile(c: Canvas, cell: Cell, x: Float, w: Float, f: Float, fade: Float) {
        val h = TILE + (FOCUS_H - TILE) * f
        val s = 1f - 0.05f * press.value * f
        val cw = w * s
        val ch = h * s
        val left = x + (w - cw) / 2
        val topY = DOCK_CY - ch / 2 - LIFT * f.coerceAtMost(1f)
        cell.box.set(left * u, topY * u, (left + cw) * u, (topY + ch) * u)
        val a = cell.app
        val r = 16f + 2f * f
        if (f > 0.02f) drawGlow(c, left, topY, cw, ch, a?.color ?: palette.wave, f * fade)
        c.save()
        c.translate(left * u, topY * u)
        if (a == null) {
            fill.color = palette.text
            fill.alpha = ((26 + 30 * f) * fade).toInt()
            c.drawRoundRect(0f, 0f, cw * u, ch * u, r * u, r * u, fill)
            icons.draw(c, R.drawable.ic_add, cw / 2 * u, ch / 2 * u, 28 * u, palette.text, (fade * 255).toInt())
        } else {
            // Kare ikondan geniş afişe geçiş.
            val wide = ((f - 0.25f) / 0.6f).coerceIn(0f, 1f)
            if (wide < 1f) drawArt(c, a, ArtStore.Kind.TILE, cw * u, ch * u, r * u, fade)
            if (wide > 0f) drawArt(c, a, ArtStore.Kind.CARD, cw * u, ch * u, r * u, wide * fade)
        }
        drawEdge(c, 0f, 0f, cw * u, ch * u, r * u, fade)
        if (f > 0.02f) drawRing(c, cw, ch, r, f * fade)
        c.restore()
        if (moving && cell === current()) {
            icons.draw(c, R.drawable.ic_move, (left + cw / 2) * u, (topY + ch + 20f) * u, 22 * u, palette.accent)
        }
    }

    private fun drawWatch(c: Canvas, fade: Float) {
        if (fade <= 0f) return
        val top = ROW_TOP
        // Satır odaktayken üstünde başlık alanı durur; kendi adı yalnızca aşağıdan görünürken gerekir.
        val name = fade * (1f - camera.value / (pin() * 0.6f)).coerceIn(0f, 1f)
        if (name > 0f) {
            titlePaint.textSize = 18 * u
            titlePaint.color = palette.text
            titlePaint.alpha = (name * 255).toInt()
            c.drawText(forYou, MX * u, (top - 14f) * u, titlePaint)
        }
        var focused = -1
        for (i in watch.indices) {
            val x = MX + i * (FOCUS_W + CARD_GAP) - watchScroll.value
            if (x > 960f || x + FOCUS_W < 0f) continue
            if (i == watchIndex && section == Section.WATCH) focused = i else watchCard(c, watch[i], x, top, fade)
        }
        if (focused >= 0) watchCard(c, watch[focused], MX + focused * (FOCUS_W + CARD_GAP) - watchScroll.value, top, fade)
    }

    private fun watchCard(c: Canvas, cell: Cell, x: Float, top: Float, fade: Float) {
        val e = cell.watch!!
        val f = cell.f.value.coerceIn(0f, 1.05f)
        val s = 1f + 0.08f * f - 0.05f * press.value * f
        val w = FOCUS_W * s
        val h = FOCUS_H * s
        val left = x + (FOCUS_W - w) / 2
        val topY = top + (FOCUS_H - h) / 2 - LIFT * f.coerceAtMost(1f)
        cell.box.set(left * u, (topY - camera.value) * u, (left + w) * u, (topY + h - camera.value) * u)
        if (f > 0.02f) drawGlow(c, left, topY, w, h, e.color, f * fade)
        c.save()
        c.translate(left * u, topY * u)
        drawArt(c, e, ArtStore.Kind.CARD, w * u, h * u, 15 * u, fade)
        drawEdge(c, 0f, 0f, w * u, h * u, 15 * u, fade)
        if (e.progress > 0f) drawProgress(c, e.progress, 12f, w, h, fade)
        if (f > 0.02f) drawRing(c, w, h, 15f, f * fade)
        c.restore()
    }

    /** Senin için satırının altındaki Girişler satırı: Canlı TV, HDMI ve AV kutuları. */
    private fun drawInputs(c: Canvas) {
        if (inputs.isEmpty()) return
        val top = inputsTop()
        // Satır ekranın dışındaysa hiç çizme; eski kutu sınırları dokunmayı yanıltmasın.
        if (top - camera.value > 540f || top + INPUT_H - camera.value < 0f) {
            for (cell in inputs) cell.box.setEmpty()
            return
        }
        // Başlık; üst kenara dayanınca ve satır odağa gelince söner. Odaktayken adı zaten
        // hero'da yazıyor ve kalkan/halkalı kutu başlığın üstüne binmesin diye gizlenir.
        val pinHere = top + INPUT_H / 2f - 338f
        val fade = ((top - 20f - camera.value) / 30f).coerceIn(0f, 1f) *
            ((pinHere - camera.value) / 120f).coerceIn(0f, 1f)
        if (fade > 0.01f) {
            titlePaint.textSize = 18 * u
            titlePaint.color = palette.text
            titlePaint.alpha = (fade * 255).toInt()
            c.drawText(inputsLabel, MX * u, (top - 14f) * u, titlePaint)
        }
        var focused = -1
        for (i in inputs.indices) {
            val x = MX + i * (INPUT_W + GAP) - inputsScroll.value
            if (x > 960f || x + INPUT_W < 0f) { inputs[i].box.setEmpty(); continue }
            if (i == inputsIndex && section == Section.INPUTS) focused = i else inputTile(c, inputs[i], x, top)
        }
        if (focused >= 0) inputTile(c, inputs[focused], MX + focused * (INPUT_W + GAP) - inputsScroll.value, top)
    }

    private fun inputTile(c: Canvas, cell: Cell, x: Float, top: Float) {
        val f = cell.f.value.coerceIn(0f, 1.05f)
        val s = 1f + 0.05f * f - 0.04f * press.value * f
        val w = INPUT_W * s
        val h = INPUT_H * s
        val left = x + (INPUT_W - w) / 2
        val topY = top + (INPUT_H - h) / 2 - LIFT * f.coerceAtMost(1f)
        cell.box.set(left * u, (topY - camera.value) * u, (left + w) * u, (topY + h - camera.value) * u)
        val r = 18f
        if (f > 0.02f) drawGlow(c, left, topY, w, h, palette.focus, f)
        c.save()
        c.translate(left * u, topY * u)
        fill.color = palette.text
        fill.alpha = (22 + 34 * f).toInt()
        c.drawRoundRect(0f, 0f, w * u, h * u, r * u, r * u, fill)
        drawEdge(c, 0f, 0f, w * u, h * u, r * u, 1f)
        icons.draw(c, cell.input!!.icon, w / 2 * u, h * 0.40f * u, 34 * u, palette.text, 255)
        boldPaint.textSize = 15 * u
        boldPaint.color = palette.text
        boldPaint.alpha = 255
        c.drawText(cell.text, (w * u - boldPaint.measureText(cell.text)) / 2, (h - 20f) * u, boldPaint)
        if (f > 0.02f) drawRing(c, w, h, r, f)
        c.restore()
    }

    /** İçeriğin ne kadarı izlendi; kartın alt kenarında. */
    private fun drawProgress(c: Canvas, part: Float, inset: Float, w: Float, h: Float, fade: Float) {
        val y = (h - 11f) * u
        val start = inset * u
        val end = (w - inset) * u
        val z = 2 * u
        fill.color = 0xFF000000.toInt()
        fill.alpha = (150 * fade).toInt()
        c.drawRoundRect(start - u, y - u, end + u, y + 2 * z + u, z + u, z + u, fill)
        fill.color = palette.focus
        fill.alpha = (255 * fade).toInt()
        c.drawRoundRect(start, y, start + (end - start) * part, y + 2 * z, z, z, fill)
    }

    private fun drawGrid(c: Canvas, cam: Float) {
        if (grid.isEmpty()) return
        val gt = gridTop()
        val t = ((cam - pin()) / 200f).coerceIn(0f, 1f)
        titlePaint.textSize = (18 + 10 * t) * u
        titlePaint.color = palette.text
        val base = gt - 14f - 10f * t
        // Başlık ekranın üst kenarında yarım kesilmek yerine söner.
        val seen = ((base - cam - 26f) / 34f).coerceIn(0f, 1f)
        if (seen > 0f) {
            titlePaint.alpha = (seen * 255).toInt()
            c.drawText(allApps, MX * u, base * u, titlePaint)
        }

        var focused = -1
        for (i in firstCard() until lastCard()) if (i == gridIndex && section == Section.GRID) focused = i else gridCard(c, i, gt)
        if (focused >= 0) gridCard(c, focused, gt)
    }

    /** Ekrandaki ızgara kartlarının aralığı. */
    private fun firstCard() = min(((camera.value - gridTop() - 20f) / PITCH).toInt().coerceAtLeast(0) * COLS, grid.size)
    private fun lastCard() = min((((camera.value + 540f - gridTop()) / PITCH).toInt() + 1) * COLS, grid.size)

    private fun gridCard(c: Canvas, i: Int, gt: Float) =
        drawCard(c, grid[i], MX + (i % COLS) * (CARD_W + CARD_GAP) + CARD_W / 2, gt + (i / COLS) * PITCH + CARD_H / 2, camera.value, 1f)

    /** Izgara ve arama sonucu kartı. [cam]: tuvalin o anki dikey kayması, dokunma alanı için. */
    private fun drawCard(c: Canvas, cell: Cell, cx: Float, cy: Float, cam: Float, alpha: Float) {
        val a = cell.art!!
        val f = cell.f.value.coerceIn(0f, 1.05f)
        val s = 1f + 0.08f * f - 0.05f * press.value * f
        val w = CARD_W * s
        val h = CARD_H * s
        val left = cx - w / 2
        val topY = cy - h / 2 - LIFT * f.coerceAtMost(1f)
        cell.box.set(left * u, (topY - cam) * u, (left + w) * u, (topY + h - cam) * u)
        if (f > 0.02f) drawGlow(c, left, topY, w, h, a.color, f * alpha)
        c.save()
        c.translate(left * u, topY * u)
        drawArt(c, a, ArtStore.Kind.CARD, w * u, h * u, 13 * u, alpha)
        drawEdge(c, 0f, 0f, w * u, h * u, 13 * u, alpha)
        if (f > 0.02f) drawRing(c, w, h, 13f, f * alpha)
        c.restore()
        // Ad yalnızca odaktaki kartın altında; diğerlerinde kartın kendisi zaten söylüyor.
        if (f > 0.02f) {
            bodyPaint.textSize = 12.5f * u
            bodyPaint.color = palette.text
            bodyPaint.alpha = (f.coerceAtMost(1f) * alpha * 255).toInt()
            c.drawText(cell.text, (cx - cell.textW / 2) * u, (cy + CARD_H / 2 + 18f + 4f * f) * u, bodyPaint)
        }
    }

    /** Kart hazır değilse uygulamanın rengiyle dolu kutu; hazır olunca üstüne belirir. */
    private fun drawArt(c: Canvas, a: Artwork, kind: ArtStore.Kind, w: Float, h: Float, r: Float, alpha: Float) {
        val image = art.get(a, kind)
        if (image != null && image.shown < 1f) {
            image.shown = if (motion) (image.shown + frameDt / 0.18f).coerceAtMost(1f) else 1f
            if (image.shown < 1f) fading = true
        }
        if (image == null || image.shown < 1f) {
            fill.color = a.color
            fill.alpha = (alpha * 255).toInt()
            c.drawRoundRect(0f, 0f, w, h, r, r, fill)
        }
        if (image != null) {
            image.fit(w, h)
            image.paint.alpha = (alpha * image.shown * 255).toInt()
            c.drawRoundRect(0f, 0f, w, h, r, r, image.paint)
        }
    }

    private fun drawRing(c: Canvas, w: Float, h: Float, r: Float, f: Float) {
        val o = 4f
        ring.strokeWidth = 2.4f * u
        ring.color = palette.focus
        ring.alpha = (f.coerceAtMost(1f) * 255).toInt()
        c.drawRoundRect(-o * u, -o * u, (w + o) * u, (h + o) * u, (r + o) * u, (r + o) * u, ring)
    }

    /** Kutunun altındaki renkli ışık. Bir kez bulanıklaştırılmış tek kanallı doku, uygulamanın rengiyle boyanır. */
    private fun drawGlow(c: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int, f: Float) {
        if (lite) return
        val px = w * 0.20f
        val py = h * 0.36f
        src.set(0, 0, glow.width, glow.height)
        dst.set((x - px) * u, (y - py + 8f) * u, (x + w + px) * u, (y + h + py + 8f) * u)
        glowPaint.color = color
        glowPaint.alpha = (f.coerceAtMost(1f) * 170).toInt()
        c.drawBitmap(glow, src, dst, glowPaint)
    }

    private fun makeGlow(): Bitmap {
        val b = Bitmap.createBitmap(112, 80, Bitmap.Config.ALPHA_8)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL) }
        Canvas(b).drawRoundRect(18f, 18f, 94f, 62f, 10f, 10f, p)
        return b
    }

    private fun drawToast(c: Canvas) {
        val t = toast.value.coerceIn(0f, 1f)
        if (t < 0.01f) return
        boldPaint.textSize = 14 * u
        val w = boldPaint.measureText(toastText) + 40 * u
        val x = (width - w) / 2
        val y = (500f + (1f - t) * 30f) * u
        fill.color = palette.focus
        fill.alpha = (t * 255).toInt()
        c.drawRoundRect(x, y - 19 * u, x + w, y + 19 * u, 19 * u, 19 * u, fill)
        boldPaint.color = palette.onFocus
        boldPaint.alpha = (t * 255).toInt()
        c.drawText(toastText, x + 20 * u, y + 5 * u, boldPaint)
    }

    companion object {
        const val TOP_SEARCH = 1
        const val TOP_NETWORK = 2
        const val TOP_SETTINGS = 3
        private const val ADD = 99
        private const val LONG_PRESS_MS = 450L
        private const val AMBIENT_AFTER_MS = 180_000L

        // 960x540 birimlik sahne ölçüleri. 48 birimlik kenar payı TV'lerin overscan kırpmasını karşılar.
        private const val MX = 48f
        private const val TOP_CY = 42f
        private const val ONLINE = 0xFF34C46B.toInt()
        private const val OFFLINE = 0xFFE8484C.toInt()
        private const val PILL = 36f
        private const val SHELF_Y = 73f
        private const val SHELF_W = 334f
        private const val SHELF_H = 188f
        private const val DOCK_CY = 332f
        private const val ROW_TOP = 462f
        private const val TILE = 84f
        private const val FOCUS_W = 185f
        private const val FOCUS_H = 104f
        // Odaktaki kutu büyürken hafifçe yukarı kalkar: "sana doğru yükselme" hissi.
        private const val LIFT = 8f
        private const val GAP = 14f
        private const val INPUT_W = 150f
        private const val INPUT_H = 96f
        private const val COLS = 5
        const val CARD_W = 160f
        const val CARD_H = 90f
        private const val CARD_GAP = 16f
        const val PITCH = 118f
    }
}
