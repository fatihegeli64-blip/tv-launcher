package tv.dalga.launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.util.DisplayMetrics
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Ekrana hazır bir kart. Köşe yuvarlama shader ile yapılır, ayrıca kırpma katmanı gerekmez. */
class Art(@JvmField val bitmap: Bitmap, bytesPerPixel: Int) {
    private val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val matrix = Matrix()
    private var fitW = 0f
    private var fitH = 0f
    val bytes = bitmap.width * bitmap.height * bytesPerPixel

    @JvmField val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = this@Art.shader }

    /** Yüklendikten sonraki yumuşak beliriş, 0..1. */
    @JvmField var shown = 0f

    @JvmField var used = 0L

    /** Görseli w x h alanını dolduracak şekilde ortalar. */
    fun fit(w: Float, h: Float) {
        if (w == fitW && h == fitH) return
        fitW = w
        fitH = h
        val s = max(w / bitmap.width, h / bitmap.height)
        matrix.setScale(s, s)
        matrix.postTranslate((w - bitmap.width * s) / 2f, (h - bitmap.height * s) / 2f)
        shader.setLocalMatrix(matrix)
    }
}

/** Uygulama ikon ve afişlerinden kart üretir. Yalnızca arka planda çağrılır. */
open class ArtRenderer(private val ctx: Context, private val font: Typeface) {
    private val pm = ctx.packageManager

    protected open fun icon(a: AppEntry): Drawable? = try {
        val cn = ComponentName(a.pkg, a.cls)
        val info = pm.getActivityInfo(cn, 0)
        val own = sharp(a.pkg, info.iconResource) ?: pm.getActivityIcon(cn)
        // Bazı TV uygulamaları ikon yerine de geniş afişini verir; kare kutuda paketin kendi ikonu daha iyi durur.
        if (isWide(own)) sharp(a.pkg, info.applicationInfo.icon)?.takeIf { !isWide(it) } ?: own else own
    } catch (e: Exception) {
        null
    }

