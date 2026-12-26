package tv.dalga.launcher

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color

/**
 * Arka plan seçeneği: odaktaki uygulamanın rengini alan dalgalar, bir fotoğraf ya da düz renk.
 *
 * Fotoğraflar 1280x720 ve yazıların durduğu yerler dosyanın içinde koyulaştırılmış halde gelir; çizerken üstlerine
 * ayrıca perde çekilmez.
 */
class Wallpaper(
    val id: String,
    val nameRes: Int,
    val photo: Int = 0,
    /** Fotoğrafı çeken. Lisans gereği seçim ekranında gösterilir. */
    val by: String? = null,
    /** Düz renkte ekranın üstü ve altı. Fotoğrafta, küçük resim yüklenene kadar görünen renk. */
    val top: Int = 0,
    val bottom: Int = top,
) {
    companion object {
        val waves = Wallpaper("waves", R.string.wall_waves)

        val all = listOf(
            waves,
            photo("milkyway", R.string.wall_milkyway, R.drawable.photo_milkyway, "Kristopher Roller", 0xFF3B2F4A),
            photo("ridge", R.string.wall_ridge, R.drawable.photo_ridge, "Štefan Štefančík", 0xFF3A2C2C),
            photo("beach", R.string.wall_beach, R.drawable.photo_beach, "Nattu Adnan", 0xFF1B5670),
            photo("valley", R.string.wall_valley, R.drawable.photo_valley, "Tommy Lisbin", 0xFF383A44),
            photo("highland", R.string.wall_highland, R.drawable.photo_highland, "Andrew Ridley", 0xFF20281A),
            photo("mist", R.string.wall_mist, R.drawable.photo_mist, "Matteo Botto", 0xFF33383B),
            photo("tree", R.string.wall_tree, R.drawable.photo_tree, "Johann Siemens", 0xFF3A4638),
            photo("earth", R.string.wall_earth, R.drawable.photo_earth, "NASA", 0xFF0C1524),
            photo("rain", R.string.wall_rain, R.drawable.photo_rain, "Gabriele Diwald", 0xFF1D3533),
            photo("bokeh", R.string.wall_bokeh, R.drawable.photo_bokeh, "Sebastian Muller", 0xFF3B2A3C),
            plain("navy", R.string.wall_navy, 0xFF14294A, 0xFF070F1E),
            plain("teal", R.string.wall_teal, 0xFF0B2F33, 0xFF051618),
            plain("plum", R.string.wall_plum, 0xFF2F1B42, 0xFF110A1A),
            plain("wine", R.string.wall_wine, 0xFF40151F, 0xFF18070B),
            plain("coal", R.string.wall_coal, 0xFF24272B, 0xFF0F1113),
            plain("black", R.string.wall_black, 0xFF000000, 0xFF000000),
        )

        fun byId(id: String?) = all.firstOrNull { it.id == id } ?: waves

        private fun photo(id: String, name: Int, res: Int, by: String, tone: Long) = Wallpaper(id, name, res, by, tone.toInt())
        private fun plain(id: String, name: Int, top: Long, bottom: Long) = Wallpaper(id, name, top = top.toInt(), bottom = bottom.toInt())

        /** Seçim satırındaki ilk önizleme: üstten alta renk geçişi. */
        fun tone(top: Int, bottom: Int): Bitmap =
            Bitmap.createBitmap(IntArray(16) { ArtRenderer.mix(top, bottom, it / 15f) }, 1, 16, Bitmap.Config.ARGB_8888)

        /** [shrink] ikinin katı olarak küçültme. Çözülemezse null. */
        fun decode(res: Resources, photo: Int, shrink: Int = 1): Bitmap? = try {
            BitmapFactory.decodeResource(res, photo, BitmapFactory.Options().apply {
                inScaled = false
                inSampleSize = shrink
            })
        } catch (e: OutOfMemoryError) {
            null
        }

        /**
         * Panellerin buzlu camı için fotoğrafın bulanık hali. Yarıya indire indire küçültmek her noktayı hesaba
         * katar; ekrana büyütülünce yalnızca renklerin yeri kalır.
         */
        fun blur(b: Bitmap): Bitmap {
            var a = b
            while (a.width > 40) {
                val half = Bitmap.createScaledBitmap(a, a.width / 2, a.height / 2, true)
                if (a !== b) a.recycle()
                a = half
            }
            return a
        }

        /** Yukarıdan aşağı koyulaşan düz renk. Hafif gürültü, koyu geçişte şerit oluşmasını önler. */
        fun flat(w: Wallpaper): Bitmap {
            val wide = BackdropPainter.W
            val high = BackdropPainter.H
            val out = IntArray(wide * high)
            for (y in 0 until high) {
                val v = y / (high - 1f)
                val r = Color.red(w.top) + (Color.red(w.bottom) - Color.red(w.top)) * v
                val g = Color.green(w.top) + (Color.green(w.bottom) - Color.green(w.top)) * v
                val b = Color.blue(w.top) + (Color.blue(w.bottom) - Color.blue(w.top)) * v
                for (x in 0 until wide) {
                    val n = if (w.top == w.bottom) 0f else BackdropPainter.hash(x, y)
                    out[y * wide + x] = Color.rgb((r + n).toInt(), (g + n).toInt(), (b + n).toInt())
                }
            }
            return Bitmap.createBitmap(out, wide, high, Bitmap.Config.ARGB_8888)
        }
    }
}
