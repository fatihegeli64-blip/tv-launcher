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

/** [row]: "Senin için" satırı; [shelves]: paket adına göre her uygulamanın kendi içerikleri, üstteki büyük kartlar. */
class Content(@JvmField val row: List<WatchEntry>, @JvmField val shelves: Map<String, List<WatchEntry>>) {
    val all get() = (row + shelves.values.flatten()).distinct()

    companion object {
        val EMPTY = Content(emptyList(), emptyMap())
    }
}

/**
 * Uygulamaların Android TV'nin ortak içerik sağlayıcısına yazdığı yarım kalanlar ve öneriler. Hiç yazmayan
 * uygulamanın içeriği boştur; o uygulamadayken büyük kartların yerinde adı görünür.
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

    /** Arka planda çağrılır. [dock]: ana ekran sırasındaki paketler. Değişmeyen girdiler [known] içindeki nesneleriyle döner; afişleri yeniden yüklenmez. */
    fun load(apps: List<AppEntry>, dock: List<String>, known: List<WatchEntry>): Content {
        if (!allowed(ctx)) return Content.EMPTY
        val byPkg = apps.associateBy { it.pkg }
        val old = known.associateBy { it.artKey + it.title }
        val same = HashMap<String, WatchEntry>()
        // Aynı içerik iki listede de olabilir; kartı bir kez üretilsin.
        fun List<WatchEntry>.unique() = map { w ->
            val key = w.artKey + w.title
            same.getOrPut(key) { old[key]?.takeIf { it.sameAs(w) } ?: w }
        }.distinct()

        val next = read(WatchNextPrograms.CONTENT_URI, WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS, byPkg).unique()
        val picks = read(PreviewPrograms.CONTENT_URI, PreviewPrograms.COLUMN_WEIGHT, byPkg).unique()
        val shelves = (next + picks).distinct().filter { it.app.pkg in dock }.groupBy { it.app.pkg }.mapValues { it.value.take(PER_APP) }
        // Tek bir uygulama satırı doldurmasın.
        val few = picks.groupBy { it.app.pkg }.flatMapTo(HashSet()) { it.value.take(3) }
        return Content((next + picks.filter { it in few }).distinct().take(MAX), shelves)
    }

    /** Uygulama başına en öndeki [PER_APP] içerik, [rank] sütununa göre büyükten küçüğe. */
    private fun read(uri: Uri, rank: String, apps: Map<String, AppEntry>): List<WatchEntry> {
        val columns = arrayOf(
            WatchNextPrograms.COLUMN_PACKAGE_NAME, WatchNextPrograms.COLUMN_TITLE, WatchNextPrograms.COLUMN_EPISODE_TITLE,
            WatchNextPrograms.COLUMN_SHORT_DESCRIPTION, WatchNextPrograms.COLUMN_POSTER_ART_URI, WatchNextPrograms.COLUMN_INTENT_URI,
            WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS, WatchNextPrograms.COLUMN_DURATION_MILLIS, rank,
        )
        val out = ArrayList<WatchEntry>()
        try {
            ctx.contentResolver.query(uri, columns, null, null, null)?.use { c ->
                // Bazı uygulamalar yüzlerce satır yazar. Önce yalnızca sıraya bak, içeriği gösterilecekler için oku.
                val rows = ArrayList<Pair<Long, Int>>()
                while (c.moveToNext() && rows.size < 2000) if (c.getString(0) in apps) rows += c.getLong(8) to c.position
                val count = HashMap<String, Int>()
                for ((_, at) in rows.sortedByDescending { it.first }) {
                    c.moveToPosition(at)
                    val n = count.getOrDefault(c.getString(0), 0)
                    if (n >= PER_APP) continue
                    out += entry(c, apps) ?: continue
                    count[c.getString(0)] = n + 1
                }
            }
        } catch (e: Exception) {
            // Sağlayıcı yok, izin kısıtlı ya da sütun desteklenmiyor.
        }
        return out
    }

    /**
     * İçeriği olmayan uygulamaya listesini doldurmasını söyler. Bunu normalde Google'ın ana ekranı yapar; onsuz TV'lerde
     * uygulamalar hiç doldurmayabilir. Uygulamanın sürecini başlattığı için uygulama başına bir kez çağrılmalı.
     */
    fun ask(pkg: String) = try {
        ctx.sendBroadcast(Intent(TvContract.ACTION_INITIALIZE_PROGRAMS).setPackage(pkg))
    } catch (e: Exception) {
        // Bu yazılımda yalnızca sisteme açık.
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
        if (w.thumb != null && w.file.exists()) return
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
        if (w.thumb != null && !w.file.exists()) return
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
        private const val PER_APP = 8
        private const val MAX_POSTER = 3 * 1024 * 1024

        fun allowed(ctx: Context) = ctx.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED

        /**
         * Bağlantıyı başka uygulama yazdığı için yalnızca o uygulamanın kendi ekranına gitmesine izin verilir;
         * aksi halde Eftv'nin yetkisiyle başka bir ekran açtırılabilirdi.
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
