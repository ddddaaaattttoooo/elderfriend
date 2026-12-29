package ge.elderfriend.launcher

import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.speech.RecognizerIntent
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout

/** One conversation in big text: read it, hear it, and answer with a ready answer, by talking or by typing. */
class MessageActivity : ElderActivity() {
    private enum class Mode { READ, ANSWER, TYPE }

    private var address = ""
    private var spam = false
    private var mode = Mode.READ
    private var original = false
    private var draft = ""
    private var thread: Sms.Thread? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = load()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        open(intent)
        savedInstanceState?.let {
            mode = Mode.values()[it.getInt("mode")]
            draft = it.getString("draft").orEmpty()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        open(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("mode", mode.ordinal)
        outState.putString("draft", draft)
    }

    private fun open(intent: Intent) {
        // from Elderfriend, or "smsto:555…" from another app
        val link = intent.data?.schemeSpecificPart.orEmpty()
        address = intent.getStringExtra(EXTRA_ADDRESS) ?: link.substringBefore('?').split(',', ';')[0].trim()
        spam = intent.getBooleanExtra(MessagesActivity.EXTRA_SPAM, false)
        draft = intent.getStringExtra("sms_body") ?: intent.getStringExtra(Intent.EXTRA_TEXT)
            ?: android.net.Uri.parse("x://x?" + link.substringAfter('?', "")).getQueryParameter("body").orEmpty()
        mode = if (draft.isNotEmpty()) Mode.TYPE else if (intent.getBooleanExtra(EXTRA_ANSWER, false)) Mode.ANSWER else Mode.READ
        original = false
        thread = null
        if (address.isEmpty()) finish()
    }

    override fun onResume() {
        super.onResume()
        try { contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer) } catch (e: SecurityException) { /* not allowed yet */ }
        load()
    }

