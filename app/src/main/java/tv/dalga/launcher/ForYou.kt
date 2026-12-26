package tv.dalga.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.database.Cursor
import android.media.tv.TvContract
import android.media.tv.TvContract.PreviewPrograms
import android.media.tv.TvContract.WatchNextPrograms
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Bir uygulamanın önerdiği ya da yarım kalmış içerik. */
class WatchEntry(
    @JvmField val app: AppEntry,
    @JvmField val title: String,
    @JvmField val sub: String,
    /** İzlenen kısım 0..1; bilinmiyorsa 0. */
    @JvmField val progress: Float,
    @JvmField val poster: Uri?,
    /** Afişin indirilmiş hali. */
    @JvmField val file: File,
    @JvmField val intent: Intent,
) : Artwork("$PREFIX${file.name}") {
    fun sameAs(o: WatchEntry) = artKey == o.artKey && app === o.app && title == o.title && sub == o.sub && progress == o.progress

    companion object {
        /** Paket adlarında geçemeyen bir karakter; önbellekte uygulama kartlarından ayırır. */
        const val PREFIX = "w~"
    }
}

/**
 * "Senin için" satırı: uygulamaların Android TV'nin ortak içerik sağlayıcısına yazdığı yarım kalanlar ve öneriler.
 * Hiçbir uygulama yazmıyorsa liste boş kalır ve satır görünmez.
 */
class ForYou(private val ctx: Context, private val renderer: ArtRenderer, private val onChange: () -> Unit) {
    private val dir = File(ctx.cacheDir, "posters").apply { mkdirs() }
    private var watching = false

    private val changed = Runnable { onChange() }
    private val observer = object : ContentObserver(Work.main) {
        override fun onChange(self: Boolean) {
            // Uygulamalar satırları tek tek yazar; her biri için ayrı okuma yapma.
            Work.main.removeCallbacks(changed)
            Work.main.postDelayed(changed, 1500)
        }
    }

    /** Dinlemeye yeni başladıysa true döner. */
    fun start(): Boolean {
        if (watching || !allowed(ctx)) return false
        try {
            ctx.contentResolver.registerContentObserver(WatchNextPrograms.CONTENT_URI, true, observer)
            ctx.contentResolver.registerContentObserver(PreviewPrograms.CONTENT_URI, true, observer)
            watching = true
        } catch (e: Exception) {
            // TV içerik sağlayıcısı bu yazılımda yok.
        }
        return watching
    }

    fun stop() {
        Work.main.removeCallbacks(changed)
        if (watching) ctx.contentResolver.unregisterContentObserver(observer)
        watching = false
    }

    /** Arka planda çağrılır. Değişmeyen girdiler [known] içindeki nesneleriyle döner; afişleri yeniden yüklenmez. */
    fun load(apps: List<AppEntry>, known: List<WatchEntry>): List<WatchEntry> {
        if (!allowed(ctx)) return emptyList()
        val byPkg = apps.associateBy { it.pkg }
        val found = ArrayList<WatchEntry>()
        read(WatchNextPrograms.CONTENT_URI, WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, byPkg, MAX, found)
        // Tek bir uygulama satırı doldurmasın.
        read(PreviewPrograms.CONTENT_URI, PreviewPrograms.COLUMN_WEIGHT, byPkg, 3, found)
        return found.distinctBy { it.artKey + it.title }.take(MAX).map { w -> known.firstOrNull { it.sameAs(w) } ?: w }
    }

    private fun read(uri: Uri, rank: String, apps: Map<String, AppEntry>, perApp: Int, out: ArrayList<WatchEntry>) {
        val columns = arrayOf(
            WatchNextPrograms.COLUMN_PACKAGE_NAME, WatchNextPrograms.COLUMN_TITLE, WatchNextPrograms.COLUMN_EPISODE_TITLE,
            WatchNextPrograms.COLUMN_SHORT_DESCRIPTION, WatchNextPrograms.COLUMN_POSTER_ART_URI, WatchNextPrograms.COLUMN_INTENT_URI,
            WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, WatchNextPrograms.COLUMN_DURATION_MILLIS, rank,
        )
        val rows = ArrayList<Pair<Long, WatchEntry>>()
        try {
            ctx.contentResolver.query(uri, columns, null, null, null)?.use { c ->
                while (c.moveToNext() && rows.size < 200) entry(c, apps)?.let { rows += c.getLong(8) to it }
            }
        } catch (e: Exception) {
            // Sağlayıcı yok, izin kısıtlı ya da sütun desteklenmiyor.
            return
        }
        val count = HashMap<String, Int>()
        for ((_, w) in rows.sortedByDescending { it.first }) {
            val n = count.getOrDefault(w.app.pkg, 0)
            if (n >= perApp) continue
            count[w.app.pkg] = n + 1
            out += w
        }
    }

