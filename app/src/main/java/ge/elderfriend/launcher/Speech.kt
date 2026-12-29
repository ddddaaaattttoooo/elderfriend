package ge.elderfriend.launcher

import android.content.Context
import android.speech.tts.TextToSpeech

/** Reads button names out loud when the caregiver turned it on. Uses the phone's own voice, offline. */
object Speech {
    const val RHVOICE = "com.github.olga_yakovleva.rhvoice.android"
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var language = ""
    private var onNoVoice: (() -> Unit)? = null

    fun enabled(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).getBoolean("read_aloud", false)

    fun setEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences("elder", Context.MODE_PRIVATE).edit().putBoolean("read_aloud", on).apply()
    }

    /** Stops talking but keeps the voice ready. */
    fun hush() {
        pending = null
        tts?.stop()
    }

    fun stop() {
        tts?.shutdown()
        tts = null
        ready = false
    }

    fun say(ctx: Context, text: String) {
        // the language comes from the screen: it knows the chosen one
        if (enabled(ctx)) speak(ctx, text, ctx.getString(R.string.speech_lang), null)
    }

    /** Reads a message because someone asked, in the language it is written in. [noVoice] runs when the phone has none. */
    fun read(ctx: Context, text: String, noVoice: () -> Unit) {
        val own = ctx.getString(R.string.speech_lang)
        val lang = when {
            text.any { it in '\u10A0'..'\u10FF' } -> "ka"
            text.any { it in '\u0400'..'\u04FF' } -> if (own in listOf("uk", "bg", "sr", "kk")) own else "ru"
            text.any { it in 'a'..'z' } && own in listOf("ka", "ru", "uk", "bg", "sr", "kk", "hy", "el", "ar", "fa", "he", "iw", "ur") -> "en"
            else -> own
        }
        speak(ctx, text, lang, noVoice)
    }

    private fun speak(ctx: Context, text: String, lang: String, noVoice: (() -> Unit)?) {
        if (lang != language) stop()
        language = lang
        val engine = tts
        if (engine != null && ready) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ef")
            return
        }
        pending = text
        onNoVoice = noVoice
        if (engine == null) {
            val app = ctx.applicationContext
            // Georgian: ask RHVoice by name, so the caregiver doesn't have to make it the phone's default voice.
            val name = if (lang == "ka" && Apps.isInstalled(app, RHVOICE)) RHVOICE else null
            var mine: TextToSpeech? = null
            var failed = false
            mine = TextToSpeech(app, { status ->
                if (mine != null && mine !== tts) return@TextToSpeech  // replaced by another language meanwhile
                // Speak in the language of the text; stay silent if the phone has no voice for it
                // (better than reading Georgian text with a Russian or English voice).
                val locale = java.util.Locale.forLanguageTag(lang)
                ready = status == TextToSpeech.SUCCESS &&
                    (tts?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED) >= TextToSpeech.LANG_AVAILABLE
                if (ready) pending?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "ef") }
                else { tts?.shutdown(); tts = null; failed = true; if (pending != null) onNoVoice?.invoke() }  // try again next time: a voice may be installed by then
                pending = null
                onNoVoice = null
            }, name)
            tts = if (failed) null else mine  // it may have failed at once
        }
    }
}
