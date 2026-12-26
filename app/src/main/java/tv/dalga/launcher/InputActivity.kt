package tv.dalga.launcher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.media.tv.TvContentRating
import android.media.tv.TvInputManager
import android.media.tv.TvView
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

/**
 * HDMI, AV ya da canlı yayını Eftv'nin içinde gösterir; TV'nin kendi uygulaması bu istekleri kabul etmediğinde açılır.
 * Görüntüyü üreticinin giriş servisi doğrudan ekrana çizer, Eftv'nin belleğinden geçmez.
 */
class InputActivity : Activity() {
    private lateinit var tv: TvView
    private lateinit var note: TextView
    private lateinit var label: String
    private lateinit var ids: List<String>
    private val prefs by lazy { Prefs(this) }

    private var channels = emptyList<Channel>()
    private var at = 0
    private var digits = ""

    /** Görüntü en az bir kez geldi. */
    private var seen = false
    private var lastReason = -1

    private val hide = Runnable { note.animate().alpha(0f).setDuration(200) }
    private val late = Runnable {
        if (!seen) {
            if (lastReason < 0) prefs.note("$label|Eftv: ${channels.getOrNull(at)?.number.orEmpty()} no answer")
            say(getString(R.string.live_no_picture), 7000)
        }
    }
    private val jump = Runnable {
        val i = channels.indexOfFirst { it.number == digits }
        digits = ""
        if (i >= 0) tune(i) else say(getString(R.string.live_no_channel), NOTE_MS)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        label = intent.getStringExtra(LABEL).orEmpty()
        ids = intent.getStringArrayListExtra(IDS).orEmpty()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION

        val u = resources.displayMetrics.widthPixels / 960f
        val pal = prefs.palette
        tv = TvView(this).apply { setCallback(events) }
        note = TextView(this).apply {
            typeface = resources.getFont(R.font.body_bold)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * u)
            setTextColor(pal.onFocus)
            background = GradientDrawable().apply { setColor(pal.focus); cornerRadius = 40 * u }
            setPadding((22 * u).toInt(), (11 * u).toInt(), (22 * u).toInt(), (12 * u).toInt())
            alpha = 0f
        }
        setContentView(FrameLayout(this).apply {
            addView(tv, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(note, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                bottomMargin = (34 * u).toInt()
            })
        })
        tv.requestFocus()
    }

    override fun onStart() {
        super.onStart()
        val uri = intent.data
        if (uri != null) {
            tune(ids.first(), uri)
            say(label, 0)
            return
        }
        say(label, 0)
        Work.io.execute {
            val found = Inputs.channels(this, ids)
            Work.main.post {
                if (isDestroyed) return@post
                channels = found
                val last = prefs.lastChannel
                prefs.note("$label|Eftv: ${found.size} #")
                if (found.isEmpty()) fail() else tune(found.indexOfFirst { it.uri.toString() == last }.coerceAtLeast(0))
            }
        }
    }

    override fun onStop() {
        // Tuner ve HDMI aynı anda tek uygulamada açık olabilir.
        tv.reset()
        for (r in listOf(hide, late, jump)) note.removeCallbacks(r)
        super.onStop()
    }

    private fun tune(i: Int) {
        at = i
        val c = channels[i]
        prefs.lastChannel = c.uri.toString()
        tune(c.inputId, c.uri)
        say(name(c), NOTE_MS)
    }

    private fun name(c: Channel) = "${c.number}  ${c.name}".trim()

    private fun tune(id: String, uri: Uri) {
        note.removeCallbacks(late)
        note.postDelayed(late, LATE_MS)
        try {
            tv.tune(id, uri)
        } catch (e: Exception) {
            // Üretici servisi girişi başka uygulamalara kapatmış olabilir.
            prefs.note("$label|Eftv: ${e.javaClass.simpleName}")
            fail()
        }
    }

    /** [ms] 0 ise yazı yenisi gelene kadar kalır. */
    private fun say(text: String, ms: Long) {
        note.removeCallbacks(hide)
        note.animate().cancel()
        note.text = text
        note.alpha = 1f
        if (ms > 0) note.postDelayed(hide, ms)
    }

    private fun fail(result: Int = RESULT_FAILED) {
        if (isFinishing) return
        setResult(result)
        finish()
    }

    private val events = object : TvView.TvInputCallback() {
        override fun onConnectionFailed(inputId: String) { prefs.note("$label|Eftv: connection failed"); fail() }
        override fun onDisconnected(inputId: String) { prefs.note("$label|Eftv: disconnected"); fail() }

        override fun onVideoAvailable(inputId: String) {
            if (!seen) prefs.note("$label|Eftv: OK")
            seen = true
            setResult(RESULT_OK)
            note.removeCallbacks(late)
            say(channels.getOrNull(at)?.let(::name) ?: label, NOTE_MS)
        }

        override fun onVideoUnavailable(inputId: String, reason: Int) {
            val text = when (reason) {
                TvInputManager.VIDEO_UNAVAILABLE_REASON_TUNING, TvInputManager.VIDEO_UNAVAILABLE_REASON_BUFFERING -> return
                TvInputManager.VIDEO_UNAVAILABLE_REASON_AUDIO_ONLY -> { seen = true; R.string.live_audio }
                TvInputManager.VIDEO_UNAVAILABLE_REASON_WEAK_SIGNAL -> R.string.live_weak
                else -> R.string.live_no_signal
            }
            if (reason != lastReason) prefs.note("$label|Eftv: ${channels.getOrNull(at)?.number.orEmpty()} no video, $reason")
            lastReason = reason
            say("${channels.getOrNull(at)?.let(::name) ?: label} · ${getString(text)}", 0)
        }

        override fun onContentBlocked(inputId: String, rating: TvContentRating) = say(getString(R.string.live_blocked), 0)
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        val down = e.action == KeyEvent.ACTION_DOWN
        val step = when (e.keyCode) {
            KeyEvent.KEYCODE_BACK -> {
                if (e.action == KeyEvent.ACTION_UP && !e.isCanceled) finish()
                return true
            }
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_DPAD_UP -> 1
            KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DPAD_DOWN -> -1
            else -> 0
        }
        // Görüntü yokken Tamam, girişi açmanın diğer yollarını gösterir.
        if (!seen && e.keyCode in OK) {
            if (down && e.repeatCount == 0) fail(RESULT_ASKED)
            return true
        }
        // HDMI'de tuşlar bağlı cihazındır (CEC).
        if (channels.isEmpty()) return super.dispatchKeyEvent(e)
        val digit = e.keyCode - KeyEvent.KEYCODE_0
        when {
            step != 0 -> if (down) tune(Math.floorMod(at + step, channels.size))
            digit in 0..9 -> if (down && e.repeatCount == 0) {
                digits = (digits + digit).takeLast(4)
                say(digits, 0)
                note.removeCallbacks(jump)
                note.postDelayed(jump, 1400)
            }
            e.keyCode in OK -> if (down && e.repeatCount == 0) say(name(channels[at]), NOTE_MS)
            else -> return super.dispatchKeyEvent(e)
        }
        return true
    }

    companion object {
        /** Giriş hiç açılmadı. */
        const val RESULT_FAILED = RESULT_FIRST_USER

        /** Görüntü gelmedi, kullanıcı diğer yolları istedi. */
        const val RESULT_ASKED = RESULT_FIRST_USER + 1
        private const val LABEL = "label"
        private const val IDS = "ids"
        private const val NOTE_MS = 3500L
        private const val LATE_MS = 9000L
        private val OK = intArrayOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)

        fun intent(ctx: Context, i: InputEntry): Intent = Intent(ctx, InputActivity::class.java)
            .setData(i.uri).putExtra(LABEL, i.label).putStringArrayListExtra(IDS, ArrayList(i.ids))
    }
}
