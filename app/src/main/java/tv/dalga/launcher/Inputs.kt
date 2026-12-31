package tv.dalga.launcher

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager

/**
 * Bir giriş kısayolu: etiket, ikon ve sırayla denenecek açılış yolları. [key] ayarlarda gizlenenleri eşler;
 * giriş silinip yeniden gelse de aynı kalsın diye kalıcıdır.
 */
class InputEntry(
    @JvmField val key: String,
    @JvmField val label: String,
    @JvmField val icon: Int,
    @JvmField val launch: List<Intent>,
)

/**
 * TV'nin canlı yayın ve HDMI/AV girişleri. Üretici bunları Android'e bildirmiyorsa liste boş kalır ve satır
 * hiç görünmez. Açma yolları sırayla denenir; TV yazılımı birini kabul etmezse bir sonraki denenir.
 */
object Inputs {
    /** WhaleOS'un canlı yayın uygulaması. */
    private const val WHALE = "com.zeasn.livetv"
    private val TV_APP = Regex("livetv|tvcenter|tvplayer|tvsource|dtv|atv\\b")

    /** Arka planda çağrılır. Gizleme ayarları uygulanmadan tüm girişleri döndürür. */
    fun load(ctx: Context): List<InputEntry> {
        val result = ArrayList<InputEntry>()
        live(ctx)?.let { result += it }
        result += ports(ctx)
        return result
    }

    // ---- Canlı TV ----

    private fun live(ctx: Context): InputEntry? {
        val intents = liveLaunch(ctx)
        if (intents.isEmpty()) return null
        return InputEntry("live", ctx.getString(R.string.input_live), R.drawable.ic_tv, intents)
    }

    /** Canlı yayını açmanın yolları, en olası önce. */
    private fun liveLaunch(ctx: Context): List<Intent> {
        val pm = ctx.packageManager
        val homes = AppRepository.otherHomes(ctx).mapTo(hashSetOf(ctx.packageName)) { it.packageName }
        val out = ArrayList<Intent>()
        // 1) TV'nin kendi yayın uygulamasını aç.
        for (pkg in listOf(WHALE) + tvPackages(ctx)) {
            if (pkg in homes) continue
            val main = pm.getLaunchIntentForPackage(pkg)
                ?: pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).setPackage(pkg), 0)
                    .firstOrNull { it.activityInfo.exported }
                    ?.let { Intent(Intent.ACTION_MAIN).setClassName(it.activityInfo.packageName, it.activityInfo.name) }
            main?.let { out += it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        }
        // 2) Kanal adresini üstlenen sistem uygulaması.
        val view = Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI)
        pm.queryIntentActivities(view, 0).map { it.activityInfo }
            .filter { it.exported && it.applicationInfo.isSystem && it.packageName !in homes }
            .forEach { out += Intent(view).setClassName(it.packageName, it.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return out.distinctBy { it.component?.flattenToShortString() ?: it.`package`.orEmpty() }
    }

    private fun tvPackages(ctx: Context): List<String> = try {
        ctx.packageManager.getInstalledApplications(0)
            .filter { it.isSystem && TV_APP.containsMatchIn(it.packageName) }
            .map { it.packageName }
    } catch (e: Exception) {
        emptyList()
    }

    // ---- HDMI / AV ----

    /** Girişi gösteren adres: ACTION_VIEW ile açılınca TV o girişe geçer. */
    private fun ports(ctx: Context): List<InputEntry> {
        val m = manager(ctx) ?: return emptyList()
        return try {
            m.tvInputList
                .filter { it.isPassthroughInput && it.parentId == null && !it.isHidden(ctx) }
                .map { it to name(ctx, it) }
                .sortedBy { it.second }
                .map { (info, label) ->
                    val uri = TvContract.buildChannelUriForPassthroughInput(info.id)
                    InputEntry(info.id, label, iconOf(info.type), listOf(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
                }
        } catch (e: Exception) {
            // Bazı üretici sürümlerinde TV servisi eksik ya da kısıtlı.
            emptyList()
        }
    }

    private fun iconOf(type: Int) = when (type) {
        TvInputInfo.TYPE_COMPOSITE, TvInputInfo.TYPE_SVIDEO, TvInputInfo.TYPE_SCART, TvInputInfo.TYPE_COMPONENT -> R.drawable.ic_av
        else -> R.drawable.ic_hdmi
    }

    private fun name(ctx: Context, info: TvInputInfo): String =
        (info.loadCustomLabel(ctx) ?: info.loadLabel(ctx))?.toString()?.trim().orEmpty().ifEmpty { "HDMI" }

    private fun manager(ctx: Context) = try {
        ctx.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
    } catch (e: Exception) {
        null
    }

    private val ApplicationInfo.isSystem get() = flags and ApplicationInfo.FLAG_SYSTEM != 0
}
