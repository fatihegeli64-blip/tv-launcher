package tv.dalga.launcher

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.text.TextUtils
import android.util.SparseArray

/** Tek renkli vektör ikonlar. */
class Icons(private val res: Resources) {
    private val cache = SparseArray<Drawable>()

    fun draw(c: Canvas, id: Int, cx: Float, cy: Float, size: Float, color: Int, alpha: Int = 255) {
        // Aynı ikon aynı karede iki renkte çizilebilir; renk başına ayrı kopya tutmak yeniden boyamayı önler.
        val key = id * 31 + color
        val d = cache.get(key) ?: res.getDrawable(id, null).mutate().also { it.setTint(color); cache.put(key, it) }
        val h = size / 2
        d.setBounds((cx - h).toInt(), (cy - h).toInt(), (cx + h).toInt(), (cy + h).toInt())
        d.alpha = alpha
        d.draw(c)
    }

    fun clear() = cache.clear()
}

class PanelRow(
    val icon: Int,
    val title: String,
    val sub: String? = null,
    val value: String? = null,
    /** Açık/kapalı ayar: sağda bir anahtar çizilir. null ise anahtar yok. */
    val toggle: Boolean? = null,
    val swatch: Palette? = null,
    val picture: Picture? = null,
    val app: AppEntry? = null,
    val enabled: Boolean = true,
    val action: () -> Unit,
)

/** Satırın başındaki küçük resim: bir arka plan önizlemesi. */
class Picture(first: Bitmap) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val matrix = Matrix()
    var image: Bitmap = first
        set(v) { field = v; paint.shader = null }

    fun draw(c: Canvas, at: RectF, radius: Float) {
        val s = paint.shader ?: BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { paint.shader = it }
        matrix.setScale(at.width() / image.width, at.height() / image.height)
        matrix.postTranslate(at.left, at.top)
        s.setLocalMatrix(matrix)
        c.drawRoundRect(at, radius, radius, paint)
    }
}

/** [clear] açıkken arkadaki ekran az karartılır; arka plan seçerken gerçek hali görünsün diye. */
class PanelPage(val title: String, val sub: String?, val app: AppEntry? = null, val clear: Boolean = false, private val build: () -> List<PanelRow>) {
    var rows = build()
        private set
    var index = rows.indexOfFirst { it.enabled }.coerceAtLeast(0)

    fun rebuild() {
        rows = build()
        index = index.coerceIn(0, (rows.size - 1).coerceAtLeast(0))
        if (rows.getOrNull(index)?.enabled == false) index = rows.indexOfFirst { it.enabled }.coerceAtLeast(0)
    }
}

