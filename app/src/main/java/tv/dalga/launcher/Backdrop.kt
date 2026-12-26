package tv.dalga.launcher

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.PI
import kotlin.math.sin

/**
 * Arka planı üretir: temanın renginde bir gökyüzü, sağ üstte odaktaki uygulamanın kendi ikonundan gelen yumuşak
 * bir ışık ve önünde üst üste binen dalgalar.
 *
 * Bulanıklık, ışıma ve katmanların hepsi [W]x[H] boyutundaki tek görsele işlenir. Büyütülünce bulanıklık
 * bedavaya gelir; GPU her karede yalnızca bir doku çizer. Gerçek zamanlı blur bu sınıf GPU'larda kareyi kaçırtır.
 */
object BackdropPainter {
    const val W = 384
    const val H = 216
    private const val LAYERS = 4

    // Işığın merkezi ve yarıçapları, ekran oranı olarak.
    private const val GX = 0.82f
    private const val GY = 0.24f
    private const val GRX = 0.58f
    private const val GRY = 0.82f

    /** Işığın en yüksek parlaklığı. Beyaz ikonlu uygulamalarda başlık ve saatin okunmasını sağlar. */
    private const val MAX_LIGHT = 178f

    fun paint(p: Palette, icon: IntArray?, seed: Int): Bitmap {
        val thumb = icon?.let(::soften)
        val out = IntArray(W * H)
        val n = Artwork.THUMB
        val light = thumb?.let(::average)
        // Görselin ikinci rengi, solda ufkun üstünde sönük bir karşı ışık olur.
        val counter = if (thumb != null && light != null) farthest(thumb, light) else p.wave
        val qr = Color.red(counter).toFloat(); val qg = Color.green(counter).toFloat(); val qb = Color.blue(counter).toFloat()
        val crest = light?.let { lift(it) }

        val height = Array(LAYERS) { k ->
            val phase = ((seed ushr (k * 5)) and 31) / 31f * 2f * PI.toFloat()
            val base = 0.56f + k * 0.115f
            val amp = 0.060f - k * 0.008f
            val freq = 0.75f + k * 0.22f
            FloatArray(W) { x ->
                val t = x / W.toFloat() * 2f * PI.toFloat()
                base + amp * sin(t * freq + phase) + amp * 0.35f * sin(t * freq * 2.1f + phase * 1.7f)
            }
        }
        val layer = Array(LAYERS) { k ->
            var c = ArtRenderer.mix(p.wave, p.low, 0.18f + k * 0.24f)
            if (light != null) c = ArtRenderer.mix(c, light, 0.16f - k * 0.035f)
            floatArrayOf(Color.red(c).toFloat(), Color.green(c).toFloat(), Color.blue(c).toFloat())
        }

        val hr = Color.red(p.high).toFloat(); val hg = Color.green(p.high).toFloat(); val hb = Color.blue(p.high).toFloat()
        val lr = Color.red(p.low).toFloat(); val lg = Color.green(p.low).toFloat(); val lb = Color.blue(p.low).toFloat()
        val cr = crest?.let { Color.red(it).toFloat() } ?: 200f
        val cg = crest?.let { Color.green(it).toFloat() } ?: 220f
        val cb = crest?.let { Color.blue(it).toFloat() } ?: 224f

        var i = 0
        for (y in 0 until H) {
            val v = y / (H - 1f)
            for (x in 0 until W) {
                val u = x / (W - 1f)
                // Üstte hafif koyu, ufka doğru açılan gökyüzü.
                val sky = 0.45f + 0.55f * smooth(v / 0.6f)
                var r = lr + (hr - lr) * sky
                var g = lg + (hg - lg) * sky
                var b = lb + (hb - lb) * sky

                if (thumb != null) {
                    val dx = (u - GX) / GRX
                    val dy = (v - GY) / GRY
                    val d2 = dx * dx + dy * dy
                    if (d2 < 1f) {
                        val m = (1f - d2) * (1f - d2) * 0.62f
                        // İkonun bulanık hali: küçük görselden çift doğrusal örnek.
                        val sx = ((dx * 0.62f + 0.5f) * n - 0.5f).coerceIn(0f, n - 1.001f)
                        val sy = ((dy * 0.62f + 0.5f) * n - 0.5f).coerceIn(0f, n - 1.001f)
                        val ix = sx.toInt(); val iy = sy.toInt()
                        val fx = sx - ix; val fy = sy - iy
                        val a00 = thumb[iy * n + ix]; val a10 = thumb[iy * n + ix + 1]
                        val a01 = thumb[(iy + 1) * n + ix]; val a11 = thumb[(iy + 1) * n + ix + 1]
                        r += (bi(a00 shr 16, a10 shr 16, a01 shr 16, a11 shr 16, fx, fy) - r) * m
                        g += (bi(a00 shr 8, a10 shr 8, a01 shr 8, a11 shr 8, fx, fy) - g) * m
                        b += (bi(a00, a10, a01, a11, fx, fy) - b) * m
                    }
                }

                val ex = (u - 0.10f) / 0.42f
                val ey = (v - 0.62f) / 0.34f
                val e2 = ex * ex + ey * ey
                if (e2 < 1f) {
                    val m = (1f - e2) * (1f - e2) * 0.26f
                    r += (qr - r) * m; g += (qg - g) * m; b += (qb - b) * m
                }

                for (k in 0 until LAYERS) {
                    val depth = v - height[k][x]
                    if (depth <= -0.006f) continue
                    val cover = ((depth + 0.006f) / 0.012f).coerceIn(0f, 1f)
                    val c = layer[k]
                    // Tepede parlayan, derine indikçe koyulaşan dalga. Işık sağdan geldiği için parlama sağda güçlü.
                    val sink = (depth * 3.2f).coerceIn(0f, 0.75f)
                    var wr = c[0] + (lr - c[0]) * sink
                    var wg = c[1] + (lg - c[1]) * sink
                    var wb = c[2] + (lb - c[2]) * sink
                    if (depth < 0.07f) {
                        val e = 1f - depth.coerceAtLeast(0f) / 0.07f
                        val s = e * e * e * (0.07f + 0.24f * u * u) * (1f - k * 0.2f)
                        wr += (cr - wr) * s; wg += (cg - wg) * s; wb += (cb - wb) * s
                    }
                    r += (wr - r) * cover; g += (wg - g) * cover; b += (wb - b) * cover
                }

                // Koyu geçişlerde 8 bit şeritlenmeyi kıran çok hafif gürültü.
                val noise = hash(x, y)
                out[i++] = (255 shl 24) or (clamp(r + noise) shl 16) or (clamp(g + noise) shl 8) or clamp(b + noise)
            }
        }
        return Bitmap.createBitmap(out, W, H, Bitmap.Config.ARGB_8888)
    }

