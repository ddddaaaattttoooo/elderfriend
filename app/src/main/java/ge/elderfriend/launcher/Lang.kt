package ge.elderfriend.launcher

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import java.util.Locale

/** The language Elderfriend shows: the phone's own, or the one the family picked. */
object Lang {
    /** Every values-xx folder. Used to list the choices, so add a new translation here too. */
    private val TAGS = listOf(
        "af", "ar", "az", "bg", "bn", "cs", "da", "de", "el", "en", "es", "fa", "fi", "fil", "fr", "he", "hi", "hr", "hu",
        "hy", "id", "it", "ja", "ka", "kk", "ko", "ms", "nb", "nl", "pl", "pt", "ro", "ru", "sk", "sq", "sr", "sv", "sw",
        "th", "tr", "uk", "ur", "vi", "zh-Hans", "zh-Hant"
    )

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    /** Empty = same as the phone. */
    fun chosen(ctx: Context): String = prefs(ctx).getString("language", "").orEmpty()

    fun choose(ctx: Context, tag: String) {
        prefs(ctx).edit().putString("language", tag).apply()
        Speech.stop()  // the voice was set up for the old language
    }

    /** Each language in its own name, so people find theirs whatever the phone is set to. */
    fun name(tag: String): String {
        val locale = Locale.forLanguageTag(tag)
        return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
    }

    fun all(): List<String> = TAGS.sortedWith(compareBy(java.text.Collator.getInstance(Locale.ROOT)) { name(it) })

    /** Texts in the chosen language for code that isn't a screen (services, notifications). */
    fun texts(ctx: Context): Context = chosen(ctx).ifEmpty { null }?.let { tag ->
        ctx.createConfigurationContext(Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(tag)) })
    } ?: ctx

    /** The locale of the texts on screen, with the phone's own region when the language is the same. */
    fun shown(ctx: Context): Locale {
        val texts = Locale.forLanguageTag(ctx.getString(R.string.speech_lang))
        val phone = Resources.getSystem().configuration.locales[0]
        return if (phone.language == texts.language && chosen(ctx).isEmpty()) phone else texts
    }
}

/** Every screen: shows the chosen language, and redraws when it was changed on another screen. */
abstract class ElderActivity : Activity() {
    private var language = ""

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        language = Lang.chosen(base)
        if (language.isNotEmpty()) applyOverrideConfiguration(Configuration().apply {
            fontScale = 0f  // 0 = leave the phone's text size alone
            setLocale(Locale.forLanguageTag(this@ElderActivity.language))
        })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Locale.setDefault(Lang.shown(this))  // day names and times follow the texts
        super.onCreate(savedInstanceState)
    }

    /** Without a status bar the page starts at the very top: keep it clear of the camera hole. */
    override fun onContentChanged() {
        super.onContentChanged()
        if (window.attributes.flags and android.view.WindowManager.LayoutParams.FLAG_FULLSCREEN == 0) return
        val content = findViewById<android.view.View>(android.R.id.content)
        content.setOnApplyWindowInsetsListener { v, insets ->
            v.setPadding(0, insets.displayCutout?.safeInsetTop ?: 0, 0, 0)
            insets
        }
        content.requestApplyInsets()
    }

    override fun onResume() {
        super.onResume()
        Locale.setDefault(Lang.shown(this))
        if (language != Lang.chosen(this)) recreate()
    }
}
