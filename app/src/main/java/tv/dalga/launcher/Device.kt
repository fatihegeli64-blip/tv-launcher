package tv.dalga.launcher

import android.app.ActivityManager
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings

class MemoryInfo(val freeMb: Int, val totalMb: Int)

object Device {
    fun memory(ctx: Context): MemoryInfo {
        val info = ActivityManager.MemoryInfo()
        ctx.getSystemService(ActivityManager::class.java).getMemoryInfo(info)
        return MemoryInfo((info.availMem shr 20).toInt(), (info.totalMem shr 20).toInt())
    }

    /** Önbellekte bekleyen uygulamaları kapatır. Ön plandakilere ve sistem servislerine Android izin vermez. */
    fun freeMemory(ctx: Context, apps: List<AppEntry>, except: String? = null) {
        val am = ctx.getSystemService(ActivityManager::class.java)
        for (a in apps) if (a.pkg != except) am.killBackgroundProcesses(a.pkg)
    }

    /** Ana Ekran tuşunun açtığı uygulama. Seçim yapılmamışsa null: Android tuşa basılınca sorar. */
    fun defaultHome(ctx: Context): ActivityInfo? {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val now = ctx.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo ?: return null
        // Seçim yokken sistem, adayların arasında olmayan kendi seçim penceresini döndürür.
        return now.takeIf { a -> ctx.packageManager.queryIntentActivities(home, 0).any { it.activityInfo.packageName == a.packageName } }
    }

    /**
     * Kullanıcı Eftv'yi seçti mi? Üreticinin arayüzü yüksek öncelikle kayıtlıysa Android seçimi kabul eder ama Ana Ekran
     * tuşu yine o arayüzü açar; bu durumda [isDefaultHome] false kalır.
     */
    fun isHomeChosen(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 29 && ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)

    fun isDefaultHome(ctx: Context): Boolean = defaultHome(ctx)?.packageName == ctx.packageName

    /**
     * Sistemin ana ekran seçme sayfası, yoksa null. Android TV'nin ayarları bu istekleri hiçbir şey göstermeden kapanan
     * boş bir ekrana (EmptyStubActivity) bağlar; onlar sayılmaz, yoksa tuşa basınca hiçbir şey olmaz.
     */
    fun homeSettings(ctx: Context): Intent? =
        listOf(Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS).firstNotNullOfOrNull { action ->
            ctx.packageManager.queryIntentActivities(Intent(action), PackageManager.MATCH_DEFAULT_ONLY)
                .firstOrNull { !it.activityInfo.name.contains("Stub") }
                ?.let { Intent(action).setClassName(it.activityInfo.packageName, it.activityInfo.name) }
        }

    /** Eftv, Android'in ana ekran adayları arasında mı? */
    fun canBeHome(ctx: Context): Boolean =
        ctx.packageManager.getComponentEnabledSetting(homeAlias(ctx)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    /**
     * Bazı TV'ler kurulumda HOME kategorisini siler: aday kapalı değildir ama sistem onu hiç bulamaz. O zaman Android'in
     * varsayılan seçimi ne menüden ne adb ile çalışır.
     */
    fun tvBlocksHome(ctx: Context): Boolean = canBeHome(ctx) && ctx.packageManager
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(ctx.packageName), 0).isEmpty()

    /** TV'nin kendi ana ekranını açan istek, yoksa null. */
    fun stockHome(ctx: Context): Intent? = AppRepository.otherHomes(ctx).firstOrNull()
        ?.let { Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClassName(it.packageName, it.name) }

    /** Yeni sürümün ilk açılışı. */
    fun upgrade(ctx: Context) {
        val prefs = Prefs(ctx)
        if (prefs.version >= BuildConfig.VERSION_CODE) return
        // 1.4 ve öncesi, Ana Ekran tuşu TV'ye bırakıldığında ya da üst üste çökmede kendini aday listesinden çıkarıyordu.
        // Eftv yeniden seçilebilsin; hangi ana ekranın varsayılan olduğunu yine kullanıcı belirler.
        if (!canBeHome(ctx)) {
            ctx.packageManager.setComponentEnabledSetting(homeAlias(ctx), PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, PackageManager.DONT_KILL_APP)
        }
        prefs.upgrade()
    }

    private fun homeAlias(ctx: Context) = ComponentName(ctx.packageName, "tv.dalga.launcher.Home")

    fun searchIntent(ctx: Context): Intent? =
        listOf("android.search.action.GLOBAL_SEARCH", Intent.ACTION_ASSIST)
            .map { Intent(it).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            .firstOrNull { it.resolveActivity(ctx.packageManager) != null }
}

/** Ağ durumunu izler; üst çubuktaki simgeyi ve yazıyı belirler. */
class NetworkWatch(ctx: Context, private val onChange: (icon: Int, label: Int) -> Unit) : ConnectivityManager.NetworkCallback() {
    private val cm = ctx.getSystemService(ConnectivityManager::class.java)

    fun start() {
        report(cm.getNetworkCapabilities(cm.activeNetwork))
        cm.registerDefaultNetworkCallback(this, Work.main)
    }

    fun stop() = cm.unregisterNetworkCallback(this)

    override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) = report(caps)
    override fun onLost(network: Network) = report(null)

    private var last = 0

    private fun report(c: NetworkCapabilities?) {
        val (icon, label) = when {
            c == null -> R.drawable.ic_offline to R.string.net_none
            c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> R.drawable.ic_ethernet to R.string.net_cable
            else -> R.drawable.ic_wifi to R.string.net_wifi
        }
        // Sinyal gücü her değiştiğinde de çağrılır; durum aynıysa ekran yeniden çizilmesin.
        if (icon == last) return
        last = icon
        onChange(icon, label)
    }
}
