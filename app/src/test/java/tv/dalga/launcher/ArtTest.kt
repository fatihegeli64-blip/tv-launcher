package tv.dalga.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33])
class ArtTest {
    private val ctx = RuntimeEnvironment.getApplication()
    private val shots = Bitmap.createBitmap(168 * 7, 168, Bitmap.Config.ARGB_8888)
    private var at = 0

    /** 96 piksellik eski tip ikon çizer, kare kutusunu üretir. */
    private fun tile(color: Int, width: Int = 96, draw: (Canvas, Paint) -> Unit): Bitmap {
        val icon = Bitmap.createBitmap(width, 96, Bitmap.Config.ARGB_8888)
        draw(Canvas(icon), Paint(Paint.ANTI_ALIAS_FLAG))
        val r = object : ArtRenderer(ctx, Typeface.DEFAULT) {
            override fun icon(a: AppEntry): Drawable = BitmapDrawable(ctx.resources, icon)
        }
        val b = r.tile(AppEntry("p", "p.M", "P", 1, true, false).apply { this.color = color }, 168)
        Canvas(shots).drawBitmap(b, 168f * at++, 0f, null)
        return b
    }

    private fun Bitmap.edges() = listOf(getPixel(1, 1), getPixel(166, 1), getPixel(84, 1), getPixel(1, 84), getPixel(166, 84), getPixel(84, 166), getPixel(1, 166))
    private fun word(c: Canvas, p: Paint, s: String, color: Int) { p.color = color; p.textSize = 18f; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true; c.drawText(s, 48f, 54f, p) }

    @Test fun `kendi zemini olan ikon kutuyu doldurur, saydam logo renkli zeminde kalir`() {
        val red = 0xFFE50914.toInt()
        val square = tile(red) { c, p -> c.drawColor(Color.WHITE); word(c, p, "NETFLIX", red) }
        assertEquals(setOf(Color.WHITE), square.edges().toSet())

        // Kenarında boşluk olan yuvarlak köşeli ikon.
        val rounded = tile(Color.GRAY) { c, p -> p.color = Color.WHITE; c.drawRoundRect(6f, 6f, 90f, 90f, 18f, 18f, p); word(c, p, "YouTube", Color.BLACK) }
        assertEquals(setOf(Color.WHITE), rounded.edges().toSet())

        val dark = tile(Color.GREEN) { c, p -> c.drawColor(0xFF0B1520.toInt()); p.color = Color.GREEN; c.drawCircle(48f, 48f, 18f, p) }
        assertEquals(setOf(0xFF0B1520.toInt()), dark.edges().toSet())

        // İki renkli: üst köşeler beyaz, alt köşeler mor.
        val purple = 0xFF4B2BC8.toInt()
        val two = tile(purple) { c, p ->
            p.color = purple; c.drawRoundRect(4f, 4f, 92f, 92f, 20f, 20f, p)
            p.color = Color.WHITE; c.save(); c.clipRect(0, 0, 96, 50); c.drawRoundRect(4f, 4f, 92f, 92f, 20f, 20f, p); c.restore()
        }
        assertEquals(Color.WHITE, two.getPixel(1, 1)); assertEquals(Color.WHITE, two.getPixel(166, 1))
        assertEquals(purple, two.getPixel(1, 166)); assertEquals(purple, two.getPixel(166, 166))

        val wide = tile(Color.RED, 192) { c, p -> c.drawColor(purple); p.color = Color.WHITE; c.drawCircle(96f, 48f, 20f, p) }
        assertEquals(setOf(purple), wide.edges().toSet())

        val circle = tile(Color.RED) { c, p -> p.color = Color.WHITE; c.drawCircle(48f, 48f, 46f, p) }
        val cone = tile(Color.RED) { c, p -> word(c, p, "VLC", Color.WHITE) }
        for (b in listOf(circle, cone)) for (e in b.edges()) assertNotEquals(Color.WHITE, e)

        File("build/shots").mkdirs()
        File("build/shots/ikonlar.png").outputStream().use { shots.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
