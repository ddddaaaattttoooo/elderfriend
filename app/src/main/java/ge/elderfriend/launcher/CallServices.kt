package ge.elderfriend.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallScreeningService
import android.telecom.InCallService
import android.telecom.TelecomManager
import android.util.Log
import kotlin.concurrent.thread

private const val TAG = "ElderfriendCall"

/** Keeps strangers silent when "only contacts can ring" is on. They still end up in the call list. */
class ScreenService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        if (details.callDirection != Call.Details.DIRECTION_INCOMING) return
        val number = Calls.number(details)
        thread {  // Android waits up to 5 s for the answer
            val silent = try { !People.mayRing(this, number) } catch (e: Exception) { false }
            if (silent) Calls.silence(number)
            respondToCall(details, CallResponse.Builder().setSilenceCall(silent).build())
        }
    }
}

/** The calls going on right now, shared by the service, the call screen and the home screen. Main thread only. */
@Suppress("DEPRECATION")  // Call.state: its replacement needs Android 12
object Calls {
    var service: CallService? = null
    private val all = mutableListOf<Call>()
    private val people = HashMap<Call, People.Person>()
    private val listeners = LinkedHashSet<() -> Unit>()

    @Volatile private var silenced: Pair<String, Long>? = null

    fun silence(number: String) { silenced = number to SystemClock.elapsedRealtime() }

    fun isSilenced(call: Call): Boolean {
        val (number, at) = silenced ?: return false
        return call.state == Call.STATE_RINGING && number == number(call.details) && SystemClock.elapsedRealtime() - at < 120_000
    }

    /** Empty for a hidden number. */
    fun number(details: Call.Details): String =
        if (details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED) "" else details.handle?.schemeSpecificPart.orEmpty()

    fun person(call: Call): People.Person = people[call] ?: People.Person(null, null)

    /** The call to show: one that rings first, then one being dialled, the running one, one on hold. */
    fun current(): Call? = all.filter { it.parent == null && !isSilenced(it) }.minByOrNull {
        when (it.state) {
            Call.STATE_RINGING -> 0
            Call.STATE_SELECT_PHONE_ACCOUNT -> 1
            Call.STATE_NEW, Call.STATE_CONNECTING, Call.STATE_DIALING -> 2
            Call.STATE_ACTIVE -> 3
            Call.STATE_HOLDING -> 4
            else -> 5
        }
    }?.takeIf { it.state != Call.STATE_DISCONNECTED }

    fun listen(l: () -> Unit) { listeners += l }
    fun unlisten(l: () -> Unit) { listeners -= l }
    fun changed() = listeners.toList().forEach { it() }

    fun add(ctx: Context, call: Call) {
        all += call
        val app = ctx.applicationContext
        val number = number(call.details)
        thread {
            val person = People.find(app, number)
            Handler(Looper.getMainLooper()).post { if (call in all) { people[call] = person; changed() } }
        }
    }

    fun remove(call: Call) {
        all -= call
        people -= call
        // the other caller was waiting: go back to them
        all.singleOrNull()?.let { if (it.state == Call.STATE_HOLDING) it.unhold() }
    }

    fun clear() { all.clear(); people.clear() }
}

/** Android hands every call to this service while Elderfriend is the phone app. */
@Suppress("DEPRECATION")  // CallAudioState and Call.state: the replacements need Android 12 and 14
class CallService : InCallService() {
    private val ui = Handler(Looper.getMainLooper())
    private val loudDone = HashSet<Call>()

    private val callback = object : Call.Callback() {
        override fun onStateChanged(call: Call, state: Int) {
            loud(call)
            update()
        }
        override fun onDetailsChanged(call: Call, details: Call.Details) = Calls.changed()
        override fun onParentChanged(call: Call, parent: Call?) = Calls.changed()
    }

    override fun onCreate() {
        super.onCreate()
        Calls.service = this
        val nm = getSystemService(NotificationManager::class.java)
        val name = Lang.texts(this).getString(R.string.recent_title)
        nm.createNotificationChannel(NotificationChannel(RINGING, name, NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        nm.createNotificationChannel(NotificationChannel(ONGOING, name, NotificationManager.IMPORTANCE_LOW))
    }

    override fun onDestroy() {
        ui.removeCallbacksAndMessages(null)
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
        Calls.service = null
        Calls.clear()
        Calls.changed()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        call.registerCallback(callback)
        Calls.add(this, call)
        loud(call)
        update()
        if (!Calls.isSilenced(call)) show()
    }

    override fun onCallRemoved(call: Call) {
        call.unregisterCallback(callback)
        loudDone -= call
        Calls.remove(call)
        update()
    }

    override fun onCallAudioStateChanged(state: CallAudioState) = Calls.changed()

    val speaker: Boolean get() = callAudioState?.route == CallAudioState.ROUTE_SPEAKER

    fun setSpeaker(on: Boolean) =
        setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_WIRED_OR_EARPIECE)

    private fun show() {
        try {
            startActivity(Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            Log.w(TAG, "call screen did not start", e)
        }
        // some phones refuse to open a screen from the background: a full-screen notification still may
        ui.postDelayed({ if (Calls.current() != null && !CallActivity.visible) notify(RINGING) }, 1_200)
    }

    private fun update() {
        val call = Calls.current()
        val nm = getSystemService(NotificationManager::class.java)
        if (call == null) nm.cancel(NOTIFICATION)
        else if (call.state != Call.STATE_RINGING) notify(ONGOING)
        Calls.changed()
    }

    private fun notify(channel: String) {
        val texts = Lang.texts(this)
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE
        )
        val call = Calls.current() ?: return
        val builder = Notification.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_tile_call)
            .setContentTitle(Calls.person(call).name ?: Calls.number(call.details).ifEmpty { texts.getString(R.string.unknown_caller) })
            .setContentText(texts.getString(R.string.return_to_call))
            .setCategory(Notification.CATEGORY_CALL)
            .setOngoing(true)
            .setContentIntent(open)
        if (channel == RINGING) builder.setFullScreenIntent(open, true)
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION, builder.build())
        } catch (e: Exception) {
            Log.w(TAG, "notification refused", e)
        }
    }

    /** Speaker and full volume, once per call so it can still be turned down. Headphones and hearing aids are left alone. */
    private fun loud(call: Call) {
        if (!CallSettings.loud(this) || call in loudDone) return
        if (call.state != Call.STATE_ACTIVE && call.state != Call.STATE_DIALING) return
        val route = callAudioState?.route
        if (route == CallAudioState.ROUTE_WIRED_HEADSET || route == CallAudioState.ROUTE_BLUETOOTH) return
        loudDone += call
        setSpeaker(true)
        try {
            val audio = getSystemService(AudioManager::class.java)
            audio.setStreamVolume(AudioManager.STREAM_VOICE_CALL, audio.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0)
        } catch (e: Exception) {
            Log.w(TAG, "volume refused", e)
        }
    }

    private companion object {
        const val RINGING = "call_ringing"
        const val ONGOING = "call_ongoing"
        const val NOTIFICATION = 7
    }
}
