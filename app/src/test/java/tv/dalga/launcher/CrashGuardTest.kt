package tv.dalga.launcher

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CrashGuardTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()
    private val art = File(ctx.cacheDir, "${ArtStore.DIR}/x")

    @Test fun `ikinci cokmede onbellek silinir, ucuncude icerikler kapali acilir, ana ekran tercihi degismez`() {
        art.parentFile!!.mkdirs(); art.writeText("bozuk")
        val home = Device.defaultHome(ctx)?.packageName
        CrashGuard.record(ctx, 100_000)
        assertTrue(art.exists())
        CrashGuard.record(ctx, 110_000)
        assertFalse(art.exists())
        assertFalse(Prefs(ctx).safeStart)
        for (i in 0..9) CrashGuard.record(ctx, 120_000L + i * 1000)
        assertTrue(Prefs(ctx).safeStart)
        assertTrue(Device.canBeHome(ctx))
        assertEquals(home, Device.defaultHome(ctx)?.packageName)
    }

    @Test fun `seyrek cokmeler sayilmaz`() {
        for (i in 1..6) CrashGuard.record(ctx, i * 90_000L)
        assertFalse(Prefs(ctx).safeStart)
        assertEquals(1, Prefs(ctx).crashes.size)
    }

    @Test fun `bozuk ayar dosyasi acilisi engellemez`() {
        ctx.getSharedPreferences("dalga", Context.MODE_PRIVATE).edit().putString("crashes", "x,,9").putString("theme", "yok").putString("dock", "\n\n").commit()
        val p = Prefs(ctx)
        assertEquals(listOf(9L), p.crashes)
        assertEquals(Palette.all[0].id, p.palette.id)
        assertEquals(emptyList<String>(), p.dock)
    }
}