/** Sağdan kayan yan panel: ayarlar, uygulama menüsü, uygulama seçici. Tüm ölçüler 960x540 birimlik sahneye göredir. */
class Panel(private val icons: Icons, private val art: ArtStore, private val title: TextPaint, private val body: TextPaint) {
    private val stack = ArrayList<PanelPage>()
    val open = Spring(0f, 22f)
    private val scroll = Spring(0f, 22f, 0.2f)
    private val shade = Spring(SHADE, 14f, 0.5f)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val frame = RectF()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x24FFFFFF }

    /** Kapanış animasyonu bitene kadar çizilecek son sayfa. */
    private var last: PanelPage? = null

    val isOpen get() = stack.isNotEmpty()
    val page get() = stack.lastOrNull()

    fun push(p: PanelPage) {
        stack.add(p)
        last = p
        // Panel yeni açılıyorsa karartma onunla birlikte belirir, açıkken sayfa değişirse yumuşakça geçer.
        if (open.target == 0f) shade.snap(shadeOf(p)) else shade.target = shadeOf(p)
        open.target = 1f
        scroll.snap(targetScroll(p))
    }

    /** Bir sayfa geri gider; son sayfaysa paneli kapatır. */
    fun pop() {
        if (stack.isEmpty()) return
        stack.removeAt(stack.size - 1)
        val p = page
        if (p == null) open.target = 0f else {
            p.rebuild()
            last = p
            shade.target = shadeOf(p)
            scroll.snap(targetScroll(p))
        }
    }

    fun close() {
        stack.clear()
        open.target = 0f
    }

    private fun shadeOf(p: PanelPage) = if (p.clear) SHADE / 4 else SHADE

    fun refresh() {
        for (i in stack.indices) stack[i].rebuild()
        page?.let { scroll.target = targetScroll(it) }
    }

    fun move(d: Int): Boolean {
        val p = page ?: return false
        var i = p.index + d
        while (i in p.rows.indices && !p.rows[i].enabled) i += d
        if (i !in p.rows.indices) return false
        p.index = i
        scroll.target = targetScroll(p)
        return true
    }

    fun click() {
        page?.let { p -> p.rows.getOrNull(p.index)?.takeIf { it.enabled }?.action?.invoke() }
    }

    /** Ekran noktasındaki satırı seçer. */
    fun select(x: Float, y: Float): Boolean {
        val p = page ?: return false
        if (x < LEFT) return false
        val i = ((y - TOP + scroll.value) / ROW).toInt()
        if (y < TOP || i !in p.rows.indices || !p.rows[i].enabled) return false
        p.index = i
        return true
    }

    private fun targetScroll(p: PanelPage): Float {
        val visible = 540f - TOP - INSET - 14f
        val max = (p.rows.size * ROW - visible).coerceAtLeast(0f)
        return (p.index * ROW - visible / 2 + ROW / 2).coerceIn(0f, max)
    }

    fun step(dt: Float, animate: Boolean): Boolean {
        if (!animate) { open.snap(open.target); scroll.snap(scroll.target); shade.snap(shade.target) }
        val a = open.step(dt)
        return scroll.step(dt) or shade.step(dt) or a
    }

    fun draw(c: Canvas, u: Float, w: Float, h: Float, pal: Palette, backdrop: Backdrop, at: RectF) {
        val t = open.value
        val p = page ?: last ?: return
        if (t <= 0.002f) return
        fill.color = 0xFF000000.toInt()
        fill.alpha = (t * shade.value).toInt().coerceIn(0, 255)
        c.drawRect(0f, 0f, w, h, fill)

        c.save()
        val tx = (960f - (960f - LEFT) * t) * u
        c.translate(tx, 0f)
        val pw = (960f - LEFT) * u
        val edge = pw - INSET * u
        backdrop.glass(at, tx, 0f)?.let { c.drawRoundRect(0f, INSET * u, edge, h - INSET * u, RADIUS * u, RADIUS * u, it) }
        fill.color = pal.panel
        fill.alpha = 208
        c.drawRoundRect(0f, INSET * u, edge, h - INSET * u, RADIUS * u, RADIUS * u, fill)
        line.strokeWidth = u
        c.drawRoundRect(u / 2, (INSET + .5f) * u, edge - u / 2, h - (INSET + .5f) * u, RADIUS * u, RADIUS * u, line)

        val right = edge - 26 * u
        // Satırlar başlığın altından kayar, panelin yuvarlak köşesine taşmaz.
        c.save()
        c.clipRect(0f, (TOP - 6) * u, edge, h - (INSET + 8) * u)
        for (i in p.rows.indices) {
            val y = (TOP + i * ROW - scroll.value) * u
            if (y > h || y < (TOP - ROW - 8) * u) continue
            row(c, u, p.rows[i], i == p.index, y, right, pal)
        }
        c.restore()

        var x = 28 * u
        p.app?.let { a ->
            val s = 40 * u
            c.save()
            c.translate(x, 42 * u)
            val art = art.get(a, ArtStore.Kind.TILE)
            if (art != null) {
                art.shown = 1f
                art.fit(s, s)
                art.paint.alpha = 255
                c.drawRoundRect(0f, 0f, s, s, 9 * u, 9 * u, art.paint)
            } else {
                fill.color = a.color
                c.drawRoundRect(0f, 0f, s, s, 9 * u, 9 * u, fill)
            }
            c.restore()
            x += s + 14 * u
        }
        title.textSize = 24 * u
        title.color = pal.text
        text(c, p.title, x, (if (p.sub == null) 70 else 61) * u, right, title)
        p.sub?.let {
            body.textSize = 12 * u
            body.color = pal.muted
            text(c, it, x, 79 * u, right, body)
        }
        c.restore()
    }

    private fun row(c: Canvas, u: Float, r: PanelRow, focused: Boolean, y: Float, right: Float, pal: Palette) {
        val cy = y + ROW / 2 * u
        if (focused) {
            fill.color = pal.focus
            c.drawRoundRect(12 * u, y + 1 * u, right + 14 * u, y + (ROW - 1) * u, 15 * u, 15 * u, fill)
        }
        val ink = if (focused) pal.onFocus else pal.text
        val soft = if (focused) ArtRenderer.mix(pal.onFocus, pal.focus, 0.28f) else pal.muted
        val alpha = if (r.enabled) 255 else 110
        val icx = 42 * u
        val a = r.app
        when {
            r.swatch != null -> {
                fill.color = r.swatch.wave
                c.drawCircle(icx, cy, 11 * u, fill)
                fill.color = r.swatch.accent
                c.drawCircle(icx, cy, 5 * u, fill)
            }
            r.picture != null -> {
                frame.set(icx - 20 * u, cy - 12 * u, icx + 20 * u, cy + 12 * u)
                r.picture.draw(c, frame, 5 * u)
                if (!focused) c.drawRoundRect(frame, 5 * u, 5 * u, line)
            }
            a != null -> {
                val s = 28 * u
                c.save()
                c.translate(icx - s / 2, cy - s / 2)
                val t = art.get(a, ArtStore.Kind.TILE)
                if (t != null) {
                    t.shown = 1f
                    t.fit(s, s)
                    t.paint.alpha = 255
                    c.drawRoundRect(0f, 0f, s, s, 7 * u, 7 * u, t.paint)
                } else {
                    fill.color = a.color
                    c.drawRoundRect(0f, 0f, s, s, 7 * u, 7 * u, fill)
                }
                c.restore()
            }
            else -> icons.draw(c, r.icon, icx, cy, 20 * u, ink, alpha)
        }

        var end = right
        r.toggle?.let { on ->
            // Anahtar: dolu iz = açık (accent), topuz sağda; kapalıyken soluk iz, topuz solda.
            val tw = 34f * u
            val th = 18f * u
            val tx = end - tw
            fill.color = if (on) pal.accent else ink
            fill.alpha = if (on) alpha else (alpha * 0.28f).toInt()
            c.drawRoundRect(tx, cy - th / 2, tx + tw, cy + th / 2, th / 2, th / 2, fill)
            fill.color = ink
            fill.alpha = alpha
            c.drawCircle(if (on) tx + tw - 9 * u else tx + 9 * u, cy, 7 * u, fill)
            end -= tw + 12 * u
        }
        r.value?.let {
            body.textSize = 13 * u
            body.color = if (focused) ink else pal.accent
            val vw = body.measureText(it)
            c.drawText(it, end - vw, cy + 4.5f * u, body)
            end -= vw + 12 * u
        }
        body.textSize = 15 * u
        body.color = ink
        body.alpha = alpha
        val x = (if (r.picture != null) 76 else 66) * u
        if (r.sub == null) text(c, r.title, x, cy + 5.2f * u, end, body) else {
            text(c, r.title, x, cy - 1.5f * u, end, body)
            body.textSize = 11.5f * u
            body.color = soft
            text(c, r.sub, x, cy + 14 * u, end, body)
        }
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, right: Float, p: TextPaint) {
        if (p.measureText(s) <= right - x) c.drawText(s, x, y, p)
        else c.drawText(TextUtils.ellipsize(s, p, right - x, TextUtils.TruncateAt.END).toString(), x, y, p)
    }

    private companion object {
        /** Panel ekran kenarından ayrık durur. */
        const val INSET = 18f
        const val SHADE = 128f
        const val RADIUS = 28f
        const val LEFT = 590f
        const val TOP = 104f
        const val ROW = 48f
    }
}
