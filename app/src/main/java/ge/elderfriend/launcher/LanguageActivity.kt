package ge.elderfriend.launcher

import android.os.Bundle

/** One tap picks the language and goes back. */
class LanguageActivity : ElderActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val chosen = Lang.chosen(this)
        val rows = (listOf("") + Lang.all()).map { tag ->
            val name = if (tag.isEmpty()) getString(R.string.language_phone) else Lang.name(tag)
            Ui.row(this, name, if (tag == chosen) "✓" else null) {
                Lang.choose(this, tag)
                finish()
            }
        }
        val back = Ui.bigButton(this, getString(R.string.back), Ui.CARD, 24f, 64) { finish() }
        setContentView(Ui.page(this, getString(R.string.language), Ui.scroll(this, Ui.group(this, rows)), back))
    }
}
