package tv.dalga.launcher

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/** Uygulama adları ve içerik başlıkları içinde arama. Tamamı cihazda, ağ gerekmez. */
class SearchIndex(items: List<Artwork>) {
    private class Item(val art: Artwork, val text: String)

    private val items = items.map { Item(it, fold(if (it is WatchEntry) it.title else (it as AppEntry).label)) }

    /** Önce adı [q] ile başlayanlar, sonra içindeki bir sözcük başlayanlar, sonra herhangi bir yerinde geçenler. */
    fun find(q: String): List<Artwork> = items
        .mapNotNull { i ->
            when {
                i.text.startsWith(q) -> 0
                i.text.contains(" $q") -> 1
                i.text.contains(q) -> 2
                else -> return@mapNotNull null
            } to i.art
        }
        .sortedBy { it.first }
        .map { it.second }

    /** [q]'nun ardına yazıldığında en az bir sonuç bırakan karakterler. */
    fun next(q: String): Set<Char> {
        val out = HashSet<Char>()
        for (i in items) {
            var at = i.text.indexOf(q)
            // Boş yazı metnin sonunda da "bulunur"; sınır olmazsa döngü bitmez.
            while (at >= 0 && at + q.length < i.text.length) {
                out.add(i.text[at + q.length])
                at = i.text.indexOf(q, at + 1)
            }
        }
        return out
    }

    companion object {
        /**
         * Kumandayla yazarken ı/i, ş/s ya da é/e ayrımı aranmaz: "gain" GAİN'i, "disney" Disney+'ı bulur.
         * Sonuçta yalnızca a-z, 0-9 ve tek boşluklar kalır.
         */
        fun fold(s: String): String {
            val plain = Normalizer.normalize(s.replace('ı', 'i'), Normalizer.Form.NFD).lowercase(Locale.ROOT)
            val out = StringBuilder(plain.length)
            for (ch in plain) when {
                ch in 'a'..'z' || ch in '0'..'9' -> out.append(ch)
                Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> Unit
                out.isNotEmpty() && out.last() != ' ' -> out.append(' ')
            }
            return out.toString().trimEnd()
        }
    }
}

/**
 * Tam ekran arama: solda harfler, sağda yazdıkça daralan sonuçlar. Sonuç bırakmayacak harfler sönük görünür.
 * Tüm ölçüler 960x540 birimlik sahneye göredir.
 */
