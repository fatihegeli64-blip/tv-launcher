package tv.dalga.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.text.Collator
import java.util.Locale

/** Kartı çizilebilen her şey: uygulama ya da içerik afişi. */
abstract class Artwork(
    /** Önbellek dosyasının adı; görsel değişince değişir. */
    @JvmField val artKey: String,
) {
    /** Görselden çıkarılan baskın renk. */
    @Volatile @JvmField var color: Int = 0xFF3B4A50.toInt()

    /** Görselin [THUMB]x[THUMB] küçük hali; arka plandaki ışığın kaynağı. */
    @Volatile @JvmField var thumb: IntArray? = null

    // ArtStore'un tuttukları; yalnızca ana iş parçacığı dokunur.
    @JvmField var tile: Art? = null
    @JvmField var card: Art? = null
    @JvmField var pending = 0

    companion object {
        const val THUMB = 12
    }
}

class AppEntry(
    @JvmField val pkg: String,
    @JvmField val cls: String,
    @JvmField val label: String,
    /** Paket güncellenince değişir; kart önbelleğinin anahtarı. */
    @JvmField val stamp: Int,
    @JvmField val system: Boolean,
    @JvmField val leanback: Boolean,
) : Artwork("$pkg-${Integer.toHexString(stamp)}")

/**
 * Kurulu uygulamaların listesi. Son hali diske yazılır; TV açılışında PackageManager beklenmeden
 * ilk karede ekrana gelir, tarama arkadan yapılıp fark varsa uygulanır.
 */
class AppRepository(private val ctx: Context, private val renderer: ArtRenderer) {
    private val pm = ctx.packageManager
    private val file = File(ctx.filesDir, "apps.bin")

    fun loadSnapshot(): List<AppEntry> = try {
        if (!file.exists()) emptyList() else DataInputStream(file.inputStream().buffered(32 * 1024)).use { read(it) }
    } catch (e: Exception) {
        file.delete()
        emptyList()
    }

    private fun read(d: DataInputStream): List<AppEntry> {
        if (d.readInt() != VERSION || d.readUTF() != Locale.getDefault().toLanguageTag()) return emptyList()
        return List(d.readInt()) {
            AppEntry(d.readUTF(), d.readUTF(), d.readUTF(), d.readInt(), d.readBoolean(), d.readBoolean()).apply {
                color = d.readInt()
                if (d.readBoolean()) thumb = IntArray(Artwork.THUMB * Artwork.THUMB) { d.readInt() }
            }
        }
    }

    fun saveSnapshot(apps: List<AppEntry>) {
        try {
            val tmp = File(ctx.filesDir, "apps.tmp")
            DataOutputStream(tmp.outputStream().buffered(32 * 1024)).use { d ->
                d.writeInt(VERSION)
                d.writeUTF(Locale.getDefault().toLanguageTag())
                d.writeInt(apps.size)
                for (a in apps) {
                    d.writeUTF(a.pkg); d.writeUTF(a.cls); d.writeUTF(a.label)
                    d.writeInt(a.stamp); d.writeBoolean(a.system); d.writeBoolean(a.leanback)
                    d.writeInt(a.color)
                    val t = a.thumb
                    d.writeBoolean(t != null)
                    t?.forEach { d.writeInt(it) }
                }
            }
            tmp.renameTo(file)
        } catch (e: java.io.IOException) {
            // Disk dolu olabilir (8 GB eMMC). Önbellek olmadan da çalışır.
        }
    }

    /**
     * Arka planda çağrılır. [known] içindeki değişmemiş girdiler aynı nesne olarak geri döner; böylece etiket,
     * renk ve yüklü kartlar yeniden üretilmez.
     */
    fun scan(known: List<AppEntry>): List<AppEntry> {
        val old = known.associateBy { it.pkg }
        val found = LinkedHashMap<String, AppEntry>()
        for (category in arrayOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val leanback = category == Intent.CATEGORY_LEANBACK_LAUNCHER
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            for (info in pm.queryIntentActivities(intent, 0)) {
                val ai = info.activityInfo ?: continue
                if (ai.packageName == ctx.packageName || found.containsKey(ai.packageName)) continue
                val stamp = stampOf(ai)
                val prev = old[ai.packageName]
                found[ai.packageName] = if (prev != null && prev.stamp == stamp && prev.cls == ai.name) prev else AppEntry(
                    ai.packageName, ai.name, ai.loadLabel(pm).toString().trim().ifEmpty { ai.packageName }, stamp,
                    ai.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0, leanback,
                )
            }
        }
        val collator = Collator.getInstance(Locale.getDefault())
        return found.values.sortedWith { a, b -> collator.compare(a.label, b.label) }
    }

    /** Rengi henüz bilinmeyen uygulamaların ikonunu okur. Değişen oldu mu? */
    fun analyze(apps: List<AppEntry>, onEach: () -> Unit): Boolean {
        var changed = false
        for (a in apps) {
            if (a.thumb != null) continue
            renderer.analyze(a)
            changed = true
            onEach()
        }
        return changed
    }

    private fun stampOf(ai: ActivityInfo): Int =
        ((ai.applicationInfo.sourceDir ?: "").hashCode() * 31 + Build.TIME.hashCode()) * 31 + ai.name.hashCode()

    companion object {
        private const val VERSION = 1

        /** İlk açılışta ana ekrana konacaklar, öncelik sırasıyla. */
        private val PREFERRED = listOf(
            "com.google.android.youtube.tv", "com.netflix.ninja", "com.netflix.mediaclient",
            "com.amazon.amazonvideo.livingroom", "com.amazon.avod", "com.disney.disneyplus",
            "com.wbd.stream", "com.hbo.hbonow", "com.exxen.android", "com.trt.tabii.android.tv", "com.trt.tabii.android",
            "com.gain.tv", "com.blutv", "com.spotify.tv.android",
        )

        fun defaultDock(apps: List<AppEntry>): List<String> {
            val byPkg = apps.associateBy { it.pkg }
            val picks = PREFERRED.filter { it in byPkg }
            val rest = apps.filter { it.pkg !in picks && !it.system }.sortedByDescending { it.leanback }
            val sys = apps.filter { it.pkg !in picks && it.system && it.leanback }
            return (picks + rest.map { it.pkg } + sys.map { it.pkg }).distinct().take(8)
        }

        fun launchIntent(a: AppEntry): Intent = Intent(Intent.ACTION_MAIN)
            .addCategory(if (a.leanback) Intent.CATEGORY_LEANBACK_LAUNCHER else Intent.CATEGORY_LAUNCHER)
            .setClassName(a.pkg, a.cls)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        /** TV'nin kendi ana ekranı (ve varsa diğer launcher'lar). */
        fun otherHomes(ctx: Context): List<ActivityInfo> = ctx.packageManager
            .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo }
            // Settings içindeki FallbackHome gerçek bir ana ekran değil, açılışta görünen boş ekrandır.
            .filter { it.packageName != ctx.packageName && !it.name.endsWith("FallbackHome") }

        /**
         * Ana ekran pencerelerinin sınıf adları. Launcher'lar HOME'a çoğu zaman activity-alias ile kaydolur;
         * pencere olayında ise takma ad değil asıl sınıf görünür, bu yüzden ikisi de gerekir.
         */
        fun homeClasses(homes: List<ActivityInfo>): Set<String> =
            homes.flatMapTo(HashSet()) { listOfNotNull(it.name, it.targetActivity) }
    }
}
