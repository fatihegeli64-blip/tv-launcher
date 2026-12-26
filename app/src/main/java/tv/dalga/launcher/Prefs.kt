package tv.dalga.launcher

import android.content.Context

class Prefs(ctx: Context) {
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

    /** Korumanın öne geçtiği son TV açılışı. */
    var guardedBoot: Int
        get() = sp.getInt("guarded_boot", -1)
        set(v) = sp.edit().putInt("guarded_boot", v).apply()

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
