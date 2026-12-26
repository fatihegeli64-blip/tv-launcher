package tv.dalga.launcher

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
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

    fun isDefaultHome(ctx: Context): Boolean =
        ctx.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
            ?.activityInfo?.packageName == ctx.packageName

    /** Eftv, Ana Ekran tuşu için aday mı? Değilse tuş TV'nin kendi arayüzünü açar. */
    fun ownsHomeKey(ctx: Context): Boolean =
        ctx.packageManager.getComponentEnabledSetting(homeAlias(ctx)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    fun setHomeKey(ctx: Context, on: Boolean) = ctx.packageManager.setComponentEnabledSetting(
        homeAlias(ctx),
        if (on) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
    )

    private fun homeAlias(ctx: Context) = ComponentName(ctx.packageName, "tv.dalga.launcher.Home")

    fun isGuardOn(ctx: Context): Boolean =
        Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(':').any { it.startsWith(ctx.packageName + "/") }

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