    private fun bi(a: Int, b: Int, c: Int, d: Int, fx: Float, fy: Float): Float {
        val t = (a and 255) + ((b and 255) - (a and 255)) * fx
        val w = (c and 255) + ((d and 255) - (c and 255)) * fx
        return t + (w - t) * fy
    }

    private fun smooth(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    fun hash(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h ushr 16) and 0xFF) / 255f
    }

    private fun clamp(v: Float) = if (v <= 0f) 0 else if (v >= 255f) 255 else v.toInt()

    /** Küçük görseli iyice bulanıklaştırır; ikonun şekli kaybolur, renklerinin yeri kalır. */
    private fun soften(t: IntArray): IntArray {
        val n = Artwork.THUMB
        var a = t
        repeat(4) {
            a = IntArray(n * n) { i ->
                var r = 0; var g = 0; var b = 0; var w = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val p = a[(i / n + dy).coerceIn(0, n - 1) * n + (i % n + dx).coerceIn(0, n - 1)]
                    val k = (2 - dx * dx) * (2 - dy * dy)
                    r += Color.red(p) * k; g += Color.green(p) * k; b += Color.blue(p) * k; w += k
                }
                Color.rgb(r / w, g / w, b / w)
            }
        }
        for (i in a.indices) {
            val p = a[i]
            val l = Color.red(p) * 0.3f + Color.green(p) * 0.59f + Color.blue(p) * 0.11f
            if (l > MAX_LIGHT) a[i] = ArtRenderer.mix(p, Color.BLACK, 1f - MAX_LIGHT / l)
        }
        return a
    }

    private fun average(t: IntArray): Int {
        var r = 0; var g = 0; var b = 0
        for (p in t) { r += Color.red(p); g += Color.green(p); b += Color.blue(p) }
        return Color.rgb(r / t.size, g / t.size, b / t.size)
    }

    /** Ortalamadan en uzak renk. */
    private fun farthest(t: IntArray, from: Int): Int {
        fun d(c: Int): Int {
            val r = Color.red(c) - Color.red(from); val g = Color.green(c) - Color.green(from); val b = Color.blue(c) - Color.blue(from)
            return r * r + g * g + b * b
        }
        return t.maxBy(::d)
    }

    private fun lift(c: Int) = ArtRenderer.mix(c, Color.WHITE, 0.45f)
}

