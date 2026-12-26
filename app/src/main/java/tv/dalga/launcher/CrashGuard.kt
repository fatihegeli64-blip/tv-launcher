package tv.dalga.launcher

import android.app.Application
import android.content.Context
import java.io.File

class EftvApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val system = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                CrashGuard.record(this, System.currentTimeMillis())
            } catch (e: Throwable) {
                // Kaydedilemese de sistemin çökme akışı sürsün.
            }
            system?.uncaughtException(thread, error)
        }
        Device.upgrade(this)
    }
}

/**
 * Ana ekran çökerse sistem onu hemen yeniden açar; hata kalıcıysa TV bir döngüde kilitlenir. Bir dakika içinde ikinci
 * çökmede bozulmuş olabilecek önbellek silinir, üçüncüde sonraki açılış uygulamalardan gelen içerikler olmadan yapılır.
 * Kullanıcının varsayılan ana ekran tercihine hiçbir durumda dokunulmaz.
 */
object CrashGuard {
    private const val WINDOW_MS = 60_000L

    fun record(ctx: Context, now: Long) {
        val prefs = Prefs(ctx)
        val recent = prefs.crashes.filter { now - it in 0..WINDOW_MS } + now
        prefs.crashes = recent
        if (recent.size == 2) {
            File(ctx.cacheDir, ArtStore.DIR).deleteRecursively()
            File(ctx.cacheDir, "posters").deleteRecursively()
            File(ctx.filesDir, "apps.bin").delete()
        }
        if (recent.size >= 3) prefs.safeStart = true
    }
}
