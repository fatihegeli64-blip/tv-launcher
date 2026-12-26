package tv.dalga.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent

/**
 * Bazı TV yazılımları Ana Ekran tuşunu varsayılan launcher'a değil doğrudan kendi arayüzüne bağlar. Bu isteğe bağlı
 * servis yalnızca o arayüzün paketinden gelen "pencere açıldı" olayını dinler ve Dalga'yı öne getirir.
 */
class HomeGuardService : AccessibilityService() {
    private var homes = emptySet<String>()

    override fun onServiceConnected() {
        val others = AppRepository.otherHomes(this)
        homes = others.mapTo(HashSet()) { it.name }
        // Diğer uygulamaların olayları bu sürece hiç gelmesin.
        serviceInfo = serviceInfo.apply {
            packageNames = others.map { it.packageName }.distinct().ifEmpty { listOf(packageName) }.toTypedArray()
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        // Üreticinin aynı paketteki ayar ya da kaynak seçim ekranlarına dokunma, yalnızca ana ekranını yakala.
        if (event.className?.toString() !in homes) return
        if (SystemClock.elapsedRealtime() < allowUntil) return
        startActivity(
            Intent(this, HomeActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
    }

    override fun onInterrupt() = Unit

    companion object {
        private var allowUntil = 0L

        /** Kullanıcı TV'nin kendi arayüzünü bilerek açtığında geri çekilmek için. */
        fun allowStockHome(millis: Long = 60_000) {
            allowUntil = SystemClock.elapsedRealtime() + millis
        }
    }
}