/**
 * Ekrandaki arka plan ve ona doğru geçiş. Dalgalarda son birkaç uygulamanınki bellekte kalır (her biri 324 KB);
 * fotoğrafta (3,5 MB) yalnızca ekrandaki.
 */
class Backdrop(private val res: Resources, private val hardware: Boolean) {
    /** [soft] fotoğrafın bulanık hali; dalgalar ve düz renk zaten yumuşak olduğu için onlarda null. */
    private class Entry(val key: String, val bitmap: Bitmap, val soft: Bitmap?)

    private val recent = ArrayList<Entry>()
    private var wanted = ""
    private var soft: Bitmap? = null
    var wallpaper = Wallpaper.waves
    var current: Bitmap? = null
        private set
    var previous: Bitmap? = null
        private set

    /** [previous] (ilk açılışta düz zemin) üstünde [current] görünürlüğü. */
    val mix = Spring(1f, 7f, 0.004f)
    var onReady: () -> Unit = {}

    private var glassOf: Bitmap? = null
    private val glassPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glassMatrix = Matrix()

    /**
     * Buzlu cam: dalgalar zaten bulanık olduğu için bir yüzeyi onlarla, fotoğrafta da bulanık haliyle doldurmak
     * gerçek blur ile aynı sonucu verir. [at] görselin ekrandaki yeri, [dx] ve [dy] tuvalin o anki kayması.
     */
    fun glass(at: RectF, dx: Float, dy: Float): Paint? {
        val b = soft ?: current ?: return null
        if (glassOf !== b) {
            glassOf = b
            glassPaint.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        glassMatrix.setScale(at.width() / b.width, at.height() / b.height)
        glassMatrix.postTranslate(at.left - dx, at.top - dy)
        glassPaint.shader.setLocalMatrix(glassMatrix)
        glassPaint.alpha = 255
        return glassPaint
    }

    fun show(p: Palette, a: Artwork?) {
        val wall = wallpaper
        val thumb = if (wall === Wallpaper.waves) a?.thumb else null
        val key = when {
            wall !== Wallpaper.waves -> wall.id
            thumb == null -> p.id
            else -> "${p.id}/${a!!.artKey}"
        }
        if (key == wanted) return
        wanted = key
        val hit = recent.firstOrNull { it.key == key }
        if (hit != null) {
            recent.remove(hit)
            recent.add(hit)
            swap(hit)
            return
        }
        val seed = a?.artKey?.hashCode() ?: 0x2A51
        Work.art.execute {
            val photo = if (wall.photo != 0) Wallpaper.decode(res, wall.photo) else null
            val raw = photo ?: if (wall === Wallpaper.waves || wall.photo != 0) BackdropPainter.paint(p, thumb, seed) else Wallpaper.flat(wall)
            val blurred = photo?.let(Wallpaper::blur)
            val b = if (hardware) raw.copy(Bitmap.Config.HARDWARE, false) ?: raw else raw
            // Kopyalandıktan sonra ana bellekteki hali çöp toplayıcı beklenmeden bırakılır.
            if (b !== raw) raw.recycle()
            val e = Entry(key, b, blurred)
            Work.main.post {
                if (wall === Wallpaper.waves) {
                    recent.add(e)
                    if (recent.size > 4) recent.removeAt(0)
                }
                if (key == wanted) {
                    if (wall !== Wallpaper.waves) recent.clear()
                    swap(e)
                }
            }
        }
    }

    private fun swap(e: Entry) {
        previous = current
        current = e.bitmap
        soft = e.soft
        mix.snap(0f)
        mix.target = 1f
        onReady()
    }

    /** Geçiş bitince eski görsel hemen bırakılır; iki tam ekran katmanı yalnızca geçişte çizilir. */
    fun step(dt: Float, animate: Boolean): Boolean {
        if (!animate) mix.snap(1f)
        val moving = mix.step(dt)
        if (!moving) previous = null
        return moving
    }

    fun trim() = recent.clear()
}
