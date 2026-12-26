package tv.dalga.launcher

import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager

class InputEntry(
    @JvmField val label: String,
    @JvmField val icon: Int,
    @JvmField val sub: String,
    @JvmField val intent: Intent,
)

/** TV'nin tuner ve HDMI girişleri. Üretici bunları Android'e bildirmiyorsa liste boş kalır ve satır hiç görünmez. */
class Inputs(private val ctx: Context, private val onChange: () -> Unit) {
    private val manager = try {
        ctx.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager
    } catch (e: Exception) {
        null
    }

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
            val tuner = infos.any { it.type == TvInputInfo.TYPE_TUNER }
            // CEC ile gelen cihaz, takılı olduğu HDMI girişinin altında ayrı bir giriş olarak bildirilir.
            val children = infos.filter { it.parentId != null }.associateBy { it.parentId }
            val result = ArrayList<InputEntry>()
            if (tuner) result += InputEntry(
                ctx.getString(R.string.input_live), R.drawable.ic_tv, ctx.getString(R.string.input_live_sub),
                Intent(Intent.ACTION_VIEW, TvContract.Channels.CONTENT_URI),
            )
            infos.filter { it.isPassthroughInput && it.parentId == null }
                .map { it to name(it) }
                .sortedBy { it.second }
                .mapTo(result) { (info, name) ->
                    val device = children[info.id]
                    val state = m.getInputState(info.id)
                    val status = ctx.getString(
                        when (state) {
                            TvInputManager.INPUT_STATE_CONNECTED -> R.string.input_connected
                            TvInputManager.INPUT_STATE_CONNECTED_STANDBY -> R.string.input_standby
                            else -> R.string.input_disconnected
                        },
                    )
                    InputEntry(
                        name, R.drawable.ic_hdmi, device?.let(::name) ?: status,
                        Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput((device ?: info).id)),
                    )
                }
            result
        } catch (e: Exception) {
            // Bazı üretici sürümlerinde TV servisi eksik ya da kısıtlı.
            emptyList()
        }
    }

    private fun name(info: TvInputInfo): String =
        (info.loadCustomLabel(ctx) ?: info.loadLabel(ctx))?.toString()?.trim().orEmpty().ifEmpty { "HDMI" }
}
