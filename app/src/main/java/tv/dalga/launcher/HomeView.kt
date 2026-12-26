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
        fun open(i: InputEntry)
        fun menu(a: AppEntry)
        fun addToDock()
        fun top(id: Int)
        fun dockReordered(order: List<AppEntry>)
        fun lastOpened(a: AppEntry): String?
    }

    enum class Section { TOP, DOCK, INPUTS, GRID }

    /** Odaklanabilir bir öğe. f: odak miktarı; sınırlar son çizilen konumdur, fare ve dokunma için. */
    private class Cell(@JvmField val app: AppEntry?, @JvmField val input: InputEntry? = null, @JvmField val id: Int = 0) {
        @JvmField val f = Spring(0f, 22f)
        @JvmField val box = RectF()
        /** Yer değiştirirken eski konumdan kayma payı. */
        @JvmField val slip = Spring(0f, 22f, 0.1f)
        @JvmField var text = ""
        @JvmField var textW = 0f
    }

    var palette: Palette = Palette.all[0]
        set(v) {
            field = v
            icons.clear()
            showBackdrop(true)
            invalidate()
        }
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
    private val backdrop = Backdrop(hardware).apply { onReady = { invalidate() } }
    val panel = Panel(icons, art, TextPaint(titlePaint), TextPaint(boldPaint))

    private var u = 2f
    private val src = Rect()
    private val dst = RectF()
    private val glow = makeGlow()

    private var top = emptyList<Cell>()
    private var dock = emptyList<Cell>()
    private var inputs = emptyList<Cell>()
    private var grid = emptyList<Cell>()
    private var networkIcon = R.drawable.ic_offline

    var section = Section.DOCK
        private set
    private var topIndex = 0
    private var dockIndex = 0
    private var inputIndex = 0
    private var gridIndex = 0
    var moving = false
        private set

    private val camera = Spring(0f, 16f, 0.1f)
    private val dockScroll = Spring(0f, 18f, 0.1f)
    private val inputScroll = Spring(0f, 18f, 0.1f)
    private val hero = Spring(1f, 14f)
    private val press = Spring(0f, 30f)
    private val toast = Spring(0f, 18f)

    private var heroTitle = ""
    private var heroSub = ""
    private var launching = false
    private var toastText = ""
    private var clock = ""
    private var date = ""
    private val allApps = context.getString(R.string.all_apps)

    private var lastFrame = 0L
    private val settleBackdrop = Runnable { showBackdrop(false) }
    private val hideToast = Runnable { toast.target = 0f; invalidate() }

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
        measureLabels()
        focusChanged(false)
    }

    fun setInputs(list: List<InputEntry>) {
        val old = inputs
        // Durum değişince (ör. konsol açıldı) odak animasyonu baştan başlamasın.
        inputs = list.map { i -> Cell(null, i).apply { old.firstOrNull { it.input!!.label == i.label }?.let { f.snap(it.f.value) } } }
        inputIndex = inputIndex.coerceIn(0, max(0, inputs.size - 1))
        if (section == Section.INPUTS && inputs.isEmpty()) section = Section.DOCK
        measureLabels()
        focusChanged(false)
    }

    /** [items]: soldan sağa üst çubuk düğmeleri, kimlik ve etiket. */
    fun setTop(items: List<Pair<Int, String>>) {
        top = items.map { (id, label) -> Cell(null, id = id).apply { text = label } }
        topIndex = top.size - 1
        measureLabels()
        focusChanged(false)
    }

    fun setNetworkIcon(icon: Int) {
        if (networkIcon == icon) return
        networkIcon = icon
        invalidate()
    }

    fun setClock(time: String, day: String) {
        if (time == clock && day == date) return
        clock = time
        date = day
        invalidate()
    }

    fun flash(message: String) {
        toastText = message
        toast.target = 1f
        removeCallbacks(hideToast)
        postDelayed(hideToast, 2800)
        invalidate()
    }

    fun focusedApp(): AppEntry? = when (section) {
        Section.DOCK -> dock.getOrNull(dockIndex)?.app
        Section.GRID -> grid.getOrNull(gridIndex)?.app
        else -> null
    }

    /** Ana Ekran tuşu: her şeyi kapat, başa dön. */
    fun goHome() {
        panel.close()
        finishMove()
        launching = false
        press.target = 0f
        section = Section.DOCK
        dockIndex = 0
        focusChanged(true)
    }

    /** Başka bir uygulamadan dönüldü. */
    fun resumeScene() {
        launching = false
        press.snap(0f)
        lastFrame = 0L
        focusChanged(false)
    }

    fun startMove(a: AppEntry) {
        val i = dock.indexOfFirst { it.app === a }
        if (i < 0) return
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

    /** Kullanılmayan kartları bırakır. */
    fun trimMemory(all: Boolean) {
        backdrop.trim()
        art.trim(if (all) 0 else 4 * 1024 * 1024)
    }

    // ---- Odak ----

    private fun current(): Cell? = when (section) {
        Section.TOP -> top.getOrNull(topIndex)
        Section.DOCK -> dock.getOrNull(dockIndex)
        Section.INPUTS -> inputs.getOrNull(inputIndex)
        Section.GRID -> grid.getOrNull(gridIndex)
    }

    private fun focusChanged(animateHero: Boolean) {
        val cur = current()
        aim(top, cur); aim(dock, cur); aim(inputs, cur); aim(grid, cur)

        camera.target = if (section == Section.GRID) {
            val row = gridIndex / COLS
            val rows = (grid.size + COLS - 1) / COLS
            val bottom = gridTop() + rows * PITCH + 24f
            // Üstte her zaman bir önceki satır görünür; nerede olduğun belli olur.
            (gridTop() + row * PITCH - PITCH - 44f).coerceIn(0f, max(0f, bottom - 540f))
        } else 0f

        // Kutu genişlediği için kaydırma, odak animasyonu bitmiş gibi hesaplanır.
        dockScroll.target = scrollFor(dockScroll.target, dockIndex * (TILE + GAP), FOCUS_W, dock.size * (TILE + GAP) + FOCUS_W - TILE)
        var x = 0f
        for (i in 0 until inputIndex.coerceAtMost(inputs.size)) x += chipWidth(inputs[i]) + CHIP_GAP
        var total = x
        for (i in inputIndex until inputs.size) total += chipWidth(inputs[i]) + CHIP_GAP
        inputs.getOrNull(inputIndex)?.let { inputScroll.target = scrollFor(inputScroll.target, x, chipWidth(it), total) }

        val title: String
        val sub: String
        val app = cur?.app
        when {
            app != null -> {
                title = app.label
                sub = when {
                    launching -> context.getString(R.string.opening)
                    moving -> context.getString(R.string.moving)
                    else -> host.lastOpened(app)?.let { context.getString(R.string.last_opened, it) }
                        ?: context.getString(R.string.hold_for_options)
                }
            }
            cur?.input != null -> { title = cur.input.label; sub = cur.input.sub }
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
        if (width == 0 && !force) return
        // Üst çubuk ve girişlerde son uygulamanın ışığı kalır.
        val a = focusedApp() ?: if (section == Section.TOP || section == Section.INPUTS) dock.getOrNull(dockIndex)?.app else null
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

    override fun onKeyDown(code: Int, e: KeyEvent): Boolean {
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
            moving -> finishMove()
            section != Section.DOCK -> { section = Section.DOCK; focusChanged(true) }
            dockIndex != 0 -> { dockIndex = 0; focusChanged(true) }
        }
        invalidate()
    }

    private fun longPress() {
        if (panel.isOpen || moving) return
        focusedApp()?.let { host.menu(it) }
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
        val cur = current() ?: return
        playSoundEffect(SoundEffectConstants.CLICK)
        when {
            cur.app != null -> {
                launching = true
                focusChanged(false)
                host.open(cur.app)
            }
            cur.input != null -> host.open(cur.input)
            cur.id == ADD -> host.addToDock()
            else -> host.top(cur.id)
        }
    }

    /** Açma başarısız oldu; "Açılıyor" durumundan çık. */
    fun launchFailed() {
        launching = false
        focusChanged(false)
    }

    private fun go(dx: Int, dy: Int): Boolean {
        if (panel.isOpen) {
            if (dy != 0 && panel.move(dy)) sound(dx, dy)
            invalidate()
            return true
        }
        if (moving) {
            if (dx != 0) shift(dx)
            return true
        }
        launching = false
        val before = current()
        when (section) {
            Section.TOP -> when {
                dx != 0 -> topIndex = (topIndex + dx).coerceIn(0, top.size - 1)
                dy > 0 -> section = Section.DOCK
            }
            Section.DOCK -> when {
                dx != 0 -> dockIndex = (dockIndex + dx).coerceIn(0, max(0, dock.size - 1))
                dy < 0 && top.isNotEmpty() -> { section = Section.TOP; topIndex = top.size - 1 }
                dy > 0 && inputs.isNotEmpty() -> section = Section.INPUTS
                dy > 0 && grid.isNotEmpty() -> section = Section.GRID
            }
            Section.INPUTS -> when {
                dx != 0 -> inputIndex = (inputIndex + dx).coerceIn(0, inputs.size - 1)
                dy < 0 -> section = Section.DOCK
                dy > 0 && grid.isNotEmpty() -> { section = Section.GRID; gridIndex = min(gridIndex % COLS, grid.size - 1) }
            }
            Section.GRID -> when {
                dx < 0 && gridIndex % COLS > 0 -> gridIndex--
                dx > 0 && gridIndex % COLS < COLS - 1 && gridIndex + 1 < grid.size -> gridIndex++
                dy < 0 && gridIndex >= COLS -> gridIndex -= COLS
                dy < 0 -> section = if (inputs.isNotEmpty()) Section.INPUTS else Section.DOCK
                // Son satır eksikse aşağı tuşu son uygulamaya iner.
                dy > 0 && gridIndex / COLS < (grid.size - 1) / COLS -> gridIndex = min(gridIndex + COLS, grid.size - 1)
            }
        }
        if (current() !== before) {
            sound(dx, dy)
            focusChanged(true)
        }
        return true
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
        val x = e.x / u
        val y = e.y / u
        if (panel.isOpen) {
            if (panel.select(x, y)) panel.click() else if (x < 596f) panel.pop()
            invalidate()
            return true
        }
        if (moving) { finishMove(); return true }
        for (s in Section.entries) {
            val cells = cells(s)
            // Yalnızca ekranda olanlar: kaydırılıp çıkmış kutuların son konumu geçersizdir.
            if (s != Section.GRID && camera.value > 160f) continue
            for (i in if (s == Section.GRID) firstCard()..<lastCard() else cells.indices) {
                if (!cells[i].box.contains(e.x, e.y)) continue
                section = s
                when (s) {
                    Section.TOP -> topIndex = i
                    Section.DOCK -> dockIndex = i
                    Section.INPUTS -> inputIndex = i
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
        Section.DOCK -> dock
        Section.INPUTS -> inputs
        Section.GRID -> grid
    }

    // ---- Çizim ----

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        u = w / 960f
        art.configure((FOCUS_H * u).roundToInt(), (FOCUS_W * u).roundToInt(), (FOCUS_H * u).roundToInt())
        measureLabels()
        fitHero()
        focusChanged(false)
        showBackdrop(true)
    }

    override fun isOpaque() = true
    override fun hasOverlappingRendering() = false

    private fun gridTop() = if (inputs.isEmpty()) 462f else 522f

    /** Etiket genişlikleri yalnızca veri değişince ölçülür. */
    private fun measureLabels() {
        boldPaint.textSize = 13 * u
        for (c in top) c.textW = boldPaint.measureText(c.text) / u
        boldPaint.textSize = 14 * u
        for (c in inputs) { c.text = c.input!!.label; c.textW = boldPaint.measureText(c.text) / u }
        bodyPaint.textSize = 12.5f * u
        for (c in grid) {
            c.text = TextUtils.ellipsize(c.app!!.label, bodyPaint, CARD_W * u, TextUtils.TruncateAt.END).toString()
            c.textW = bodyPaint.measureText(c.text) / u
        }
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

    private fun chipWidth(c: Cell) = c.textW + 52f

    private fun step(now: Long): Boolean {
        // Uykudan sonraki ilk kare bir ekran karesi kadar sayılır, animasyon sıçramaz.
        val dt = if (lastFrame == 0L) 0.016f else ((now - lastFrame) / 1000f).coerceIn(0.001f, 0.034f)
        lastFrame = now
        if (!motion) {
            snap(top); snap(dock); snap(inputs); snap(grid)
            camera.snap(camera.target); dockScroll.snap(dockScroll.target); inputScroll.snap(inputScroll.target)
            hero.snap(1f); press.snap(0f); toast.snap(toast.target)
        }
        var on = camera.step(dt)
        on = dockScroll.step(dt) or on
        on = inputScroll.step(dt) or on
        on = hero.step(dt) or on
        on = press.step(dt) or on
        on = toast.step(dt) or on
        on = step(top, dt) or on
        on = step(dock, dt) or on
        on = step(inputs, dt) or on
        on = step(grid, dt) or on
        on = backdrop.step(dt, motion) or on
        on = panel.step(dt, motion) or on
        return on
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
        drawBackdrop(c)
        val cam = camera.value
        c.save()
        c.translate(0f, -cam * u)
        if (cam < 300f) {
            // Aşağı inerken üst bölüm söner; altta kalan kartlarla yarışmaz.
            val fade = (1f - cam / 220f).coerceIn(0f, 1f)
            if (fade > 0.01f) { drawTop(c, fade); drawHero(c, fade) }
        }
        if (cam < DOCK_CY + FOCUS_H) drawDock(c)
        if (cam < INPUT_CY + 40f) drawInputs(c)
        drawGrid(c, cam)
        c.restore()
        panel.draw(c, u, width.toFloat(), height.toFloat(), palette)
        drawToast(c)
    }

    private fun drawBackdrop(c: Canvas) {
        val cur = backdrop.current
        if (cur == null) {
            c.drawColor(palette.low)
            return
        }
        dst.set(0f, 0f, width.toFloat(), height.toFloat())
        val prev = backdrop.previous
        val m = backdrop.mix.value.coerceIn(0f, 1f)
        if (m < 1f) {
            if (prev == null) c.drawColor(palette.low) else {
                image.alpha = 255
                crop(prev)
                c.drawBitmap(prev, src, dst, image)
            }
        }
        image.alpha = (m * 255).roundToInt()
        crop(cur)
        c.drawBitmap(cur, src, dst, image)
    }

    private fun crop(b: Bitmap) = src.set(0, 0, b.width, b.height)

    private fun drawTop(c: Canvas, fade: Float) {
        titlePaint.textSize = 30 * u
        titlePaint.color = palette.text
        titlePaint.alpha = (fade * 255).toInt()
        c.drawText(clock, MX * u, (TOP_CY + 10.5f) * u, titlePaint)
        val x = MX * u + titlePaint.measureText(clock) + 14 * u
        bodyPaint.textSize = 14 * u
        bodyPaint.color = palette.muted
        bodyPaint.alpha = (fade * 255).toInt()
        c.drawText(date, x, (TOP_CY + 9.5f) * u, bodyPaint)

        var right = 960f - MX
        for (i in top.indices.reversed()) {
            val cell = top[i]
            val f = cell.f.value.coerceIn(0f, 1f)
            val w = PILL + (cell.textW + 12f) * f
            val left = right - w
            cell.box.set(left * u, (TOP_CY - PILL / 2) * u, right * u, (TOP_CY + PILL / 2) * u)
            fill.color = if (f > 0.5f) palette.focus else palette.text
            fill.alpha = ((if (f > 0.5f) f else 0.10f + f * 0.6f) * 255 * fade).toInt()
            c.drawRoundRect(cell.box, PILL / 2 * u, PILL / 2 * u, fill)
            val ink = if (f > 0.5f) palette.onFocus else palette.text
            val icon = when (cell.id) {
                TOP_SEARCH -> R.drawable.ic_search
                TOP_CLEAN -> R.drawable.ic_clean
                TOP_NETWORK -> networkIcon
                else -> R.drawable.ic_settings
            }
            icons.draw(c, icon, (left + PILL / 2) * u, TOP_CY * u, 19 * u, ink, (fade * 255).toInt())
            if (f > 0.5f) {
                boldPaint.textSize = 13 * u
                boldPaint.color = palette.onFocus
                boldPaint.alpha = ((f - 0.5f) * 2 * 255 * fade).toInt()
                c.drawText(cell.text, (left + PILL - 3f) * u, (TOP_CY + 4.6f) * u, boldPaint)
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
        bodyPaint.color = if (moving || launching) palette.accent else palette.muted
        bodyPaint.alpha = a
        c.drawText(heroSub, x, 242 * u, bodyPaint)
    }

    private fun drawDock(c: Canvas) {
        val fade = 1f - ((camera.value - 160f) / 110f).coerceIn(0f, 1f)
        if (fade <= 0f) return
        var x = MX - dockScroll.value
        var focused = -1
        var fx = 0f
        for (i in dock.indices) {
            val cell = dock[i]
            val f = cell.f.value.coerceIn(0f, 1.05f)
            val w = TILE + (FOCUS_W - TILE) * f
            val px = x + cell.slip.value
            // Odaktaki en son çizilir ki parıltısı komşularının üstüne düşsün.
            if (cell === current() && section == Section.DOCK) { focused = i; fx = px } else if (px < 960f && px + w > 0f) dockTile(c, cell, px, w, f, fade)
            x += w + GAP
        }
        if (focused >= 0) {
            val f = dock[focused].f.value.coerceIn(0f, 1.05f)
            dockTile(c, dock[focused], fx, TILE + (FOCUS_W - TILE) * f, f, fade)
        }
    }

    private fun dockTile(c: Canvas, cell: Cell, x: Float, w: Float, f: Float, fade: Float) {
        val h = TILE + (FOCUS_H - TILE) * f
        val s = 1f - 0.05f * press.value * f
        val cw = w * s
        val ch = h * s
        val left = x + (w - cw) / 2
        val topY = DOCK_CY - ch / 2
        cell.box.set(left * u, topY * u, (left + cw) * u, (topY + ch) * u)
        val a = cell.app
        val r = 16f + 2f * f
        if (f > 0.02f) drawGlow(c, left, topY, cw, ch, a?.color ?: palette.wave, f)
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
        if (f > 0.02f) drawRing(c, cw, ch, r, f)
        c.restore()
        if (moving && cell === current()) {
            icons.draw(c, R.drawable.ic_move, (left + cw / 2) * u, (topY + ch + 20f) * u, 22 * u, palette.accent)
        }
    }

    private fun drawInputs(c: Canvas) {
        var x = MX - inputScroll.value
        boldPaint.textSize = 14 * u
        for (i in inputs.indices) {
            val cell = inputs[i]
            val f = cell.f.value.coerceIn(0f, 1f)
            val w = chipWidth(cell)
            val g = 2f * f - 2f * f * press.value
            cell.box.set((x - g) * u, (INPUT_CY - CHIP_H / 2 - g) * u, (x + w + g) * u, (INPUT_CY + CHIP_H / 2 + g) * u)
            if (x < 960f && x + w > 0f) {
                val on = f > 0.5f
                fill.color = if (on) palette.focus else palette.text
                fill.alpha = ((if (on) f else 0.10f + f * 0.6f) * 255).toInt()
                c.drawRoundRect(cell.box, CHIP_H / 2 * u, CHIP_H / 2 * u, fill)
                val ink = if (on) palette.onFocus else palette.text
                icons.draw(c, cell.input!!.icon, (x + 23f) * u, INPUT_CY * u, 19 * u, ink)
                boldPaint.color = ink
                c.drawText(cell.text, (x + 38f) * u, (INPUT_CY + 5f) * u, boldPaint)
            }
            x += w + CHIP_GAP
        }
    }

    private fun drawGrid(c: Canvas, cam: Float) {
        if (grid.isEmpty()) return
        val gt = gridTop()
        val t = (cam / 200f).coerceIn(0f, 1f)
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

    private fun gridCard(c: Canvas, i: Int, gt: Float) {
        val cell = grid[i]
        val a = cell.app!!
        val f = cell.f.value.coerceIn(0f, 1.05f)
        val s = 1f + 0.08f * f - 0.05f * press.value * f
        val w = CARD_W * s
        val h = CARD_H * s
        val cx = MX + (i % COLS) * (CARD_W + CARD_GAP) + CARD_W / 2
        val cy = gt + (i / COLS) * PITCH + CARD_H / 2
        val left = cx - w / 2
        val topY = cy - h / 2
        cell.box.set(left * u, (topY - camera.value) * u, (left + w) * u, (topY + h - camera.value) * u)
        if (f > 0.02f) drawGlow(c, left, topY, w, h, a.color, f)
        c.save()
        c.translate(left * u, topY * u)
        drawArt(c, a, ArtStore.Kind.CARD, w * u, h * u, 13 * u, 1f)
        if (f > 0.02f) drawRing(c, w, h, 13f, f)
        c.restore()
        // Ad yalnızca odaktaki kartın altında; diğerlerinde kartın kendisi zaten söylüyor.
        if (f > 0.02f) {
            bodyPaint.textSize = 12.5f * u
            bodyPaint.color = palette.text
            bodyPaint.alpha = (f.coerceAtMost(1f) * 255).toInt()
            c.drawText(cell.text, (cx - cell.textW / 2) * u, (cy + CARD_H / 2 + 18f + 4f * f) * u, bodyPaint)
        }
    }

    /** Kart hazır değilse uygulamanın rengiyle dolu kutu; hazır olunca üstüne belirir. */
    private fun drawArt(c: Canvas, a: AppEntry, kind: ArtStore.Kind, w: Float, h: Float, r: Float, alpha: Float) {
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
        const val TOP_CLEAN = 2
        const val TOP_NETWORK = 3
        const val TOP_SETTINGS = 4
        private const val ADD = 99
        private const val LONG_PRESS_MS = 450L

        // 960x540 birimlik sahne ölçüleri. 48 birimlik kenar payı TV'lerin overscan kırpmasını karşılar.
        private const val MX = 48f
        private const val TOP_CY = 48f
        private const val PILL = 36f
        private const val DOCK_CY = 332f
        private const val TILE = 84f
        private const val FOCUS_W = 185f
        private const val FOCUS_H = 104f
        private const val GAP = 14f
        private const val INPUT_CY = 436f
        private const val CHIP_H = 38f
        private const val CHIP_GAP = 10f
        private const val COLS = 5
        private const val CARD_W = 160f
        private const val CARD_H = 90f
        private const val CARD_GAP = 16f
        private const val PITCH = 118f
    }
}