class SearchPane(
    private val icons: Icons,
    private val title: TextPaint,
    private val body: TextPaint,
    private val words: Words,
    private val cards: Cards,
) {
    class Words(
        val hint: String, val recent: String, val results: String, val none: String, val noneSub: String,
        val space: String, val delete: String, val clear: String, val system: String,
    )

    /** Kartları ana ekran çizer; aynı görsel aynı bellekten kullanılır. */
    interface Cards {
        fun cell(a: Artwork): HomeView.Cell
        fun draw(c: Canvas, cell: HomeView.Cell, x: Float, y: Float, alpha: Float)
    }

    val open = Spring(0f, 18f)
    val isOpen get() = open.target == 1f

    var query = ""
        private set
    private var index = SearchIndex(emptyList())
    private var recents = emptyList<AppEntry>()
    private var system: ((String) -> Unit)? = null
    private var hits = emptyList<HomeView.Cell>()
    private val reach = BooleanArray(KEYS.size)
    private var reachSpace = true

    var inHits = false
        private set
    private var hit = 0
    private var row = 0
    private var col = 0

    private val scroll = Spring(0f, 18f, 0.1f)

    /** Tuş vurgusu tuştan tuşa kayar. */
    private val kx = Spring(0f, 34f, 0.1f)
    private val ky = Spring(0f, 34f, 0.1f)
    private val kw = Spring(KEY, 34f, 0.1f)
    private val kf = Spring(1f, 26f)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x24FFFFFF }

    /** Odaktaki sonuç. */
    val current get() = if (inHits) hits.getOrNull(hit) else null

    /** Arka planın rengini alacağı görsel: odaktaki, yazarken en iyi eşleşme. */
    val light: Artwork? get() = (current ?: hits.firstOrNull().takeIf { query.isNotEmpty() })?.art

    /** [system]: TV'nin kendi aramasını açar; TV'de yoksa null. */
    fun show(items: List<Artwork>, recents: List<AppEntry>, system: ((String) -> Unit)?) {
        this.system = system
        this.recents = recents
        index = SearchIndex(items)
        query = ""
        row = 0
        col = 0
        aimKey()
        kx.snap(kx.target); ky.snap(ky.target); kw.snap(kw.target)
        changed()
        open.target = 1f
    }

    fun close() { open.target = 0f }

    /** Uygulamalar ya da içerikler arka planda değişti; yazılan ve odak yerinde kalır. */
    fun refresh(items: List<Artwork>) {
        index = SearchIndex(items)
        recents = recents.filter { it in items }
        val keep = inHits
        val at = hit
        changed()
        if (keep && hits.isNotEmpty()) { inHits = true; hit = at.coerceAtMost(hits.size - 1); aimHits() }
    }

    fun type(ch: Char): Boolean {
        val s = if (ch == ' ') " " else SearchIndex.fold(ch.toString())
        if (s.isEmpty() || s == " " && (query.isEmpty() || query.endsWith(' ')) || query.length >= MAX) return false
        query += s
        changed()
        return true
    }

    fun erase() { query = query.dropLast(1); changed() }
    fun clear() { query = ""; changed() }

    private fun changed() {
        val old = hits
        val found = if (query.isEmpty()) recents else index.find(query)
        hits = found.map { a -> old.firstOrNull { it.art === a } ?: cards.cell(a) }
        val next = index.next(query)
        for (i in KEYS.indices) reach[i] = KEYS[i][0] in next
        reachSpace = ' ' in next
        inHits = false
        hit = 0
        scroll.target = 0f
        aimHits()
    }

    // ---- Odak ----

    fun move(dx: Int, dy: Int): Boolean = if (inHits) moveHit(dx, dy) else moveKey(dx, dy)

    private fun moveHit(dx: Int, dy: Int): Boolean {
        val c = hit % COLS
        val to = when {
            dx < 0 && c == 0 -> { inHits = false; aimHits(); return true }
            dx < 0 -> hit - 1
            dx > 0 -> if (c < COLS - 1) hit + 1 else return false
            dy < 0 -> hit - COLS
            hit / COLS < (hits.size - 1) / COLS -> (hit + COLS).coerceAtMost(hits.size - 1)
            else -> return false
        }
        if (to !in hits.indices) return false
        hit = to
        aimHits()
        return true
    }

    private fun moveKey(dx: Int, dy: Int): Boolean {
        if (dy != 0) {
            val to = row + dy
            if (to < 0 || to > if (system == null) ACTIONS else SYSTEM) return false
            row = to
        } else {
            // Alt sıradaki geniş tuşlar ikişer sütun kaplar.
            val span = span()
            val to = (col / span + dx) * span
            if (to < 0) return false
            if (to >= KEY_COLS) {
                if (hits.isEmpty()) return false
                val near = ((ky.target + KEY / 2 - HY - CARD_H / 2 + scroll.target) / PITCH).roundToInt().coerceAtLeast(0)
                inHits = true
                hit = (near * COLS).coerceAtMost((hits.size - 1) / COLS * COLS)
                aimHits()
                return true
            }
            col = to
        }
        aimKey()
        return true
    }

    private fun span() = when (row) { ACTIONS -> 2; SYSTEM -> KEY_COLS; else -> 1 }

    private fun aimKey() {
        val span = span()
        kx.target = KX + col / span * span * KEY_PITCH
        ky.target = KY + row * KEY_PITCH
        kw.target = KEY + (span - 1) * KEY_PITCH
    }

    private fun aimHits() {
        for (i in hits.indices) hits[i].f.target = if (inHits && i == hit) 1f else 0f
        kf.target = if (inHits) 0f else 1f
        if (!inHits) return
        val rows = (hits.size + COLS - 1) / COLS
        scroll.target = (hit / COLS * PITCH - PITCH).coerceIn(0f, (HY + rows * PITCH - 520f).coerceAtLeast(0f))
    }

    /** Tuşa basar ya da odaktaki sonucu açılmak üzere döndürür. */
    fun click(): HomeView.Cell? {
        if (inHits) return current
        when (row) {
            SYSTEM -> system?.invoke(query)
            ACTIONS -> when (col / 2) { 0 -> type(' '); 1 -> erase(); else -> clear() }
            else -> type(KEYS[row * KEY_COLS + col][0])
        }
        return null
    }

    /** Tamam tuşu basılı tutuldu: Sil tuşu hepsini siler. */
    fun hold() { if (!inHits && row == ACTIONS && col / 2 == 1) clear() }

    /** Sonuçlardan harflere döner; zaten harflerdeyse false. */
    fun back(): Boolean {
        if (!inHits) return false
        inHits = false
        aimHits()
        return true
    }

    /** Ekran noktasındaki tuşu ya da sonucu seçer. [x] ve [y] sahne birimi, [px] ve [py] piksel. */
    fun select(x: Float, y: Float, px: Float, py: Float): Boolean {
        val i = hits.indexOfFirst { it.box.contains(px, py) }
        if (i >= 0 && y > CLIP) { inHits = true; hit = i; aimHits(); return true }
        val r = ((y - KY) / KEY_PITCH).toInt()
        val c = ((x - KX) / KEY_PITCH).toInt()
        if (y < KY || x < KX || c >= KEY_COLS || r > if (system == null) ACTIONS else SYSTEM) return false
        inHits = false
        row = r
        col = c
        aimKey()
        aimHits()
        return true
    }

    /** Ekran okuyucu için odaktaki öğe. */
    fun spoken(): String = current?.text ?: when (row) {
        SYSTEM -> words.system
        ACTIONS -> when (col / 2) { 0 -> words.space; 1 -> words.delete; else -> words.clear }
        else -> KEYS[row * KEY_COLS + col]
    }

    // ---- Çizim ----

    fun step(dt: Float, animate: Boolean): Boolean {
        if (!animate) {
            open.snap(open.target); scroll.snap(scroll.target); kx.snap(kx.target); ky.snap(ky.target); kw.snap(kw.target); kf.snap(kf.target)
            for (i in hits.indices) hits[i].f.snap(hits[i].f.target)
        }
        var on = open.step(dt)
        on = scroll.step(dt) or on
        on = kx.step(dt) or on
        on = ky.step(dt) or on
        on = kw.step(dt) or on
        on = kf.step(dt) or on
        for (i in hits.indices) on = hits[i].f.step(dt) or on
        return on
    }

    fun draw(c: Canvas, u: Float, pal: Palette, backdrop: Backdrop, at: RectF, t: Float, press: Float) {
        val a = (t * 255).toInt()
        c.save()
        c.translate(0f, (1f - t) * 26f * u)
        drawQuery(c, u, pal, a)
        drawKeys(c, u, pal, backdrop, at, t, press)
        drawHits(c, u, pal, t)
        c.restore()
    }

    private fun drawQuery(c: Canvas, u: Float, pal: Palette, a: Int) {
        icons.draw(c, R.drawable.ic_search, 61 * u, 75 * u, 27 * u, pal.text, a)
        val x = 88 * u
        val empty = query.isEmpty()
        title.textSize = (if (empty) 28 else 40) * u
        title.color = if (empty) pal.muted else pal.text
        title.alpha = a
        c.drawText(if (empty) words.hint else query, if (empty) x + 12 * u else x, (if (empty) 84 else 88) * u, title)
        fill.color = pal.accent
        fill.alpha = a
        val cx = if (empty) x else x + title.measureText(query) + 6 * u
        c.drawRoundRect(cx, 56 * u, cx + 3 * u, 94 * u, 1.5f * u, 1.5f * u, fill)
    }

    private fun drawKeys(c: Canvas, u: Float, pal: Palette, backdrop: Backdrop, at: RectF, t: Float, press: Float) {
        val a = (t * 255).toInt()
        val bottom = KY + (if (system == null) ACTIONS + 1 else SYSTEM + 1) * KEY_PITCH - (KEY_PITCH - KEY) + 14f
        val r = 24 * u
        backdrop.glass(at, 0f, (1f - t) * 26f * u)?.let {
            it.alpha = a
            c.drawRoundRect(48 * u, (KY - 14) * u, 350 * u, bottom * u, r, r, it)
        }
        fill.color = pal.panel
        fill.alpha = (t * 190).toInt()
        c.drawRoundRect(48 * u, (KY - 14) * u, 350 * u, bottom * u, r, r, fill)
        line.strokeWidth = u
        line.alpha = (t * 36).toInt()
        c.drawRoundRect(48.5f * u, (KY - 13.5f) * u, 349.5f * u, (bottom - .5f) * u, r, r, line)

        // Geniş tuşların zemini.
        fill.color = pal.text
        fill.alpha = (t * 20).toInt()
        for (i in 0..2) wide(c, u, KX + i * 2 * KEY_PITCH, ACTIONS, KEY + KEY_PITCH)
        if (system != null) wide(c, u, KX, SYSTEM, KEY + 5 * KEY_PITCH)

        val f = kf.value.coerceIn(0f, 1f)
        if (f > 0.01f) {
            val g = 2f * press
            fill.color = pal.focus
            fill.alpha = (f * a).toInt()
            c.drawRoundRect((kx.value + g) * u, (ky.value + g) * u, (kx.value + kw.value - g) * u, (ky.value + KEY - g) * u, 12 * u, 12 * u, fill)
        }

        body.textSize = 18 * u
        for (i in KEYS.indices) {
            val on = !inHits && row == i / KEY_COLS && col == i % KEY_COLS
            ink(pal, on, reach[i], a)
            label(c, u, KEYS[i], KX + i % KEY_COLS * KEY_PITCH, i / KEY_COLS, KEY, 6.2f)
        }
        body.textSize = 13 * u
        for (i in 0..2) {
            ink(pal, !inHits && row == ACTIONS && col / 2 == i, if (i == 0) reachSpace else query.isNotEmpty(), a)
            label(c, u, when (i) { 0 -> words.space; 1 -> words.delete; else -> words.clear }, KX + i * 2 * KEY_PITCH, ACTIONS, KEY + KEY_PITCH, 4.6f)
        }
        if (system != null) {
            ink(pal, !inHits && row == SYSTEM, true, a)
            label(c, u, words.system, KX, SYSTEM, KEY + 5 * KEY_PITCH, 4.6f)
        }
    }

    private fun wide(c: Canvas, u: Float, x: Float, row: Int, w: Float) {
        val y = KY + row * KEY_PITCH
        c.drawRoundRect(x * u, y * u, (x + w) * u, (y + KEY) * u, 12 * u, 12 * u, fill)
    }

    private fun ink(pal: Palette, on: Boolean, reachable: Boolean, a: Int) {
        body.color = if (on) pal.onFocus else pal.text
        body.alpha = if (reachable || on) a else a * 70 / 255
    }

    private fun label(c: Canvas, u: Float, s: String, x: Float, row: Int, w: Float, drop: Float) =
        c.drawText(s, (x + w / 2) * u - body.measureText(s) / 2, (KY + row * KEY_PITCH + KEY / 2 + drop) * u, body)

    private fun drawHits(c: Canvas, u: Float, pal: Palette, t: Float) {
        c.save()
        c.clipRect(360 * u, CLIP * u, 960 * u, 560 * u)
        val dy = -scroll.value
        val none = hits.isEmpty() && query.isNotEmpty()
        title.textSize = 18 * u
        title.color = pal.text
        title.alpha = (t * 255).toInt()
        val head = when { none -> words.none; query.isEmpty() -> if (hits.isEmpty()) "" else words.recent; else -> words.results }
        c.drawText(head, HX * u, (HY - 16f + dy) * u, title)
        if (none) {
            body.textSize = 14 * u
            body.color = pal.muted
            body.alpha = (t * 255).toInt()
            c.drawText(words.noneSub, HX * u, (HY + 8f) * u, body)
        }
        for (i in hits.indices) if (!(inHits && i == hit)) hitCard(c, i, dy, t)
        if (inHits) hitCard(c, hit, dy, t)
        c.restore()
    }

    private fun hitCard(c: Canvas, i: Int, dy: Float, t: Float) {
        val y = HY + i / COLS * PITCH + dy
        if (y > 550f || y < CLIP - PITCH) { hits[i].box.setEmpty(); return }
        cards.draw(c, hits[i], HX + i % COLS * (CARD_W + 20f), y, t)
    }

    private companion object {
        val KEYS = (('a'..'z') + ('0'..'9')).map(Char::toString)
        const val MAX = 24
        const val KEY_COLS = 6
        const val ACTIONS = 6
        const val SYSTEM = 7
        const val KX = 64f
        const val KY = 136f
        const val KEY = 40f
        const val KEY_PITCH = 46f
        const val HX = 392f
        const val HY = 158f
        const val CLIP = 112f
        const val COLS = 3
        const val CARD_W = HomeView.CARD_W
        const val CARD_H = HomeView.CARD_H
        const val PITCH = HomeView.PITCH
    }
}
