package tv.dalga.launcher

import android.content.Context

class Prefs(ctx: Context) {
    // Dosya adı uygulamanın eski adından kalma; değişirse kurulu cihazlarda ayarlar sıfırlanır.
    private val sp = ctx.getSharedPreferences("dalga", Context.MODE_PRIVATE)

    var palette: Palette
        get() = Palette.byId(sp.getString("theme", null))
        set(v) = sp.edit().putString("theme", v.id).apply()

    var wallpaper: Wallpaper
        get() = Wallpaper.byId(sp.getString("wallpaper", null))
        set(v) = sp.edit().putString("wallpaper", v.id).apply()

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

    /** HOME tuşu Eftv'yi açsın. Erişilebilirlik izni verilmeden etkisizdir. */
    var homeKey: Boolean
        get() = sp.getBoolean("home_key", false)
        set(v) = sp.edit().putBoolean("home_key", v).apply()

    /** TV gerçekten açılınca (tam kapanıp açılma / yeniden başlatma) Eftv bir kez öne gelsin. Uykudan uyanmada değil. */
    var openAtBoot: Boolean
        get() = sp.getBoolean("open_at_boot", false)
        set(v) = sp.edit().putBoolean("open_at_boot", v).apply()

    /** Eftv'nin kendiliğinden açıldığı son açılış (açılış sayacı). */
    var bootSeen: Int
        get() = sp.getInt("boot_seen", -1)
        set(v) = sp.edit().putInt("boot_seen", v).apply()

    /** Girişler satırı (Canlı TV, HDMI, AV) ana ekranda görünsün. */
    var inputRow: Boolean
        get() = sp.getBoolean("input_row", true)
        set(v) = sp.edit().putBoolean("input_row", v).apply()

    /** Kullanıcının satırdan gizlediği girişlerin anahtarları. */
    var hiddenInputs: Set<String>
        get() = sp.getStringSet("hidden_inputs", null).orEmpty().toSet()
        set(v) = sp.edit().putStringSet("hidden_inputs", v).apply()

    /** İçerik listesini doldurması bir kez istenmiş uygulamalar. */
    var asked: Set<String>
        get() = sp.getStringSet("asked", null).orEmpty()
        set(v) = sp.edit().putStringSet("asked", v).apply()

    /** Son çökmelerin zamanları. Süreç kapanmak üzereyken yazıldığı için diske hemen işlenir. */
    var crashes: List<Long>
        get() = sp.getString("crashes", null).orEmpty().split(',').mapNotNull(String::toLongOrNull)
        set(v) { sp.edit().putString("crashes", v.joinToString(",")).commit() }

    /** Eftv üst üste çöktü; sonraki açılışta içerik satırları kapalı kalsın. */
    var safeStart: Boolean
        get() = sp.getBoolean("safe_start", false)
        set(v) { sp.edit().putBoolean("safe_start", v).commit() }

    /** Ayarları en son düzenleyen sürüm. */
    val version: Int
        get() = sp.getInt("version", 0)

    /** Kaldırılan özelliklerin ayarlarını temizler; diğer tercihler aynen kalır. */
    fun upgrade() = sp.edit().apply {
        for (k in listOf("inputs", "route_live", "route_port", "trail", "channel", "guarded_boot", "stepped_aside")) remove(k)
        putInt("version", BuildConfig.VERSION_CODE)
    }.apply()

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
