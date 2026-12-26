package tv.dalga.launcher

import android.content.Context

class Prefs(ctx: Context) {
    // Dosya adı uygulamanın eski adından kalma; değişirse kurulu cihazlarda ayarlar sıfırlanır.
    private val sp = ctx.getSharedPreferences("dalga", Context.MODE_PRIVATE)

    var palette: Palette
        get() = Palette.byId(sp.getString("theme", null))
        set(v) = sp.edit().putString("theme", v.id).apply()

    var motion: Boolean
        get() = sp.getBoolean("motion", true)
        set(v) = sp.edit().putBoolean("motion", v).apply()

    var cleanOnLaunch: Boolean
        get() = sp.getBoolean("clean_on_launch", false)
        set(v) = sp.edit().putBoolean("clean_on_launch", v).apply()

    var forYou: Boolean
        get() = sp.getBoolean("for_you", true)
        set(v) = sp.edit().putBoolean("for_you", v).apply()

    var ambient: Boolean
        get() = sp.getBoolean("ambient", true)
        set(v) = sp.edit().putBoolean("ambient", v).apply()

    /** Canlı TV ve HDMI girişleri ana ekranda bir satır olarak dursun mu? */
    var inputs: Boolean
        get() = sp.getBoolean("inputs", false)
        set(v) = sp.edit().putBoolean("inputs", v).apply()

    /** Korumanın öne geçtiği son TV açılışı ve o andaki sürüm. */
    var guardedBoot: Int
        get() = sp.getInt("guarded_boot", -1)
        set(v) = sp.edit().putInt("guarded_boot", v).apply()

    /** İçerik listesini doldurması bir kez istenmiş uygulamalar. */
    var asked: Set<String>
        get() = sp.getStringSet("asked", null).orEmpty()
        set(v) = sp.edit().putStringSet("asked", v).apply()

    /** Kullanıcının seçip kullandığı açma yolu: TV'deki ekranın adı ya da [Inputs.OWN]. */
    fun route(live: Boolean): String? = sp.getString(if (live) "route_live" else "route_port", null)

    fun setRoute(live: Boolean, v: String) = sp.edit().putString(if (live) "route_live" else "route_port", v).apply()

    /** Girişleri açma denemelerinin son satırları; "Giriş bilgileri" sayfasında görünür. */
    val trail: List<String>
        get() = sp.getString("trail", null)?.split('\n').orEmpty()

    fun note(text: String) = sp.edit().putString("trail", (trail + text.replace('\n', ' ')).takeLast(8).joinToString("\n")).apply()

    /** Canlı yayında en son izlenen kanalın adresi. */
    var lastChannel: String?
        get() = sp.getString("channel", null)
        set(v) = sp.edit().putString("channel", v).apply()

    /** Son çökmelerin zamanları. Süreç kapanmak üzereyken yazıldığı için diske hemen işlenir. */
    var crashes: List<Long>
        get() = sp.getString("crashes", null).orEmpty().split(',').mapNotNull(String::toLongOrNull)
        set(v) { sp.edit().putString("crashes", v.joinToString(",")).commit() }

    /** Üst üste çökme yüzünden Ana Ekran tuşu TV'ye bırakıldı ve kullanıcıya henüz söylenmedi. */
    var steppedAside: Boolean
        get() = sp.getBoolean("stepped_aside", false)
        set(v) { sp.edit().putBoolean("stepped_aside", v).commit() }

    /** Ana ekrandaki paketler, sırasıyla. Hiç kurulmadıysa null. */
    var dock: List<String>?
        get() = sp.getString("dock", null)?.split('\n')?.filter { it.isNotEmpty() }
        set(v) = sp.edit().putString("dock", v.orEmpty().joinToString("\n")).apply()

    var hidden: Set<String>
        get() = sp.getStringSet("hidden", null).orEmpty().toSet()
        set(v) = sp.edit().putStringSet("hidden", v).apply()

    fun lastOpened(pkg: String) = sp.getLong("opened:$pkg", 0L)

    fun markOpened(pkg: String, at: Long) = sp.edit().putLong("opened:$pkg", at).apply()
}
