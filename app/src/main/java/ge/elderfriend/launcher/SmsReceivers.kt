package ge.elderfriend.launcher

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.provider.Telephony
import android.util.Log

/** Stores a new message and shows it, unless it is spam. */
private fun BroadcastReceiver.arrived(ctx: Context, address: String, body: String, sent: Long, sim: Int) {
    val pending = goAsync()
    kotlin.concurrent.thread {
        try {
            try {
                Sms.store(ctx, address, body, sent, sim)
            } finally {
                SmsNotice.show(ctx, address, body)  // also when storing failed: then this is the only copy
            }
        } catch (e: Exception) {
            Log.e("ElderfriendSms", "message not stored", e)
        } finally {
            pending.finish()
        }
    }
}

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        val first = parts.firstOrNull() ?: return
        arrived(ctx, first.displayOriginatingAddress?.takeIf { it.isNotBlank() } ?: "?",
            parts.joinToString("") { it.displayMessageBody.orEmpty() }, first.timestampMillis, intent.getIntExtra("subscription", -1))
    }
}

/** Picture messages can't be shown yet; a note says who sent one, so it isn't lost silently. */
class MmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        val pdu = intent.getByteArrayExtra("data") ?: return
        if (pdu.size < 2 || pdu[0] != 0x8C.toByte() || pdu[1] != 0x82.toByte()) return  // only "a new one is waiting"
        // the sender is plain text in the message: "+995555123456/TYPE=PLMN"
        val from = Regex("""(\+?[\d ()-]{3,20})/TYPE=PLMN""").find(String(pdu, Charsets.ISO_8859_1))?.groupValues?.get(1) ?: "?"
        arrived(ctx, from, Lang.texts(ctx).getString(R.string.picture_message), System.currentTimeMillis(), intent.getIntExtra("subscription", -1))
    }
}

/** The network's answer to a sent message. */
class SentReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (resultCode != Activity.RESULT_OK) Sms.failed(ctx, intent.data)
    }
}

/** "Answer with a message" for a call that isn't taken. Android asks every SMS app to have this. */
class SmsReplyService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val to = intent?.data?.schemeSpecificPart?.substringBefore('?').orEmpty()
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        if (to.isNotBlank() && text.isNotBlank()) Sms.send(this, to, text, -1)
        stopSelf(startId)
        return START_NOT_STICKY
    }
}

object SmsNotice {
    private const val CHANNEL = "sms"

    fun show(ctx: Context, address: String, body: String) {
        val name = Sms.announce(ctx, address, body) ?: return
        val text = MessageActivity.shown(Lang.texts(ctx), address, body)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, Lang.texts(ctx).getString(R.string.tile_messages), NotificationManager.IMPORTANCE_HIGH))
        val key = Sms.key(ctx, address)
        val open = PendingIntent.getActivity(ctx, key.hashCode(),
            Intent(ctx, MessageActivity::class.java).putExtra(MessageActivity.EXTRA_ADDRESS, address).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try {
            nm.notify(key, 1, Notification.Builder(ctx, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile_messages)
                .setContentTitle(name)
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_MESSAGE)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build())
        } catch (e: Exception) {
            Log.w("ElderfriendSms", "notification refused", e)
        }
    }

    fun clear(ctx: Context, key: String) = ctx.getSystemService(NotificationManager::class.java).cancel(key, 1)
}
