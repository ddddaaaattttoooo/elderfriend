package ge.elderfriend.launcher

import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.widget.LinearLayout

/** Everyone who wrote, newest first; new messages are green. Spam waits in its own list at the bottom. */
class MessagesActivity : ElderActivity() {
    private val spam by lazy { intent.getBooleanExtra(EXTRA_SPAM, false) }
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = load()
    }

    override fun onResume() {
        super.onResume()
        try { contentResolver.registerContentObserver(Telephony.Sms.CONTENT_URI, true, observer) } catch (e: SecurityException) { /* not allowed yet */ }
        load()
    }

    override fun onPause() {
        super.onPause()
        contentResolver.unregisterContentObserver(observer)
    }

    private fun load() {
        kotlin.concurrent.thread {
            val threads = Sms.threads(this, spam)
            val spamCount = if (spam) 0 else Sms.threads(this, true).size
            runOnUiThread { if (!isFinishing && !isDestroyed) show(threads, spamCount) }
        }
    }

    private fun show(threads: List<Sms.Thread>, spamCount: Int) {
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun add(row: android.view.View) = rows.addView(row, Ui.matchWrap().also { it.bottomMargin = Ui.dp(this, 10) })
        if (threads.isEmpty()) add(Ui.text(this, getString(R.string.no_messages), 28f, Ui.INK, true).apply { setPadding(0, Ui.dp(context, 40), 0, Ui.dp(context, 40)) })
        for (t in threads) {
            val last = t.messages[0]
            val text = if (last.failed) getString(R.string.not_sent) else MessageActivity.shown(this, last)
            add(Ui.person(this, t.title, Ui.whenText(this, last.date) + " · " + text.replace('\n', ' '),
                if (last.failed) Ui.RED else if (t.unread) Ui.GREEN else Ui.SOFT) {
                startActivity(Intent(this, MessageActivity::class.java)
                    .putExtra(MessageActivity.EXTRA_ADDRESS, t.address).putExtra(EXTRA_SPAM, spam))
            })
        }
        if (spamCount > 0) add(Ui.group(this, listOf(Ui.row(this, getString(R.string.spam), "$spamCount ›") {
            startActivity(Intent(this, MessagesActivity::class.java).putExtra(EXTRA_SPAM, true))
        })))
        val write = if (spam) null else Ui.bigButton(this, getString(R.string.write_message), Ui.GREEN, 27f, 88) {
            startActivity(Intent(this, ContactsActivity::class.java).putExtra(ContactsActivity.EXTRA_WRITE, true))
        }
        val old = scroll?.scrollY ?: 0
        val list = Ui.scroll(this, rows)
        scroll = list
        setContentView(Ui.page(this, getString(if (spam) R.string.spam else R.string.tile_messages), list,
            *listOfNotNull(write, if (spam) Ui.bigButton(this, getString(R.string.back), Ui.INK, 28f, 80) { finish() } else Ui.homeButton(this)).toTypedArray()))
        list.post { list.scrollTo(0, old) }
    }

    private var scroll: android.widget.ScrollView? = null

    companion object { const val EXTRA_SPAM = "spam" }
}
