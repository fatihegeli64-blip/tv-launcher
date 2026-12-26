package tv.dalga.launcher

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ComponentName
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [33], qualifiers = "tr")
class AppRepositoryTest {
    private val ctx: Context = RuntimeEnvironment.getApplication()
    private val repo = AppRepository(ctx, ArtRenderer(ctx, android.graphics.Typeface.DEFAULT))

    private fun install(pkg: String, category: String) {
        val pm = shadowOf(ctx.packageManager)
        val cn = ComponentName(pkg, "$pkg.$category".replace("android.intent.category.", ""))
        pm.addActivityIfNotPresent(cn)
        pm.addIntentFilterForActivity(cn, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(category); addCategory(Intent.CATEGORY_DEFAULT) })
    }

    @Test fun `tv ve telefon uygulamalari tek listede, tv girisi oncelikli`() {
        install("a.both", Intent.CATEGORY_LAUNCHER)
        install("a.both", Intent.CATEGORY_LEANBACK_LAUNCHER)
        install("b.phone", Intent.CATEGORY_LAUNCHER)
        val apps = repo.scan(emptyList())
        assertEquals(setOf("a.both", "b.phone"), apps.map { it.pkg }.toSet())
        assertEquals(2, apps.size)
        assertTrue(apps.first { it.pkg == "a.both" }.cls.endsWith("LEANBACK_LAUNCHER"))
        // Değişmeyen uygulama aynı nesne kalır, kartı yeniden üretilmez.
        assertSame(apps[0], repo.scan(apps)[0])
    }

    @Test fun `ana ekran korumasi takma adin arkasindaki sinifi da tanir`() {
        val alias = android.content.pm.ActivityInfo().apply { name = "tv.stock.HomeScreen"; targetActivity = "tv.stock.MainActivity" }
        val plain = android.content.pm.ActivityInfo().apply { name = "tv.other.Home" }
        assertEquals(setOf("tv.stock.HomeScreen", "tv.stock.MainActivity", "tv.other.Home"), AppRepository.homeClasses(listOf(alias, plain)))
    }

    @Test fun `icerik baglantisi yalnizca kendi uygulamasina gidebilir`() {
        val ok = ForYou.safeIntent("intent://v/1#Intent;scheme=vid;package=a.b;launchFlags=0x3;end", "a.b")!!
        assertEquals("a.b", ok.`package`)
        assertEquals(Intent.FLAG_ACTIVITY_NEW_TASK, ok.flags) // okuma/yazma izni bayrakları silindi
        assertEquals("a.b", ForYou.safeIntent("https://ornek.com/izle", "a.b")!!.`package`)
        assertEquals(null, ForYou.safeIntent("intent:#Intent;component=tv.dalga.launcher/.HomeActivity;end", "a.b"))
        assertEquals(null, ForYou.safeIntent("intent:#Intent;package=com.android.tv.settings;action=x;end", "a.b"))
        assertEquals(null, ForYou.safeIntent(null, "a.b"))
    }

    @Test fun `anlik goruntu diske yazilip aynen okunur, bozuk dosya cokertmez`() {
        val a = AppEntry("p", "p.M", "Şırınga İğne", 7, true, false).apply { color = 0xFF123456.toInt(); thumb = IntArray(144) { it } }
        repo.saveSnapshot(listOf(a))
        val b = repo.loadSnapshot().single()
        assertEquals("Şırınga İğne", b.label); assertEquals(a.color, b.color); assertArrayEquals(a.thumb, b.thumb)
        File(ctx.filesDir, "apps.bin").writeBytes(byteArrayOf(0, 0, 0, 1, 0, 9))
        assertTrue(repo.loadSnapshot().isEmpty())
    }
}
