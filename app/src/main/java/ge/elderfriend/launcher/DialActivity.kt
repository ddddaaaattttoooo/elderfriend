package ge.elderfriend.launcher

import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.concurrent.thread

/** A big keypad that shows whose number it is. A tel: link only fills the number in; calling takes a tap. */
class DialActivity : ElderActivity() {
    private var number = ""
    private lateinit var numberView: TextView
    private lateinit var nameView: TextView
    private lateinit var addButton: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        number = savedInstanceState?.getString("number") ?: fromLink(intent)
        numberView = Ui.text(this, "", 38f, Ui.INK, true).apply {
            maxLines = 1
            textDirection = View.TEXT_DIRECTION_LTR
            gravity = Gravity.CENTER
            setAutoSizeTextTypeUniformWithConfiguration(18, 38, 1, TypedValue.COMPLEX_UNIT_SP)
        }
        nameView = Ui.text(this, "", 24f, Ui.GREEN, true).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        addButton = Ui.bigButton(this, getString(R.string.add_contact), Ui.CARD, 22f, 54) {
            startActivity(Intent(this, AddContactActivity::class.java).putExtra(AddContactActivity.EXTRA_NUMBER, number))
        }
        // the name and the button share one place, so the keys never move under the finger
        val who = FrameLayout(this).apply {
            addView(nameView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(addButton, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        val delete = Ui.bigButton(this, "⌫", Ui.CARD, 30f, 64) { type(number.dropLast(1)) }.apply {
            contentDescription = getString(R.string.delete)
            setOnLongClickListener { type(""); true }
        }
        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(numberView, LinearLayout.LayoutParams(0, Ui.dp(context, 64), 1f))
            addView(delete, LinearLayout.LayoutParams(Ui.dp(context, 84), Ui.dp(context, 64)))
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top, Ui.matchWrap())
            addView(who, LinearLayout.LayoutParams(MATCH_PARENT, Ui.dp(context, 58)).also {
                it.setMargins(Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 4), Ui.dp(context, 4))
            })
            addView(Ui.keypad(context) { key -> type(number + key) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        }
        setContentView(Ui.page(this, null, body,
            Ui.bigButton(this, getString(R.string.tile_call), Ui.GREEN, 32f, 92) { if (number.isNotEmpty()) Apps.call(this, number) },
            Ui.homeButton(this)))
    }

    /** Also after a contact was saved, to show its name. */
    override fun onResume() {
        super.onResume()
        type(number)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        type(fromLink(intent))
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("number", number)
    }

    private fun fromLink(intent: Intent?): String =
        intent?.data?.takeIf { it.scheme == "tel" }?.schemeSpecificPart.orEmpty().filter { it.isDigit() || it in "+*#" }

    private fun type(value: String) {
        number = value.take(30)
        numberView.text = number
        nameView.text = ""
        addButton.visibility = View.GONE
        val asked = number
        if (asked.length >= 3) thread {
            val name = People.name(this, asked)
            runOnUiThread {
                if (asked != number) return@runOnUiThread
                nameView.text = name.orEmpty()
                // codes like *100# and short numbers (112) are not people
                val person = asked.none { it in "*#" } && asked.count(Char::isDigit) >= 5
                addButton.visibility = if (name == null && person) View.VISIBLE else View.GONE
            }
        }
    }
}
