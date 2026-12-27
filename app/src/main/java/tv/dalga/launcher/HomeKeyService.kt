package tv.dalga.launcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent

/**
 * Bazı TV'ler (WhaleOS) uygulamaların ana ekran adaylığını kurulumda siler; orada Android'in varsayılan seçimi hiçbir
 * uygulamada çalışmaz. Bu isteğe bağlı servis o TV'lerde HOME tuşunu Eftv'ye bağlar.
 *
 * Kullanıcının bastığı HOME'a ve istenirse TV'nin açılışına yanıt verir. Bunların dışında bir ekran öne gelirse karışmaz,
 * ekranda ne olduğunu hiç öğrenmez, diğer tuşları olduğu gibi geçirir. İki ayarı da kapalıysa sistem ona tuş göndermez.
 */
class HomeKeyService : AccessibilityService() {
    private val main = Handler(Looper.getMainLooper())
    private val prefs by lazy { Prefs(this) }

    /** Basılan HOME'un sahibi biz miyiz? Basış bizdeyse bırakış da bizde kalmalı, yoksa sistem yarım tuş görür. */
    private var pressed = false
    private var held = false

    /**
     * HOME'u biz mi karşılayacağız? Android bir tuşun yanıtını yarım saniye bekler, sonra tuşu kendisi işler. Yüklü bir
     * TV'de sisteme soru sormak bundan uzun sürebildiği için yanıt önceden hazırdır, tuş anında yalnızca okunur.
     */
    @Volatile private var ours = false

    /** TV yeni açıldı ve kullanıcı henüz bir tuşa basmadı. */
    private var arriving = false
    private var arrival = 0

    /** Kumandadan kapatılan TV çoğunlukla uykuya geçer; açılışı yeniden başlatma değil, ekranın açılmasıdır. */
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_ON) {
                if (prefs.openAtBoot) arrive(WAKE_RETRY)
            } else {
                arriving = false
            }
        }
    }

    private val hold = Runnable {
        held = true
        if (!open(Device.stockHome(this))) performGlobalAction(GLOBAL_ACTION_HOME)
    }

    public override fun onServiceConnected() {
        if (live !== this) registerReceiver(screen, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
        live = this
        val boot = bootCount()
        // Servis güncellemede ve çökmede de yeniden bağlanır; izlenen film bölünmesin diye açılış başına bir kez.
        if (prefs.openAtBoot && prefs.bootSeen != boot) {
            prefs.bootSeen = boot
            arrive(BOOT_RETRY)
        }
        listen()
        HomeActivity.refreshPanel()
    }

    /** Eftv'yi açar. TV'nin kendi ekranı sonradan gelebildiği için birkaç kez bakar; ilk tuşta ya da süre dolunca bırakır. */
    private fun arrive(retry: LongArray) {
        val n = ++arrival
        arriving = true
        listen()
        if (!HomeActivity.inFront) open(eftv())
        for (ms in retry) main.postDelayed({
            if (n != arrival) return@postDelayed
            if (arriving && !HomeActivity.inFront) open(eftv())
            if (ms == retry.last()) { arriving = false; listen() }
        }, ms)
    }

    /** Ayar değişince çağrılır. Tuş süzgeci yalnızca gerektiğinde açıktır. */
    fun listen() {
        decide()
        val info = serviceInfo ?: return
        val keys = AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        val flags = if (prefs.homeKey || arriving) info.flags or keys else info.flags and keys.inv()
        if (flags != info.flags) serviceInfo = info.apply { this.flags = flags }
    }

    private fun decide() {
        // Android seçimi uyguluyorsa tuş zaten Eftv'yi açar.
        ours = prefs.homeKey && !Device.isDefaultHome(this)
    }

    public override fun onKeyEvent(e: KeyEvent): Boolean {
        // TV'yi açan güç tuşu kullanıcının bir ekran seçtiği anlamına gelmez.
        if (e.action == KeyEvent.ACTION_DOWN && e.keyCode != KeyEvent.KEYCODE_POWER && e.keyCode != KeyEvent.KEYCODE_WAKEUP) arriving = false
        if (e.keyCode != KeyEvent.KEYCODE_HOME) return false
        if (e.action == KeyEvent.ACTION_DOWN) {
            if (e.repeatCount > 0) return pressed
            pressed = ours
            held = false
            main.removeCallbacks(hold)
            if (pressed) main.postDelayed(hold, HOLD_MS)
            return pressed
        }
        if (!pressed) return false
        pressed = false
        main.removeCallbacks(hold)
        val short = !held && !e.isCanceled
        // Önce yanıt dönsün, ekran sonra açılsın. Varsayılan bu arada değişmiş olabilir; sonraki basış için yeniden bak.
        main.post {
            if (short && !open(eftv())) performGlobalAction(GLOBAL_ACTION_HOME)
            Work.io.execute(::decide)
        }
        return true
    }

    private fun eftv() = Intent(this, HomeActivity::class.java)

    private fun open(i: Intent?): Boolean = try {
        if (i != null) startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
        i != null
    } catch (e: RuntimeException) {
        false
    }

    private fun bootCount() = Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, 0)

    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (live === this) { live = null; unregisterReceiver(screen) }
        super.onDestroy()
    }

    companion object {
        const val HOLD_MS = 600L
        val BOOT_RETRY = longArrayOf(5_000, 12_000, 20_000)
        val WAKE_RETRY = longArrayOf(1_500, 4_000)

        /** Bağlı servis; kullanıcı izin vermediyse null. */
        var live: HomeKeyService? = null
            private set
    }
}
