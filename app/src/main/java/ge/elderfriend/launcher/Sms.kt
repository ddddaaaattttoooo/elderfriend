package ge.elderfriend.launcher

import android.app.PendingIntent
import android.app.role.RoleManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log

/** The phone's text messages, and which of them are spam. Nothing is ever deleted. */
object Sms {
    private const val TAG = "ElderfriendSms"
    private const val NEWEST = 3000

    data class Message(val address: String, val body: String, val date: Long, val type: Int, val unread: Boolean, val sim: Int, val spam: Boolean) {
        val incoming get() = type == Telephony.Sms.MESSAGE_TYPE_INBOX
        val failed get() = type == Telephony.Sms.MESSAGE_TYPE_FAILED
    }

    /** [name] is null for a sender that isn't saved. Messages are newest first. */
    data class Thread(val key: String, val address: String, val name: String?, val messages: List<Message>) {
        val title get() = name ?: address
        val unread get() = messages.any { it.unread }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    /** True while Elderfriend is the SMS app; only then may it store messages. */
    fun isApp(ctx: Context): Boolean =
        ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true

    /** Banks and shops (TBC, 4444): nobody reads an answer there. */
    fun isService(address: String) = address.any(Char::isLetter) || address.count(Char::isDigit) <= 6

    /** One person per key, however the number is written. */
    fun key(ctx: Context, address: String): String =
        if (isService(address)) address.trim().uppercase() else People.full(ctx, address)

    // ---- spam ----

    /** How 1.8.0 saved the senders marked as spam. */
    private fun old(address: String) = address.filter(Char::isDigit).takeLast(9)

    private val LINK = Regex(
        """(?i:https?://|www\.)\S+|(?i:\b[a-z0-9-]+(\.[a-z0-9-]+)+/\S*)|\b[a-z0-9-]+(\.[a-z0-9-]+)*\.(com|net|org|info|top|xyz|site|online|shop|link|click|ge|ru|io|ly|cc|app)\b"""
    )
    private val OPT_OUT = Regex("""(?i)\b(sms\s?no|no\s?sms|stop\s?sms|unsubscribe|reply stop|text stop|send stop)\b|\bSTOP\b|გამოწერის გაუქმება|отписаться""")
    private val CODE_WORD = Regex("""(?i)\b(code|kodi|codi|otp|pin|password|paroli|passcode)|კოდ|პაროლ|код|парол""")
    private val CODE = Regex("""(?<![\d.,])\d{4,8}(?![\d.,]*\d)""")

    /** "KEEPZ.ME" is how a bank writes a shop's name, not a link. */
    fun hasLink(body: String) = LINK.containsMatchIn(body)

    fun hasCode(body: String) = CODE_WORD.containsMatchIn(body) && CODE.containsMatchIn(body)

    /** A code is read digit by digit. */
    fun spoken(body: String) = if (hasCode(body)) CODE.replace(body) { it.value.toList().joinToString(" ") } else body

    /** An advert, or a link from a number nobody knows. */
    fun looksSpam(address: String, body: String): Boolean {
        val link = hasLink(body)
        if (hasCode(body) && !link) return false
        return OPT_OUT.containsMatchIn(body) || (link && !isService(address))
    }

    private fun set(ctx: Context, name: String): Set<String> = prefs(ctx).getStringSet(name, null).orEmpty()

    fun markSpam(ctx: Context, address: String, spam: Boolean) {
        val k = key(ctx, address)
        prefs(ctx).edit()
            .putStringSet("spam_yes", if (spam) set(ctx, "spam_yes") + k else set(ctx, "spam_yes") - k - old(address))
            .putStringSet("spam_no", if (spam) set(ctx, "spam_no") - k else set(ctx, "spam_no") + k).apply()
    }

    private fun known(ctx: Context, address: String, name: String?) =
        name != null || (!isService(address) && People.same(ctx, address, Sos.number(ctx)))

    private fun isSpam(ctx: Context, address: String, body: String, known: Boolean): Boolean {
        val k = key(ctx, address)
        return when {
            known || k in set(ctx, "spam_no") -> false
            k in set(ctx, "spam_yes") || old(address) in set(ctx, "spam_yes") -> !(hasCode(body) && !hasLink(body))
            else -> looksSpam(address, body)
        }
    }

    // ---- reading ----

    private fun name(ctx: Context, address: String) = if (address.any(Char::isLetter)) null else People.name(ctx, address)

