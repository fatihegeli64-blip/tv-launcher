package tv.dalga.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.net.Uri
import android.os.Build

class InputEntry(
    @JvmField val label: String,
    @JvmField val icon: Int,
    @JvmField val sub: String,
    /** Tuner'da birden çok olabilir (karasal, uydu); HDMI ve AV'de tek. */
    @JvmField val ids: List<String>,
    /** HDMI ve AV'nin adresi; canlı yayında null, kanal listesinden seçilir. */
    @JvmField val uri: Uri?,
)

class Channel(@JvmField val inputId: String, @JvmField val uri: Uri, @JvmField val number: String, @JvmField val name: String)

/** TV'nin tuner ve HDMI girişleri. Üretici bunları Android'e bildirmiyorsa liste boş kalır ve satır hiç görünmez. */
class Inputs(private val ctx: Context, private val onChange: () -> Unit) {
    private val manager = manager(ctx)

    private val callback = object : TvInputManager.TvInputCallback() {
        override fun onInputStateChanged(inputId: String, state: Int) = onChange()
        override fun onInputAdded(inputId: String) = onChange()
        override fun onInputRemoved(inputId: String) = onChange()
        override fun onInputUpdated(inputId: String) = onChange()
    }

    fun start() = manager?.registerCallback(callback, Work.main) ?: Unit
    fun stop() = manager?.unregisterCallback(callback) ?: Unit

    /** Arka planda çağrılır. */
    fun load(): List<InputEntry> {
        val m = manager ?: return emptyList()
        return try {
            val infos = m.tvInputList.filter { !it.isHidden(ctx) }
            // Bazı TV'ler uyduyu tuner türüyle bildirmez; TV ile gelen, HDMI gibi olmayan bütün girişlere bakılır.
            val broadcast = infos.filter { !it.isPassthroughInput }.sortedBy { it.type != TvInputInfo.TYPE_TUNER }
            val tuners = if (broadcast.none { it.type == TvInputInfo.TYPE_TUNER }) emptyList() else {
                broadcast.filter { it.type == TvInputInfo.TYPE_TUNER || it.serviceInfo.applicationInfo.isSystem }.map { it.id }
            }
            // CEC ile gelen cihaz, takılı olduğu HDMI girişinin altında ayrı bir giriş olarak bildirilir.
            val children = infos.filter { it.parentId != null }.associateBy { it.parentId }
            val ports = infos.filter { it.isPassthroughInput && it.parentId == null }
            // Bazı TV'ler boş girişlere de "beklemede" der; hepsi aynıysa bu bilgi bir şey anlatmaz.
            val vague = ports.size > 1 && ports.all { m.getInputState(it.id) == TvInputManager.INPUT_STATE_CONNECTED_STANDBY }
            val result = ArrayList<InputEntry>()
            if (tuners.isNotEmpty()) {
                result += InputEntry(ctx.getString(R.string.input_live), R.drawable.ic_tv, ctx.getString(R.string.input_live_sub), tuners, null)
            }
            ports.map { it to name(it) }
                .sortedBy { it.second }
                .mapTo(result) { (info, name) ->
                    val device = children[info.id]
                    val status = ctx.getString(
                        when {
                            vague -> R.string.input_open
                            m.getInputState(info.id) == TvInputManager.INPUT_STATE_CONNECTED -> R.string.input_connected
                            m.getInputState(info.id) == TvInputManager.INPUT_STATE_CONNECTED_STANDBY -> R.string.input_standby
                            else -> R.string.input_disconnected
                        },
                    )
                    val id = (device ?: info).id
                    InputEntry(name, iconOf(info.type), device?.let(::name) ?: status, listOf(id), TvContract.buildChannelUriForPassthroughInput(id))
                }
            result
        } catch (e: Exception) {
            // Bazı üretici sürümlerinde TV servisi eksik ya da kısıtlı.
            emptyList()
        }
    }

    private fun iconOf(type: Int) = when (type) {
        TvInputInfo.TYPE_COMPOSITE, TvInputInfo.TYPE_SVIDEO, TvInputInfo.TYPE_SCART, TvInputInfo.TYPE_COMPONENT -> R.drawable.ic_av
        else -> R.drawable.ic_hdmi
    }

