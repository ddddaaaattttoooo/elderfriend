package ge.elderfriend.launcher

import android.content.Context
import android.speech.tts.TextToSpeech

/** Reads button names out loud when the caregiver turned it on. Uses the phone's own voice, offline. */
object Speech {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun enabled(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).getBoolean("read_aloud", false)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).edit().putBoolean("read_aloud", on).apply()
    }

    fun say(ctx: Context, text: String) {
        if (!enabled(ctx)) return
        val engine = tts
        if (engine != null && ready) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ef")
            return
        }
        pending = text
        if (engine == null) {
            val app = ctx.applicationContext
            tts = TextToSpeech(app) { status ->
                // Speak in the language Elderfriend shows; stay silent if the phone has no voice for it
                // (better than reading Georgian text with a Russian or English voice).
                val locale = java.util.Locale(app.getString(R.string.speech_lang))
                ready = status == TextToSpeech.SUCCESS &&
                    (tts?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE
                if (ready) pending?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "ef") }
                pending = null
            }
        }
    }
}