    /** TV'ler düşük yoğunluk bildirir ve ikonun küçük kopyası gelir; kutuyu doldurunca bulanık durur. En büyüğünü iste. */
    private fun sharp(pkg: String, id: Int): Drawable? = try {
        if (id == 0) null else pm.getResourcesForApplication(pkg).getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null)
    } catch (e: Exception) {
        null
    }

    private fun isWide(d: Drawable) = d.intrinsicWidth > d.intrinsicHeight * 1.3f

    protected open fun banner(a: AppEntry): Drawable? = try {
        pm.getActivityBanner(ComponentName(a.pkg, a.cls)) ?: pm.getApplicationBanner(a.pkg)
    } catch (e: Exception) {
        null
    }

    /** Baskın rengi ve arka plan ışığı için küçük görseli çıkarır. Bozuk ikonlu uygulama varsayılan rengi alır. */
    fun analyze(a: Artwork) {
        val n = Artwork.THUMB
        try {
            when (a) {
                is AppEntry -> icon(a)?.let { analyze(a, it, n) }
                is WatchEntry -> poster(a, 48)?.let {
                    analyze(a, BitmapDrawable(ctx.resources, it), n)
                    it.recycle()
                }
            }
        } catch (e: Exception) {
            // Başka bir uygulamanın hatalı çizimi ana ekranı düşürmemeli.
        } catch (e: OutOfMemoryError) {
            // Dev boyutlu ikon.
        }
        if (a.thumb == null) a.thumb = IntArray(n * n) { a.color }
    }

    private fun analyze(a: Artwork, icon: Drawable, n: Int) {
        val probe = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        drawFull(icon, Canvas(probe), 48f, 48f)
        val px = IntArray(48 * 48)
        probe.getPixels(px, 0, 48, 0, 0, 48, 48)
        a.color = dominant(px)
        // Saydam kalan yerler uygulamanın rengiyle dolar.
        Canvas(probe).drawColor(a.color, PorterDuff.Mode.DST_OVER)
        probe.getPixels(px, 0, 48, 0, 0, 48, 48)
        a.thumb = boxDown(px, 48, n)
        probe.recycle()
    }

    /** Kare kutu: ikon kenardan kenara. */
    fun tile(a: AppEntry, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val s = size.toFloat()
        plate(c, a.color, s, s)
        val icon = icon(a)
        when {
            icon == null -> monogram(c, a.label, s, s)
            !drawEdgeToEdge(icon, c, s) -> centered(icon, c, s / 2, s / 2, s * 0.62f)
        }
        return b
    }

    /** İkonun kendi zemini varsa alanı onunla doldurur. Saydam zeminli logoda bir şey çizmez, false döner. */
    private fun drawEdgeToEdge(icon: Drawable, c: Canvas, size: Float): Boolean {
        if (icon is AdaptiveIconDrawable) {
            drawFull(icon, c, size, size)
            return true
        }
        val n = 96
        val probe = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        centered(icon, Canvas(probe), n / 2f, n / 2f, n.toFloat())
        val px = IntArray(n * n)
        probe.getPixels(px, 0, n, 0, 0, n, n)
        probe.recycle()
        val box = ownPlate(px, n) ?: return false
        if (box.width() > box.height() * 1.2f) {
            // Yalnızca geniş afişi olan uygulama: afiş enine sığar, üstü ve altı afişin kenar rengiyle sürer.
            val p = Paint()
            p.color = edge(px, n, box, box.top + 1)
            c.drawRect(0f, 0f, size, size / 2, p)
            p.color = edge(px, n, box, box.bottom - 2)
            c.drawRect(0f, size / 2, size, size, p)
            centered(icon, c, size / 2, size / 2, size)
            return true
        }
        // Alttaki büyük kopya, ikonun yuvarlak köşelerinden açıkta kalan yeri kendi kenar rengiyle kapatır.
        for (zoom in floatArrayOf(1.2f, 1.03f)) {
            val k = size * zoom / min(box.width(), box.height())
            c.save()
            c.clipRect(0f, 0f, size, size)
            c.translate(size / 2 - box.exactCenterX() * k, size / 2 - box.exactCenterY() * k)
            c.scale(k, k)
            centered(icon, c, n / 2f, n / 2f, n.toFloat())
            c.restore()
        }
        return true
    }

    /** İndirilmiş afişi en fazla gereken boyutta açar. */
    private fun poster(w: WatchEntry, minWidth: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(w.file.path, o)
        if (o.outWidth <= 0) return null
        o.inSampleSize = 1
        while (o.outWidth / (o.inSampleSize * 2) >= minWidth) o.inSampleSize *= 2
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(w.file.path, o)
    }

    /**
     * İçerik kartı: yatay afiş kenardan kenara; dikey afiş ya da afişsiz içerik başlığıyla birlikte. Büyük kartın
     * ([big]) yazısını ekran çizer; burada yalnızca yazının okunacağı koyu geçiş hazırlanır.
     */
    fun content(a: WatchEntry, w: Int, h: Int, big: Boolean): Bitmap {
        // Afişte saydamlık yok; 16 bit renk bellekte yarı yer tutar.
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565)
        val c = Canvas(b)
        val fw = w.toFloat()
        val fh = h.toFloat()
        plate(c, a.color, fw, fh)
        val p = poster(a, w)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        if (p != null && p.width > p.height * 1.2f) {
            val s = max(fw / p.width, fh / p.height)
            c.drawBitmap(p, Matrix().apply { setScale(s, s); postTranslate((fw - p.width * s) / 2, (fh - p.height * s) / 2) }, paint)
        } else if (big) {
            if (p != null) {
                val s = fh / p.height
                c.drawBitmap(p, Matrix().apply { setScale(s, s); postTranslate(fw - p.width * s, 0f) }, paint)
            }
        } else {
            var x = fw * 0.07f
            if (p != null) {
                val s = fh / p.height
                c.drawBitmap(p, Matrix().apply { setScale(s, s) }, paint)
                x += p.width * s
            }
            label(c, a.title, x, fh / 2, fw * 0.95f, fh * 0.14f, inkOn(a.color))
        }
        p?.recycle()
        if (big) {
            paint.shader = LinearGradient(0f, fh * 0.42f, 0f, fh, 0, 0xD9000000.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, fh * 0.42f, fw, fh, paint)
        }
        return b
    }

    fun card(a: Artwork, w: Int, h: Int): Bitmap = when (a) {
        is WatchEntry -> content(a, w, h, false)
        else -> card(a as AppEntry, w, h)
    }

    /** 16:9 kart: uygulamanın TV afişi varsa o, yoksa renk zemini üstünde ikon ve ad. */
    private fun card(a: AppEntry, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val fw = w.toFloat()
        val fh = h.toFloat()
        plate(c, a.color, fw, fh)
        val banner = banner(a)
        if (banner != null) {
            val iw = banner.intrinsicWidth.takeIf { it > 0 } ?: 16
            val ih = banner.intrinsicHeight.takeIf { it > 0 } ?: 9
            val s = max(fw / iw, fh / ih)
            val bw = iw * s
            val bh = ih * s
            banner.setBounds(((fw - bw) / 2).roundToInt(), ((fh - bh) / 2).roundToInt(), ((fw + bw) / 2).roundToInt(), ((fh + bh) / 2).roundToInt())
            banner.draw(c)
            return b
        }
        val size = fh * 0.46f
        val left = fw * 0.09f
        icon(a)?.let { icon ->
            c.save()
            c.translate(left, (fh - size) / 2)
            c.clipPath(Path().apply { addRoundRect(0f, 0f, size, size, size * .24f, size * .24f, Path.Direction.CW) })
            val full = drawEdgeToEdge(icon, c, size)
            c.restore()
            if (!full) centered(icon, c, left + size / 2, fh / 2, size)
        }
        label(c, a.label, left + size + fw * 0.06f, fh / 2, fw * 0.95f, fh * 0.15f, inkOn(a.color))
        return b
    }

    private fun label(c: Canvas, text: String, x: Float, cy: Float, right: Float, size: Float, ink: Int) {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = font; textSize = size; color = ink }
        val room = right - x
        val words = text.split(' ')
        var first = text
        var second = ""
        if (p.measureText(text) > room && words.size > 1) {
            var n = words.size - 1
            while (n > 1 && p.measureText(words.take(n).joinToString(" ")) > room) n--
            first = words.take(n).joinToString(" ")
            second = words.drop(n).joinToString(" ")
        }
        val line = size * 1.16f
        val base = cy + size * 0.35f - if (second.isEmpty()) 0f else line / 2
        c.drawText(TextUtils.ellipsize(first, p, room, TextUtils.TruncateAt.END).toString(), x, base, p)
        if (second.isNotEmpty()) c.drawText(TextUtils.ellipsize(second, p, room, TextUtils.TruncateAt.END).toString(), x, base + line, p)
    }

    private fun monogram(c: Canvas, label: String, w: Float, h: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font; textSize = h * 0.5f; textAlign = Paint.Align.CENTER; color = 0xE6FFFFFF.toInt()
        }
        c.drawText(label.take(1).uppercase(), w / 2, h / 2 + p.textSize * 0.35f, p)
    }

    private fun plate(c: Canvas, color: Int, w: Float, h: Float) {
        val p = Paint(Paint.DITHER_FLAG)
        p.shader = LinearGradient(0f, 0f, w * 0.7f, h, mix(color, Color.WHITE, 0.10f), mix(color, Color.BLACK, 0.34f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
    }

    private fun centered(d: Drawable, c: Canvas, cx: Float, cy: Float, size: Float) {
        val iw = d.intrinsicWidth.takeIf { it > 0 } ?: 1
        val ih = d.intrinsicHeight.takeIf { it > 0 } ?: 1
        val s = size / max(iw, ih)
        d.setBounds((cx - iw * s / 2).roundToInt(), (cy - ih * s / 2).roundToInt(), (cx + iw * s / 2).roundToInt(), (cy + ih * s / 2).roundToInt())
        d.draw(c)
    }

    /** Uyarlanabilir ikonun maskesiz katmanlarını alanın tamamına yayar; eski tip ikonu olduğu gibi çizer. */
    private fun drawFull(d: Drawable, c: Canvas, w: Float, h: Float) {
        if (d is AdaptiveIconDrawable) {
            val px = (w * 0.25f).roundToInt()
            val py = (h * 0.25f).roundToInt()
            for (layer in arrayOf(d.background, d.foreground)) {
                layer ?: continue
                layer.setBounds(-px, -py, w.roundToInt() + px, h.roundToInt() + py)
                layer.draw(c)
            }
        } else {
            d.setBounds(0, 0, w.roundToInt(), h.roundToInt())
            d.draw(c)
        }
    }

    companion object {
        /** Afişin [y] satırının ortalama rengi. */
        private fun edge(px: IntArray, n: Int, box: Rect, y: Int): Int {
            val row = IntArray(box.width() / 2) { px[y * n + box.left + box.width() / 4 + it] }
            return Color.rgb(row.sumOf { Color.red(it) } / row.size, row.sumOf { Color.green(it) } / row.size, row.sumOf { Color.blue(it) } / row.size)
        }

        /** n x n ikonda, kenarları dolu bir dikdörtgen varsa (köşeleri yuvarlak olabilir) sınırları; daire ve serbest biçimde null. */
        fun ownPlate(px: IntArray, n: Int): Rect? {
            fun solid(x: Int, y: Int) = px[y * n + x] ushr 24 >= 200
            val r = Rect(n, n, 0, 0)
            var count = 0
            for (y in 0 until n) for (x in 0 until n) if (solid(x, y)) {
                count++
                r.left = min(r.left, x); r.right = max(r.right, x + 1)
                r.top = min(r.top, y); r.bottom = max(r.bottom, y + 1)
            }
            val w = r.width()
            val h = r.height()
            if (min(w, h) < n / 2 || h > w * 1.2f || count < w * h * 0.86f) return null
            for (i in w / 4..w * 3 / 4) if (!solid(r.left + i, r.top + 2) || !solid(r.left + i, r.bottom - 3)) return null
            for (i in h / 4..h * 3 / 4) if (!solid(r.left + 2, r.top + i) || !solid(r.right - 3, r.top + i)) return null
            return r
        }

        fun mix(a: Int, b: Int, t: Float): Int {
            val r = Color.red(a) + (Color.red(b) - Color.red(a)) * t
            val g = Color.green(a) + (Color.green(b) - Color.green(a)) * t
            val l = Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t
            return Color.rgb(r.roundToInt(), g.roundToInt(), l.roundToInt())
        }

        /** Verilen zeminde okunacak yazı rengi. */
        fun inkOn(color: Int): Int = if (Color.luminance(color) > 0.42f) 0xFF14191B.toInt() else 0xFFF8F6F0.toInt()

        /** 12 tonluk doygunluk ağırlıklı histogram; renksiz ikonlarda ortalama parlaklık. */
        fun dominant(px: IntArray): Int {
            val weight = FloatArray(12)
            val sum = Array(12) { FloatArray(3) }
            val hsv = FloatArray(3)
            var gray = 0f
            var seen = 0
            for (p in px) {
                if (Color.alpha(p) < 128) continue
                seen++
                Color.colorToHSV(p, hsv)
                gray += hsv[2]
                val w = hsv[1] * hsv[1] * hsv[2]
                if (w < 0.04f) continue
                val bin = (hsv[0] / 30f).toInt().coerceIn(0, 11)
                weight[bin] += w
                sum[bin][0] += Color.red(p) * w
                sum[bin][1] += Color.green(p) * w
                sum[bin][2] += Color.blue(p) * w
            }
            if (seen == 0) return 0xFF3B4A50.toInt()
            val best = weight.indices.maxBy { weight[it] }
            if (weight[best] < seen * 0.03f) {
                val v = (gray / seen * 255).roundToInt().coerceIn(38, 214)
                return Color.rgb(v, v, v)
            }
            val w = weight[best]
            return Color.rgb((sum[best][0] / w).roundToInt(), (sum[best][1] / w).roundToInt(), (sum[best][2] / w).roundToInt())
        }

        fun boxDown(px: IntArray, from: Int, to: Int): IntArray {
            val k = from / to
            return IntArray(to * to) { i ->
                var r = 0; var g = 0; var b = 0
                for (y in 0 until k) for (x in 0 until k) {
                    val p = px[(i / to * k + y) * from + i % to * k + x]
                    r += Color.red(p); g += Color.green(p); b += Color.blue(p)
                }
                val n = k * k
                Color.rgb(r / n, g / n, b / n)
            }
        }
    }
}

/**
 * Kartların bellek ve disk önbelleği. Bir uygulamanın ikonunu paketinden okumak eMMC'de onlarca milisaniye
 * sürer; hazır kartı diskten açmak birkaç milisaniyedir.
 */
class ArtStore(
    ctx: Context,
    private val renderer: ArtRenderer,
    /** GPU belleğinde tek kopya tutar. Yalnızca donanım hızlandırmalı tuvalde çizilebilir. */
    private val hardware: Boolean = true,
) {
    /** TILE: uygulamanın kare kutusu, içeriğin üst bölümdeki büyük kartı. CARD: 16:9 küçük kart. */
    enum class Kind { TILE, CARD }

    private val dir = File(ctx.cacheDir, DIR).apply { mkdirs() }
    private val loaded = ArrayList<Artwork>()
    private var tick = 0L

    init {
        // Kart çizimi değiştiğinde klasör adı da değişir; öncekiler bir daha okunmaz.
        val old = File(ctx.cacheDir, "art")
        Work.io.execute { old.deleteRecursively() }
    }

    private var tileSize = 0
    private var cardW = 0
    private var cardH = 0
    private var bigW = 0
    private var bigH = 0
    var onReady: () -> Unit = {}
    var memoryBytes = 0
        private set

    /** Kart boyutları ekran çözünürlüğüne göre verilir; ekrandan büyük doku tutulmaz. */
    fun configure(tile: Int, width: Int, h: Int, bigWidth: Int, bigHeight: Int) {
        // 16 bit görselin satırı 4 bayta tamamlanmazsa bazı GPU sürücüleri satırları kaydırıp kartı eğik çizer.
        val w = width + (width and 1)
        if (tile == tileSize && w == cardW && h == cardH) return
        bigW = bigWidth + (bigWidth and 1)
        bigH = bigHeight
        tileSize = tile
        cardW = w
        cardH = h
        trim(0)
    }

    /**
     * Hazırsa kartı döndürür; değilse arka planda hazırlatıp null döndürür. Her karede çağrılır,
     * hazır kart için bellek ayırmaz.
     */
    fun get(a: Artwork, kind: Kind): Art? {
        val art = if (kind == Kind.TILE) a.tile else a.card
        if (art != null) {
            art.used = ++tick
            return art
        }
        val bit = 1 shl kind.ordinal
        // Renk çıkarılmadan üretilen kart yanlış zeminle diske yazılırdı.
        if (tileSize == 0 || a.thumb == null || a.pending and bit != 0) return null
        a.pending = a.pending or bit
        val size = tileSize
        Work.art.execute {
            val bitmap = try { load(a, kind) } catch (e: Exception) { null } catch (e: OutOfMemoryError) { null }
            Work.main.post {
                // Kart üretilemediyse bit açık kalır; her karede yeniden denenmez.
                if (bitmap == null) return@post
                a.pending = a.pending and bit.inv()
                if (size == tileSize) {
                    put(a, kind, Art(bitmap, if (a is WatchEntry) 2 else 4))
                    onReady()
                }
            }
        }
        return null
    }

    private fun put(a: Artwork, kind: Kind, art: Art) {
        art.used = ++tick
        if (kind == Kind.TILE) a.tile = art else a.card = art
        if (a !in loaded) loaded.add(a)
        memoryBytes += art.bytes
        trim(MAX_BYTES)
    }

    /** En uzun süredir çizilmeyen kartları, toplam [max] bayta inene kadar bırakır. */
    fun trim(max: Int) {
        while (memoryBytes > max) {
            var victim: Artwork? = null
            var tile = false
            var oldest = Long.MAX_VALUE
            for (a in loaded) {
                a.tile?.let { if (it.used < oldest) { oldest = it.used; victim = a; tile = true } }
                a.card?.let { if (it.used < oldest) { oldest = it.used; victim = a; tile = false } }
            }
            val v = victim ?: break
            drop(v, tile)
        }
    }

    private fun drop(a: Artwork, tile: Boolean) {
        memoryBytes -= (if (tile) a.tile else a.card)?.bytes ?: 0
        if (tile) a.tile = null else a.card = null
        if (a.tile == null && a.card == null) loaded.remove(a)
    }

    /** Kart yeniden üretilsin; eksik hazırlanmış olabilir. */
    fun forget(a: Artwork) {
        drop(a, true)
        drop(a, false)
    }

    /** Artık gösterilmeyenlerin kartlarını bellekten bırakır. */
    fun retain(shown: Collection<Artwork>) {
        val alive = shown.toHashSet()
        for (a in loaded.filter { it !in alive }) forget(a)
    }

    private fun load(a: Artwork, kind: Kind): Bitmap? {
        val size = if (kind == Kind.CARD) "c$cardW" else if (a is WatchEntry) "b$bigW" else "t$tileSize"
        val file = File(dir, "${a.artKey}-$size")
        val options = BitmapFactory.Options()
        if (a is WatchEntry) options.inPreferredConfig = Bitmap.Config.RGB_565
        val soft = BitmapFactory.decodeFile(file.path, options) ?: run {
            val b = when {
                kind == Kind.CARD -> renderer.card(a, cardW, cardH)
                a is WatchEntry -> renderer.content(a, bigW, bigH, true)
                else -> renderer.tile(a as AppEntry, tileSize)
            }
            // Afişi henüz inmemiş kart geçicidir, diske yazılmaz.
            if (a !is WatchEntry || a.file.exists()) store(b, file)
            b
        }
        if (!hardware) return soft
        val hard = soft.copy(Bitmap.Config.HARDWARE, false) ?: return soft
        soft.recycle()
        return hard
    }

    private fun store(b: Bitmap, file: File) {
        try {
            val tmp = File(dir, file.name + ".tmp")
            @Suppress("DEPRECATION")
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            tmp.outputStream().use { b.compress(format, 92, it) }
            tmp.renameTo(file)
        } catch (e: java.io.IOException) {
            // Yer yoksa bir sonraki açılışta yeniden çizilir.
        }
    }

    /** Artık olmayan uygulamaların ([content] ise içeriklerin) dosyalarını siler. Arka planda çağrılır. */
    fun prune(alive: List<Artwork>, content: Boolean) {
        val keys = alive.mapTo(HashSet()) { it.artKey }
        dir.listFiles()?.forEach { f ->
            if (f.name.startsWith(WatchEntry.PREFIX) == content && f.name.substringBeforeLast('-') !in keys) f.delete()
        }
    }

    companion object {
        const val DIR = "art2"
        private const val MAX_BYTES = 10 * 1024 * 1024
    }
}