    override fun onPause() {
        super.onPause()
        contentResolver.unregisterContentObserver(observer)
        Speech.hush()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() = when {
        mode == Mode.TYPE -> go(Mode.ANSWER)
        mode == Mode.ANSWER && thread?.messages?.isNotEmpty() == true -> go(Mode.READ)
        else -> super.onBackPressed()
    }

    private fun go(to: Mode) {
        mode = to
        show()
    }

    private fun load() {
        val who = address
        kotlin.concurrent.thread {
            val now = Sms.thread(this, who, spam)
            Sms.markRead(this, now)
            SmsNotice.clear(this, now.key)
            runOnUiThread {
                if (isFinishing || isDestroyed || who != address) return@runOnUiThread
                val changed = now.messages.map { it.copy(unread = false) } != thread?.messages?.map { it.copy(unread = false) }
                thread = now
                if (now.messages.isEmpty() && mode == Mode.READ) mode = Mode.ANSWER
                if (changed && mode != Mode.TYPE || !built) show()  // never while someone is typing
            }
        }
    }

    private var built = false

    private fun show() {
        val t = thread ?: return
        built = true
        when (mode) {
            Mode.READ -> showRead(t)
            Mode.ANSWER -> showAnswer(t)
            Mode.TYPE -> showType(t)
        }
    }

    private fun header(t: Sms.Thread): View = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, 0, Ui.dp(context, 8))
        addView(Ui.avatar(context, t.title, null, 60), LinearLayout.LayoutParams(Ui.dp(context, 60), Ui.dp(context, 60)))
        addView(Ui.title(context, t.title).apply { maxLines = 2; setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 8), 0) },
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (!Sms.isService(t.address)) addView(ImageView(context).apply {
            setImageResource(R.drawable.ic_tile_call)
            setColorFilter(Color.WHITE)
            background = Ui.pressable(context, Ui.GREEN)
            val p = Ui.dp(context, 14)
            setPadding(p, p, p, p)
            contentDescription = getString(R.string.tile_call)
            setOnClickListener {
                Ui.confirm(this@MessageActivity, getString(R.string.call_question, t.title), t.address, who = t.title) { Apps.call(this@MessageActivity, t.address) }
            }
        }, LinearLayout.LayoutParams(Ui.dp(context, 72), Ui.dp(context, 64)))
    }

    private fun page(t: Sms.Thread, body: View, vararg buttons: View?) {
        val page = Ui.page(this, null, body, *buttons.filterNotNull().toTypedArray())
        page.addView(header(t), 0, Ui.matchWrap())
        setContentView(page)
    }

    private fun small(label: Int, onClick: () -> Unit) = Ui.bigButton(this, getString(label), Ui.CARD, 21f, 60, onClick)

    private fun text(m: Sms.Message) = if (original) m.body else shown(this, m)

    private fun showRead(t: Sms.Thread) {
        val service = Sms.isService(t.address)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var converted = false
        for (m in t.messages.take(100).asReversed()) {
            val text = text(m)
            if (text != m.body) converted = true
            val mine = !m.incoming
            val color = if (mine) Ui.GREEN else Ui.CARD
            list.addView(Ui.text(this, text, 25f, Ui.onColor(color)).apply {
                gravity = Gravity.START
                textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                background = Ui.outlined(context, color)
                val p = Ui.dp(context, 14)
                setPadding(p, Ui.dp(context, 10), p, Ui.dp(context, 10))
                maxWidth = (resources.displayMetrics.widthPixels * 0.84f).toInt()
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).also {
                it.gravity = if (mine) Gravity.END else Gravity.START
                it.topMargin = Ui.dp(this, 10)
            })
            list.addView(Ui.text(this, if (m.failed) getString(R.string.not_sent) else Ui.whenText(this, m.date), 17f, if (m.failed) Ui.RED else Ui.SOFT, m.failed).apply {
                gravity = if (mine) Gravity.END else Gravity.START
                setPadding(Ui.dp(context, 8), Ui.dp(context, 2), Ui.dp(context, 8), 0)
            }, Ui.matchWrap())
            if (m.incoming && t.name == null && Sms.hasLink(m.body)) list.addView(Ui.text(this, getString(R.string.link_warning), 20f, Color.WHITE, true).apply {
                gravity = Gravity.START
                background = Ui.outlined(context, Ui.RED)
                val p = Ui.dp(context, 14)
                setPadding(p, p, p, p)
            }, Ui.matchWrap(8, this))
        }
        if (converted) list.addView(small(R.string.show_original) { original = true; show() }, Ui.matchWrap(12, this))
        if (t.name == null && t.messages.any { it.incoming }) list.addView(small(if (spam) R.string.not_spam else R.string.move_spam) {
            Sms.markSpam(this, t.address, !spam)
            finish()
        }, Ui.matchWrap(12, this))
        val scroll = Ui.scroll(this, list)
        val newest = t.messages.firstOrNull { it.incoming }
        page(t, scroll,
            if (newest == null) null else Ui.bigButton(this, getString(R.string.read_to_me), Ui.CARD, 25f, 72) { read(t) }.apply {
                val size = Ui.dp(context, 32)
                setCompoundDrawablesRelative(getDrawable(R.drawable.ic_speaker)?.apply { mutate(); setTint(Ui.INK); setBounds(0, 0, size, size) }, null, null, null)
            },
            if (service || spam) null else Ui.bigButton(this, getString(R.string.reply), Ui.GREEN, 30f, 92) { go(Mode.ANSWER) },
            if (spam) Ui.bigButton(this, getString(R.string.back), Ui.INK, 28f, 76) { finish() } else Ui.bigButton(this, getString(R.string.home), Ui.INK, 28f, 76) { home() })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun home() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    /** Reads what they wrote since the last answer. */
    private fun read(t: Sms.Thread) {
        val new = t.messages.takeWhile { it.incoming }.ifEmpty { listOf(t.messages.first { it.incoming }) }.take(5).asReversed()
        val words = new.joinToString(". ") { Sms.spoken(text(it)) }
        Speech.read(this, words) { runOnUiThread { if (!isFinishing) Ui.info(this, getString(R.string.no_voice)) } }
    }

    private fun showAnswer(t: Sms.Thread) {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        t.messages.firstOrNull { it.incoming }?.let { body.addView(Ui.note(this, text(it)).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; textSize = 21f * Ui.scale(context) }) }
        val ready = listOf(R.string.yes, R.string.no, R.string.reply_fine, R.string.reply_thanks, R.string.reply_call, R.string.reply_later)
        for (pair in ready.chunked(2)) body.addView(LinearLayout(this).apply {
            for (label in pair) addView(Ui.bigButton(context, getString(label), Ui.CARD, 23f, 76) { confirm(t, getString(label)) },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).also { val m = Ui.dp(context, 5); it.setMargins(m, m, m, m) })
        }, Ui.matchWrap())
        val listen = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Lang.shown(this).toLanguageTag())
        val canTalk = packageManager.resolveActivity(listen, 0) != null
        page(t, Ui.scroll(this, body),
            if (!canTalk) null else Ui.bigButton(this, getString(R.string.talk), Ui.GREEN, 30f, 92) {
                @Suppress("DEPRECATION")
                try { startActivityForResult(listen, TALK) } catch (e: Exception) { Ui.info(this, getString(R.string.unknown)) }
            },
            Ui.bigButton(this, getString(R.string.type), if (canTalk) Ui.CARD else Ui.GREEN, 25f, 72) { go(Mode.TYPE) },
            @Suppress("DEPRECATION") Ui.bigButton(this, getString(R.string.back), Ui.CARD, 25f, 68) { onBackPressed() })
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val said = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        val t = thread
        if (requestCode == TALK && resultCode == RESULT_OK && !said.isNullOrBlank() && t != null) confirm(t, said)
        else if (requestCode == CallSettings.REQUEST) CallSettings.onResult(this, requestCode)
    }

    private fun showType(t: Sms.Thread) {
        val input = EditText(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 27f * Ui.scale(context))
            setTextColor(Ui.INK)
            background = Ui.outlined(context, Ui.CARD)
            gravity = Gravity.TOP or Gravity.START
            val p = Ui.dp(context, 16)
            setPadding(p, p, p, p)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
            filters = arrayOf(android.text.InputFilter.LengthFilter(600))
            setText(draft)
            setSelection(text.length)
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable) { draft = s.toString() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            })
        }
        // side by side: the keyboard leaves little room
        val buttons = LinearLayout(this).apply {
            fun half(v: View) = addView(v, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).also { val m = Ui.dp(context, 4); it.setMargins(m, 0, m, 0) })
            half(Ui.bigButton(context, getString(R.string.back), Ui.CARD, 24f, 72) { go(Mode.ANSWER) })
            half(Ui.bigButton(context, getString(R.string.send), Ui.GREEN, 26f, 72) { if (draft.isNotBlank()) confirm(t, draft.trim()) })
        }
        page(t, input, buttons)
        input.requestFocus()
        input.post { getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(input, 0) }
    }

    /** Always asks first, so a shaky tap sends nothing. */
    private fun confirm(t: Sms.Thread, message: String) {
        if (!Sms.isApp(this)) return CallSettings.askForSms(this)  // came from another app's "send a message"
        Ui.confirm(this, getString(R.string.send_question, t.title), if (t.name == null) message else "${t.address}\n\n$message", who = t.title) {
            draft = ""
            mode = Mode.READ
            getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(window.decorView.windowToken, 0)
            val sim = t.messages.firstOrNull { it.incoming && it.sim >= 0 }?.sim ?: -1
            val ok = Sms.send(this, t.address, message, sim)
            load()
            show()
            if (!ok) Ui.info(this, getString(R.string.not_sent))
        }
    }

    companion object {
        const val EXTRA_ADDRESS = "address"
        const val EXTRA_ANSWER = "answer"
        private const val TALK = 60

        /** The text as shown: Georgian in Latin letters becomes Georgian when Elderfriend is in Georgian. */
        fun shown(ctx: Context, address: String, body: String): String =
            if (ctx.getString(R.string.speech_lang) != "ka") body
            else Georgian.fromLatin(body, Sms.isService(address)) ?: body

        fun shown(ctx: Context, m: Sms.Message): String = if (m.incoming) shown(ctx, m.address, m.body) else m.body
    }
}