    private fun entry(c: Cursor, apps: Map<String, AppEntry>): WatchEntry? {
        val app = apps[c.getString(0) ?: return null] ?: return null
        val title = c.getString(1)?.trim().orEmpty().ifEmpty { return null }
        val intent = safeIntent(c.getString(5), app.pkg) ?: return null
        val at = c.getLong(6)
        val length = c.getLong(7)
        val progress = if (length > 0 && at in 1 until length) at.toFloat() / length else 0f
        val detail = if (progress > 0f) {
            ctx.getString(R.string.minutes_left, ((length - at + 59_999) / 60_000).toInt())
        } else {
            (c.getString(2) ?: c.getString(3)).orEmpty().trim().lineSequence().first()
        }
        val poster = c.getString(4)?.let(Uri::parse)
        val name = Integer.toHexString((poster?.toString() ?: (app.pkg + title)).hashCode())
        return WatchEntry(app, title, if (detail.isEmpty()) app.label else "${app.label} · $detail", progress, poster, File(dir, name), intent)
    }

    /** Afişi indirir, rengini çıkarır. Arka planda çağrılır; ağ yoksa kart uygulamanın rengi ve başlıkla çizilir. */
    fun prepare(w: WatchEntry) {
        if (w.thumb != null) return
        if (!w.file.exists() && w.poster != null) {
            val tmp = File(dir, w.file.name + ".tmp")
            try {
                open(w.poster)?.use { input ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(16 * 1024)
                        var total = 0
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > MAX_POSTER) throw java.io.IOException("afiş çok büyük")
                            out.write(buf, 0, n)
                        }
                    }
                    tmp.renameTo(w.file)
                }
            } catch (e: Exception) {
                tmp.delete()
            }
        }
        w.color = w.app.color
        renderer.analyze(w)
    }

    private fun open(uri: Uri): InputStream? = when (uri.scheme) {
        "https", "http" -> (URL(uri.toString()).openConnection() as HttpURLConnection).run {
            connectTimeout = 6000
            readTimeout = 8000
            if (responseCode == 200) inputStream else { disconnect(); null }
        }
        "content", "android.resource" -> ctx.contentResolver.openInputStream(uri)
        else -> null
    }

    /** Listeden düşen içeriklerin afişlerini siler. */
    fun prune(list: List<WatchEntry>) {
        val alive = list.mapTo(HashSet()) { it.file.name }
        dir.listFiles()?.forEach { if (it.name !in alive) it.delete() }
    }

    companion object {
        const val PERMISSION = "android.permission.READ_TV_LISTINGS"
        private const val MAX = 10
        private const val MAX_POSTER = 3 * 1024 * 1024

        fun allowed(ctx: Context) = ctx.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

        /**
         * Bağlantıyı başka uygulama yazdığı için yalnızca o uygulamanın kendi ekranına gitmesine izin verilir;
         * aksi halde Dalga'nın yetkisiyle başka bir ekran açtırılabilirdi.
         */
        fun safeIntent(uri: String?, pkg: String): Intent? {
            val i = try {
                Intent.parseUri(uri ?: return null, Intent.URI_INTENT_SCHEME)
            } catch (e: Exception) {
                return null
            }
            if (i.component != null && i.component!!.packageName != pkg) return null
            if (i.`package` != null && i.`package` != pkg) return null
            i.selector = null
            i.clipData = null
            i.setPackage(pkg)
            i.flags = Intent.FLAG_ACTIVITY_NEW_TASK
            return i
        }
    }
}
