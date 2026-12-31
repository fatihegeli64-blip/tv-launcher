package tv.dalga.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

/** Testlerde kullanılan sahte uygulamalar, sahte ikonlar ve sahneyi süren yardımcı. */
class DemoApp(val name: String, val bg: Int, val fg: Int, val glyph: String, val adaptive: Boolean = true, val wide: Boolean = false)

private class Glyph(val text: String, val color: Int, val bg: Int?, val scale: Float, val w: Int = 108, val h: Int = 108) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    override fun draw(c: Canvas) {
        val b = bounds
        if (bg != null) { p.color = bg; c.drawRoundRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), b.height() * .2f, b.height() * .2f, p) }
        p.color = color
        p.textSize = b.height() * scale
        c.drawText(text, b.exactCenterX(), b.exactCenterY() + p.textSize * .36f, p)
    }
    override fun setAlpha(a: Int) = Unit
    override fun setColorFilter(f: ColorFilter?) = Unit
    @Deprecated("") override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth() = w
    override fun getIntrinsicHeight() = h
}

class DemoRenderer(ctx: Context, private val demo: Map<String, DemoApp>) : ArtRenderer(ctx, ctx.resources.getFont(R.font.body_bold)) {
    override fun icon(a: AppEntry): Drawable? = demo[a.pkg]?.let {
        if (it.adaptive) AdaptiveIconDrawable(ColorDrawable(it.bg), Glyph(it.glyph, it.fg, null, 0.34f)) else Glyph(it.glyph, it.fg, it.bg, 0.6f)
    }
    override fun banner(a: AppEntry): Drawable? = demo[a.pkg]?.takeIf { it.wide }?.let { Glyph(it.name, it.fg, it.bg, 0.26f, 320, 180).let { g -> Flat(it.bg, g) } }
    private class Flat(val c: Int, val top: Drawable) : Drawable() {
        override fun draw(cv: Canvas) { cv.save(); cv.clipRect(bounds); cv.drawColor(c); top.bounds = bounds; top.draw(cv); cv.restore() }
        override fun setAlpha(a: Int) = Unit
        override fun setColorFilter(f: ColorFilter?) = Unit
        @Deprecated("") override fun getOpacity() = PixelFormat.OPAQUE
        override fun getIntrinsicWidth() = 320
        override fun getIntrinsicHeight() = 180
    }
}

class FakeHost : HomeView.Host {
    val log = ArrayList<String>()
    var opened: String? = null
    lateinit var onMenu: (AppEntry) -> Unit
    override fun open(a: AppEntry) { log += "open:${a.label}" }
    override fun open(w: WatchEntry) { log += "watch:${w.title}" }
    override fun open(i: InputEntry) { log += "input:${i.label}" }
    override fun shelfShown(a: AppEntry) { shelf = a.label }
    var shelf: String? = null
    override fun menu(a: AppEntry) { log += "menu:${a.label}"; if (::onMenu.isInitialized) onMenu(a) }
    override fun inputMenu(i: InputEntry) { log += "inputmenu:${i.label}" }
    override fun addToDock() { log += "add" }
    override fun top(id: Int) { log += "top:$id" }
    override fun dockReordered(order: List<AppEntry>) { log += "order:" + order.joinToString(",") { it.label } }
    override fun lastOpened(a: AppEntry) = opened
}

class Stage(w: Int = 1920, h: Int = 1080, count: Int = Int.MAX_VALUE, dockSize: Int = 7, watch: Int = 0, shelf: Int = 0) {
    val activity: Activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val apps = DEMO.take(count).associateBy { "app." + it.name.lowercase().filter(Char::isLetterOrDigit) }
    private val renderer = DemoRenderer(activity, apps)
    val store = ArtStore(activity, renderer, hardware = false)
    var watchEntries = emptyList<WatchEntry>()
        private set
    val host = FakeHost()
    val entries = apps.map { (pkg, d) -> AppEntry(pkg, "$pkg.Main", d.name, d.name.hashCode(), false, true).also(renderer::analyze) }
    private var time = 1000L
    private val frame = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(frame)

    val view = object : HomeView(activity, store, host, hardware = false) {
        override fun frameTime() = time
    }

    init {
        activity.setContentView(view)
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        view.setTop(listOf(HomeView.TOP_SEARCH to "Ara", HomeView.TOP_NETWORK to "Ağ", HomeView.TOP_SETTINGS to "Ayarlar"))
        view.setNetwork(R.drawable.ic_wifi, "Wi-Fi")
        view.setClock("21:42", "26 Aralık Cumartesi")
        view.setApps(entries.take(dockSize), entries.sortedBy { it.label })
        watchEntries = List(watch) { i -> demoWatch(i) }
        view.setWatch(watchEntries)
        // İlk [shelf] uygulamanın altışar içeriği var, diğerlerinin yok.
        if (shelf > 0) view.setShelves(entries.take(shelf).withIndex().associate { (k, a) -> a.pkg to List(6) { demoWatch(it + k, a) } })
        view.resumeScene()
        settle()
    }

    fun demoInputs() = listOf(
        InputEntry("live", "Canlı TV", R.drawable.ic_tv, listOf(Intent())),
        InputEntry("hdmi1", "HDMI 1", R.drawable.ic_hdmi, listOf(Intent())),
        InputEntry("hdmi2", "HDMI 2", R.drawable.ic_hdmi, listOf(Intent())),
        InputEntry("av", "AV", R.drawable.ic_av, listOf(Intent())),
    )

