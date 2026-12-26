package tv.dalga.launcher

/**
 * Bir tema. Zemin renkleri buradan, sıcaklık ise odaktaki uygulamanın kendi renklerinden gelir
 * (bkz. [BackdropPainter]).
 */
class Palette(
    val id: String,
    val nameRes: Int,
    /** Ekranın üstü. */
    val high: Int,
    /** Ekranın altı ve en öndeki dalga. */
    val low: Int,
    /** Arkadaki dalgaların rengi. */
    val wave: Int,
    /** Odak halkası, dolu haplar ve seçili satırlar. */
    val focus: Int,
    /** Odak renginin üstündeki yazı ve ikonlar. */
    val onFocus: Int,
    val accent: Int,
    val text: Int,
    val muted: Int,
    val panel: Int,
) {
    /** Fotoğrafın üstünde soluk yazılar okunsun diye bir ton açılır. */
    fun on(w: Wallpaper) = if (w.photo == 0) this else
        Palette(id, nameRes, high, low, wave, focus, onFocus, accent, text, ArtRenderer.mix(muted, text, 0.6f), panel)

    companion object {
        val all = listOf(
            Palette(
                "deep", R.string.theme_deep,
                high = 0xFF0C2B36.toInt(), low = 0xFF041017.toInt(), wave = 0xFF17505C.toInt(),
                focus = 0xFFF4E9D4.toInt(), onFocus = 0xFF0A222B.toInt(), accent = 0xFF6FD0C5.toInt(),
                text = 0xFFF3F1EA.toInt(), muted = 0xFF9DB4B8.toInt(), panel = 0xFF0A222B.toInt(),
            ),
            Palette(
                "ember", R.string.theme_ember,
                high = 0xFF3A1712.toInt(), low = 0xFF140705.toInt(), wave = 0xFF7A2F1C.toInt(),
                focus = 0xFFFFE6CF.toInt(), onFocus = 0xFF331410.toInt(), accent = 0xFFFF9A62.toInt(),
                text = 0xFFFAEFE8.toInt(), muted = 0xFFC7A498.toInt(), panel = 0xFF2A100C.toInt(),
            ),
            Palette(
                "moss", R.string.theme_moss,
                high = 0xFF1F2F1C.toInt(), low = 0xFF090F08.toInt(), wave = 0xFF44602F.toInt(),
                focus = 0xFFF1EFCB.toInt(), onFocus = 0xFF18240F.toInt(), accent = 0xFFBFDC6B.toInt(),
                text = 0xFFF2F4E8.toInt(), muted = 0xFFA9B79B.toInt(), panel = 0xFF172213.toInt(),
            ),
            Palette(
                "night", R.string.theme_night,
                high = 0xFF101214.toInt(), low = 0xFF000000.toInt(), wave = 0xFF24292E.toInt(),
                focus = 0xFFECECEC.toInt(), onFocus = 0xFF111315.toInt(), accent = 0xFFB9C4CF.toInt(),
                text = 0xFFEDEDED.toInt(), muted = 0xFF8D949B.toInt(), panel = 0xFF121417.toInt(),
            ),
        )

        fun byId(id: String?) = all.firstOrNull { it.id == id } ?: all[0]
    }
}