    private fun name(info: TvInputInfo): String =
        (info.loadCustomLabel(ctx) ?: info.loadLabel(ctx))?.toString()?.trim().orEmpty().ifEmpty { "HDMI" }

    companion object {
        private fun manager(ctx: Context) = try {
            ctx.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
        } catch (e: Exception) {
            null
        }

        /**
         * Girişi gösterebilen TV uygulamaları. Yalnızca TV ile gelenler: kanal adreslerini üstlenen dosya yöneticisi
         * gibi ilgisiz uygulamalar da var.
         */
        fun viewers(ctx: Context, i: InputEntry): List<Intent> {
            val view = Intent(Intent.ACTION_VIEW, i.uri ?: TvContract.Channels.CONTENT_URI)
            return ctx.packageManager.queryIntentActivities(view, 0)
                .map { it.activityInfo }
                .filter { it.exported && it.applicationInfo.isSystem }
                .map { Intent(view).setClassName(it.packageName, it.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }

        /**
         * TV'nin kendi yayın uygulamasının dışarıya açık ekranları, en olası olan önce. Bu uygulamanın çoğunlukla
         * simgesi yoktur ve kanal adreslerini de üstlenmeyebilir; bu yüzden paket adına bakılarak aranır.
         * Arka planda çağrılır.
         */
        fun screens(ctx: Context): List<ActivityInfo> {
            val pm = ctx.packageManager
            val owners = manager(ctx)?.tvInputList.orEmpty().mapTo(HashSet()) { it.serviceInfo.packageName }
            val homes = AppRepository.otherHomes(ctx).mapTo(hashSetOf(ctx.packageName)) { it.packageName }
            val packages = pm.getInstalledApplications(0)
                .filter { it.packageName == WHALE || it.isSystem && (it.packageName in owners || TV_APP.containsMatchIn(it.packageName)) }
                .map { it.packageName }.filter { it !in homes }
            return packages.flatMap { pkg ->
                val main = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).setPackage(pkg), 0).mapTo(HashSet()) { it.activityInfo.name }
                val all = try {
                    pm.getPackageInfo(pkg, PackageManager.GET_ACTIVITIES).activities.orEmpty()
                } catch (e: Exception) {
                    emptyArray()
                }
                all.filter { it.exported && (it.permission == null || ctx.checkSelfPermission(it.permission) == PackageManager.PERMISSION_GRANTED) }
                    // Fabrika menüsü ve kanal arama yanlışlıkla açılırsa kanal listesi ya da ayarlar bozulabilir.
                    .filterNot { RISKY.containsMatchIn(it.name) }
                    .map { a ->
                        val points = (if (pkg == WHALE) 8 else 0) + (if ("livetv" in pkg) 4 else 0) + (if (a.name in main) 2 else 0) +
                            if (TV_SCREEN.containsMatchIn(a.name.substringAfterLast('.'))) 1 else 0
                        points to a
                    }
            }.sortedByDescending { it.first }.map { it.second }
        }

        /** [screens] içinden sormadan denenecekler: adı canlı yayın uygulamasını gösteren paketlerin giriş ekranı. */
        fun liveApps(ctx: Context): List<Intent> = screens(ctx)
            .filter { it.packageName == WHALE || TV_APP.containsMatchIn(it.packageName) }
            .filter { TV_SCREEN.containsMatchIn(it.name.substringAfterLast('.')) }
            .take(3).map { screen(it.packageName, it.name) }

        fun screen(pkg: String, name: String, uri: Uri? = null): Intent =
            Intent(if (uri == null) Intent.ACTION_MAIN else Intent.ACTION_VIEW, uri).setClassName(pkg, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        /** Görüntüyü Eftv'nin kendi oynatıcısında açma yolunun adı. */
        const val OWN = "eftv"

        /** WhaleOS'un canlı yayın uygulaması. */
        private const val WHALE = "com.zeasn.livetv"
        private val TV_APP = Regex("livetv|tvcenter|tvplayer|tvsource|dtv|atv\\b")
        private val TV_SCREEN = Regex("main|live|play|tv|home|launch", RegexOption.IGNORE_CASE)
        private val RISKY = Regex("factory|setup|wizard|scan|search|tuning|reset|upgrade|update|debug|test|aging", RegexOption.IGNORE_CASE)

        private val ApplicationInfo.isSystem get() = flags and ApplicationInfo.FLAG_SYSTEM != 0

        /** Uygulamaların öneri satırları da kanal sayılır; yalnızca tuner'ların kanalları okunur. */
        fun channels(ctx: Context, tuners: List<String>): List<Channel> {
            val columns = arrayOf(
                TvContract.Channels._ID, TvContract.Channels.COLUMN_DISPLAY_NUMBER, TvContract.Channels.COLUMN_DISPLAY_NAME,
                TvContract.Channels.COLUMN_BROWSABLE,
            )
            val all = ArrayList<Pair<Boolean, Channel>>()
            for (id in tuners) try {
                ctx.contentResolver.query(TvContract.buildChannelsUriForInput(id), columns, null, null, null)?.use { c ->
                    while (c.moveToNext()) all += (c.getInt(3) != 0) to
                        Channel(id, TvContract.buildChannelUri(c.getLong(0)), c.getString(1).orEmpty(), c.getString(2).orEmpty())
                }
            } catch (e: Exception) {
                // Kanal listesi bu yazılımda paylaşılmıyor.
            }
            // Kullanıcının gizlediği kanallar atlanır; TV bu bilgiyi hiç yazmıyorsa hepsi gösterilir.
            val shown = all.filter { it.first }.ifEmpty { all }.map { it.second }
            return shown.sortedWith(compareBy({ order(it.number) }, { it.name }))
        }

        /** "7", "12", "5-1" gibi numaraların sırası. */
        private fun order(number: String): Int {
            val parts = number.split('-', '.', ' ')
            return (parts[0].toIntOrNull() ?: 99_999) * 1000 + (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 999)
        }

        /** Girişler açılmadığında nedenini bulmaya yarayan bilgiler: başlık ve değer. Arka planda çağrılır. */
        fun report(ctx: Context, entries: List<InputEntry>): List<Pair<String, String>> = buildList {
            add("${Build.MANUFACTURER} ${Build.MODEL}" to "Android ${Build.VERSION.RELEASE} · ${Build.HARDWARE}")
            add("Eftv ${BuildConfig.VERSION_NAME}" to if (ForYou.allowed(ctx)) "READ_TV_LISTINGS +" else "READ_TV_LISTINGS −")
            for (line in Prefs(ctx).trail.takeLast(5).asReversed()) add(line.substringBefore('|') to line.substringAfter('|'))
            for (e in entries) {
                for (id in e.ids) add(e.label to id)
                val by = viewers(ctx, e).map { it.component!!.flattenToShortString() }
                if (by.isNotEmpty()) add("${e.label} →" to by.joinToString())
                if (e.uri == null) add("${e.label} #" to channels(ctx, e.ids).size.toString())
            }
            // Kanallar başka bir giriş adıyla yazılmış ya da hiç paylaşılmamış olabilir.
            for ((id, n) in channelCounts(ctx)) add("#$n" to id)
            for (a in screens(ctx).take(12)) add(a.packageName to a.name.removePrefix(a.packageName))
        }

        private fun channelCounts(ctx: Context): Map<String, Int> = try {
            val columns = arrayOf(TvContract.Channels.COLUMN_INPUT_ID, TvContract.Channels.COLUMN_TYPE)
            val count = HashMap<String, Int>()
            ctx.contentResolver.query(TvContract.Channels.CONTENT_URI, columns, null, null, null)?.use { c ->
                while (c.moveToNext()) if (c.getString(1) != TvContract.Channels.TYPE_PREVIEW) count.merge(c.getString(0).orEmpty(), 1, Int::plus)
            }
            count
        } catch (e: Exception) {
            emptyMap()
        }
    }
}
