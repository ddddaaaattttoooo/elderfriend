package ge.elderfriend.launcher

import android.content.Context
import android.speech.tts.TextToSpeech

/** Reads button names out loud when the caregiver turned it on. Uses the phone's own voice, offline. */
object Speech {
    const val RHVOICE = "com.github.olga_yakovleva.rhvoice.android"
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null

    fun enabled(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).getBoolean("read_aloud", false)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).edit().putBoolean("read_aloud", on).apply()
    }

    fun stop() {
        tts?.shutdown()
        tts = null
        ready = false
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
            val lang = ctx.getString(R.string.speech_lang)  // from the screen: it knows the chosen language
            // Georgian: ask RHVoice by name, so the caregiver doesn't have to make it the phone's default voice.
            val engine = if (lang == "ka" && Apps.isInstalled(app, RHVOICE)) RHVOICE else null
            tts = TextToSpeech(app, { status ->
                // Speak in the language Elderfriend shows; stay silent if the phone has no voice for it
                // (better than reading Georgian text with a Russian or English voice).
                val locale = java.util.Locale.forLanguageTag(lang)
                ready = status == TextToSpeech.SUCCESS &&
                    (tts?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE
                if (ready) pending?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "ef") }
                else { tts?.shutdown(); tts = null }  // try again next time: a voice may be installed by then
                pending = null
            }, engine)
        }
    }
}