    fun demoWatch(i: Int, app: AppEntry = entries[i % entries.size]): WatchEntry {
        val (title, sub, progress) = POSTERS[i % POSTERS.size]
        val file = File(activity.cacheDir, "p$i")
        val b = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        paintPoster(Canvas(b), i)
        file.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return WatchEntry(app, title, "${app.label} · $sub", progress, null, file, Intent()).also(renderer::analyze)
    }

    /** Örnek afiş: gökyüzü, güneş, dağlar. */
    private fun paintPoster(c: Canvas, i: Int) {
        val (sky, sun, land) = SCENES[i % SCENES.size]
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = android.graphics.LinearGradient(0f, 0f, 0f, 360f, sky, ArtRenderer.mix(sky, sun, 0.55f), android.graphics.Shader.TileMode.CLAMP)
        c.drawPaint(p)
        p.shader = null
        p.color = sun
        c.drawCircle(200f + i * 67 % 260, 150f, 62f, p)
        for (k in 0..2) {
            p.color = ArtRenderer.mix(land, sky, 0.5f - k * 0.25f)
            val path = android.graphics.Path().apply {
                moveTo(0f, 360f)
                for (x in 0..640 step 40) lineTo(x.toFloat(), 230f + k * 38 + 34f * kotlin.math.sin(x * 0.013f * (k + 1) + i * 1.7f + k))
                lineTo(640f, 360f)
            }
            c.drawPath(path, p)
        }
    }

    fun frame(ms: Long = 16) { time += ms; view.draw(canvas) }

    /** Arka plan işleri ve yaylar durulana kadar kare çizer. */
    fun settle() {
        repeat(6) {
            ShadowLooper.idleMainLooper(200, TimeUnit.MILLISECONDS)
            for (e in listOf(Work.io, Work.art)) e.submit {}.get(20, TimeUnit.SECONDS)
            ShadowLooper.idleMainLooper()
            repeat(40) { frame() }
        }
    }

    fun key(code: Int, times: Int = 1) = repeat(times) {
        val t = SystemClock.uptimeMillis()
        view.onKeyDown(code, KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        view.onKeyUp(code, KeyEvent(t, t + 40, KeyEvent.ACTION_UP, code, 0))
    }

    fun hold(code: Int) {
        val t = SystemClock.uptimeMillis()
        view.onKeyDown(code, KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        for (i in 1..4) view.onKeyDown(code, KeyEvent(t, t + 200L * i, KeyEvent.ACTION_DOWN, code, i))
        view.onKeyUp(code, KeyEvent(t, t + 900, KeyEvent.ACTION_UP, code, 0))
    }

    fun shot(name: String): Bitmap {
        val dir = File(System.getProperty("shots") ?: "build/shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return frame
    }

    companion object {
        private fun c(s: String) = Color.parseColor(s)
        private val POSTERS = listOf(
            Triple("Kıyıda Bir Yaz", "24 dk kaldı", 0.62f), Triple("Bozkırın Sesi", "3. Bölüm", 0f), Triple("Gece Treni", "51 dk kaldı", 0.3f),
            Triple("Uzak Işıklar", "Yeni bölüm", 0f), Triple("Kuzey Rüzgârı", "Belgesel", 0f), Triple("Son Durak", "12 dk kaldı", 0.85f),
        )
        private val SCENES = listOf(
            Triple(c("#1B3A6B"), c("#FFB25E"), c("#0C1F2E")), Triple(c("#B4552D"), c("#FFE3A1"), c("#4A1F14")), Triple(c("#1A1038"), c("#E8E2FF"), c("#0A0616")),
            Triple(c("#0F5C5A"), c("#F6F1C9"), c("#06302E")), Triple(c("#6E94B8"), c("#FFFFFF"), c("#21384C")), Triple(c("#5B1A44"), c("#FF7A6B"), c("#210A1B")),
        )
        val DEMO = listOf(
            DemoApp("YouTube", c("#FF0033"), Color.WHITE, "▶"),
            DemoApp("Netflix", c("#0B0B0B"), c("#E50914"), "N", wide = true),
            DemoApp("Prime Video", c("#00A8E1"), Color.WHITE, "p"),
            DemoApp("Disney+", c("#0B1E6B"), Color.WHITE, "D+", wide = true),
            DemoApp("tabii", c("#19C37D"), Color.WHITE, "t"),
            DemoApp("Exxen", c("#FFD400"), c("#111111"), "X"),
            DemoApp("Spotify", c("#121212"), c("#1ED760"), "S"),
            DemoApp("TRT İzle", c("#E4002B"), Color.WHITE, "TRT", adaptive = false),
            DemoApp("GAİN", c("#2B2B2B"), c("#FF5A36"), "G"),
            DemoApp("VLC", c("#FF8800"), Color.WHITE, "V", adaptive = false),
            DemoApp("Tarayıcı", c("#2C6BED"), Color.WHITE, "T"),
            DemoApp("Dosya Yöneticisi", c("#F2F2EE"), c("#3A6EA5"), "D"),
            DemoApp("Kodi", c("#12B2E7"), Color.WHITE, "K"),
            DemoApp("Galeri", c("#8E44AD"), Color.WHITE, "G", adaptive = false),
            DemoApp("Hava Durumu", c("#3498DB"), c("#FFE27A"), "H"),
            DemoApp("Plex", c("#1F2326"), c("#EBAF00"), "P"),
            DemoApp("Twitch", c("#9146FF"), Color.WHITE, "T", wide = true),
        )
    }
}