    private fun query(ctx: Context, where: String?, limit: Int): List<Message> = try {
        ctx.contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf("address", "body", "date", "type", "read", Telephony.Sms.SUBSCRIPTION_ID), where, null, "date DESC"
        )?.use { c ->
            val out = ArrayList<Message>()
            while (out.size < limit && c.moveToNext()) {
                val type = c.getInt(3)
                if (type == Telephony.Sms.MESSAGE_TYPE_DRAFT) continue
                val address = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                out += Message(address, c.getString(1).orEmpty(), c.getLong(2), type,
                    type == Telephony.Sms.MESSAGE_TYPE_INBOX && c.getInt(4) == 0, c.getInt(5), false)
            }
            out
        } ?: emptyList()
    } catch (e: Exception) {
        Log.w(TAG, "messages not readable", e)
        emptyList()
    }

    private fun group(ctx: Context, messages: List<Message>, spam: Boolean): List<Thread> =
        messages.groupBy { key(ctx, it.address) }.mapNotNull { (k, list) ->
            val address = list[0].address
            val name = name(ctx, address)
            val trusted = known(ctx, address, name) || list.any { !it.incoming && !it.failed }
            val shown = list.map { if (it.incoming) it.copy(spam = isSpam(ctx, address, it.body, trusted)) else it }.filter { it.spam == spam }
            if (shown.isEmpty()) null else Thread(k, address, name, shown)
        }

    /** Slow (names, the SIM): not for the main thread. */
    fun threads(ctx: Context, spam: Boolean): List<Thread> = group(ctx, query(ctx, null, NEWEST), spam)

    fun thread(ctx: Context, address: String, spam: Boolean): Thread {
        val k = key(ctx, address)
        return threads(ctx, spam).firstOrNull { it.key == k } ?: Thread(k, address, name(ctx, address), emptyList())
    }

    /** Conversations with new messages, newest first. */
    fun unread(ctx: Context): List<Thread> = if (!isApp(ctx)) emptyList() else {
        val new = query(ctx, "read = 0 AND type = 1", 200).map { key(ctx, it.address) }.toSet()
        if (new.isEmpty()) emptyList()
        else group(ctx, query(ctx, null, NEWEST).filter { key(ctx, it.address) in new }, false).filter { it.unread }
    }

    fun markRead(ctx: Context, thread: Thread) {
        if (!isApp(ctx)) return
        try {
            for (m in thread.messages) if (m.unread) ctx.contentResolver.update(
                Telephony.Sms.CONTENT_URI, ContentValues().apply { put("read", 1); put("seen", 1) },
                "address = ? AND date = ? AND type = 1", arrayOf(m.address, m.date.toString())
            )
        } catch (e: Exception) {
            Log.w(TAG, "not marked as read", e)
        }
    }

    // ---- receiving and sending ----

    /** Saves a message that just arrived; the SMS app has to, or it is gone. */
    fun store(ctx: Context, address: String, body: String, sent: Long, sim: Int) {
        ctx.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, ContentValues().apply {
            put("address", address)
            put("body", body)
            put("date", System.currentTimeMillis())
            put("date_sent", sent)
            put("read", 0)
            put("seen", 0)
            if (sim >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, sim)
        })
    }

    /** Null when it is spam, else the name to show. */
    fun announce(ctx: Context, address: String, body: String): String? {
        val name = name(ctx, address)
        val trusted = known(ctx, address, name) || query(ctx, "type = 2", NEWEST).any { key(ctx, it.address) == key(ctx, address) }
        return if (isSpam(ctx, address, body, trusted)) null else name ?: address
    }

    /** False when the phone refuses at once. A later failure turns the message into "Not sent". */
    @Suppress("DEPRECATION")
    fun send(ctx: Context, address: String, body: String, sim: Int): Boolean {
        val row: Uri? = try {
            ctx.contentResolver.insert(Telephony.Sms.Sent.CONTENT_URI, ContentValues().apply {
                put("address", address)
                put("body", body)
                put("date", System.currentTimeMillis())
                put("read", 1)
                put("seen", 1)
                if (sim >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, sim)
            })
        } catch (e: Exception) {
            Log.w(TAG, "not stored", e)
            null
        }
        return try {
            val sms = if (sim >= 0) SmsManager.getSmsManagerForSubscriptionId(sim) else SmsManager.getDefault()
            val parts = sms.divideMessage(body)
            val done = PendingIntent.getBroadcast(ctx, 0, Intent(ctx, SentReceiver::class.java).setData(row), PendingIntent.FLAG_IMMUTABLE)
            sms.sendMultipartTextMessage(address, null, parts, ArrayList(parts.map { done }), null)
            true
        } catch (e: Exception) {
            Log.w(TAG, "not sent", e)
            failed(ctx, row)
            false
        }
    }

    fun failed(ctx: Context, row: Uri?) {
        if (row == null) return
        try {
            ctx.contentResolver.update(row, ContentValues().apply { put("type", Telephony.Sms.MESSAGE_TYPE_FAILED) }, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "status not saved", e)
        }
    }
}
