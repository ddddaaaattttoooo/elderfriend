package ge.elderfriend.launcher

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.telephony.SmsManager

/**
 * SOS: text every SOS number a map link (when location and SMS are allowed),
 * then call them in order, moving on when a call goes unanswered. Every failure still ends in a call.
 */
object Sos {

    /** Asked for only once an SOS number is set. */
    val PERMISSIONS = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.SEND_SMS)

    private const val KEY = "sos_number"
    private const val FRESH_MS = 10 * 60 * 1000L
    private const val WAIT_MS = 15_000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    const val MAX_NUMBERS = 3

    /** Up to [MAX_NUMBERS] numbers, comma-separated in the old single-number key. The first one is called. */
    fun numbers(ctx: Context): List<String> =
        prefs(ctx).getString(KEY, "").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun number(ctx: Context): String = numbers(ctx).firstOrNull().orEmpty()

    fun setNumbers(ctx: Context, numbers: List<String>) {
        val clean = numbers.map { it.replace(",", "").trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_NUMBERS)
        prefs(ctx).edit().putString(KEY, clean.joinToString(",")).apply()
    }

    private fun granted(ctx: Context, p: String) =
        ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun send(activity: Activity) {
        val all = numbers(activity)
        val number = all.firstOrNull() ?: return
        val call = { callInTurn(activity, number, all.drop(1)) }
        if (!granted(activity, Manifest.permission.SEND_SMS)) return call()
        android.widget.Toast.makeText(activity, R.string.sos_sending, android.widget.Toast.LENGTH_LONG).show()
        locate(activity) { loc ->
            val where = loc?.let { "https://maps.google.com/?q=%.6f,%.6f".format(java.util.Locale.US, it.latitude, it.longitude) }
                ?: activity.getString(R.string.sos_no_location)
            // Georgian/Russian text is UCS-2: 70 chars per SMS, so always split.
            @Suppress("DEPRECATION")
            val sms = SmsManager.getDefault()
            val parts = sms.divideMessage(activity.getString(R.string.sos_sms, where))
            all.forEach { to ->
                try {
                    sms.sendMultipartTextMessage(to, null, parts, null, null)
                } catch (e: Exception) {
                    // No SIM or SMS blocked: the other texts and the call below still go through.
                }
            }
            call()
        }
    }

    // ---- Call the next number when nobody answers.

    /** Numbers still to try after the current call. */
    private var queue: List<String> = emptyList()
    private var current: String? = null
    private var callStart = 0L
    private var sawOffhook = false
    @Suppress("DEPRECATION")
    private var watcher: android.telephony.PhoneStateListener? = null
    private var next: String? = null

    /** Home shows the "calling the next person" countdown through this while it is in front. */
    var onNoAnswer: (() -> Unit)? = null

    /** The number to call next after an unanswered SOS call, once; null if there is none. */
    fun takeNext(): String? = next.also { next = null }

    /** Calls [number]; if it ends unanswered and [rest] is not empty, Home offers the next one. */
    fun callInTurn(activity: Activity, number: String, rest: List<String>) {
        stopWatching(activity)
        current = number
        queue = rest
        next = null
        callStart = System.currentTimeMillis()
        sawOffhook = false
        // Needs the call state and the call log to tell an unanswered call; without them only number 1 is called.
        if (rest.isNotEmpty() &&
            granted(activity, Manifest.permission.READ_PHONE_STATE) &&
            granted(activity, Manifest.permission.READ_CALL_LOG)
        ) watch(activity.applicationContext)
        Apps.call(activity, number)
    }

    @Suppress("DEPRECATION")
    private fun watch(ctx: Context) {
        val tm = ctx.getSystemService(android.telephony.TelephonyManager::class.java) ?: return
        val listener = object : android.telephony.PhoneStateListener() {
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                if (state == android.telephony.TelephonyManager.CALL_STATE_OFFHOOK) sawOffhook = true
                if (state != android.telephony.TelephonyManager.CALL_STATE_IDLE || !sawOffhook) return
                stopWatching(ctx)
                // The call log is written a moment after the call ends.
                Handler(Looper.getMainLooper()).postDelayed({
                    val number = current ?: return@postDelayed
                    if (!answered(ctx, number, callStart) && queue.isNotEmpty()) {
                        next = queue.first()
                        onNoAnswer?.invoke()
                    }
                }, 2_500)
            }
        }
        watcher = listener
        try {
            tm.listen(listener, android.telephony.PhoneStateListener.LISTEN_CALL_STATE)
        } catch (e: Exception) {
            watcher = null
        }
    }

    @Suppress("DEPRECATION")
    private fun stopWatching(ctx: Context) {
        val listener = watcher ?: return
        watcher = null
        try {
            ctx.getSystemService(android.telephony.TelephonyManager::class.java)
                ?.listen(listener, android.telephony.PhoneStateListener.LISTEN_NONE)
        } catch (e: Exception) {
            // already gone
        }
    }

    /** An outgoing call to [number] since [since] that lasted more than 0 s. Missing log entry counts as unanswered. */
    private fun answered(ctx: Context, number: String, since: Long): Boolean {
        val tail = number.filter(Char::isDigit).takeLast(9)
        return try {
            ctx.contentResolver.query(
                android.provider.CallLog.Calls.CONTENT_URI,
                arrayOf(android.provider.CallLog.Calls.NUMBER, android.provider.CallLog.Calls.DURATION),
                "${android.provider.CallLog.Calls.TYPE} = ? AND ${android.provider.CallLog.Calls.DATE} >= ?",
                arrayOf(android.provider.CallLog.Calls.OUTGOING_TYPE.toString(), (since - 10_000).toString()),
                "${android.provider.CallLog.Calls.DATE} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(0).orEmpty().filter(Char::isDigit).takeLast(9) == tail) return c.getLong(1) > 0
                }
                false
            } ?: false
        } catch (e: Exception) {
            false
        }
    }

    /** Recent last-known fix right away, else wait up to 15 s for a fresh one. */
    @SuppressLint("MissingPermission")
    private fun locate(ctx: Context, done: (Location?) -> Unit) {
        if (!granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) return done(null)
        val lm = ctx.getSystemService(LocationManager::class.java)
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < FRESH_MS) return done(last)
        if (providers.isEmpty() || Build.VERSION.SDK_INT < 30) return done(last)

        val ui = Handler(Looper.getMainLooper())
        val cancel = CancellationSignal()
        var finished = false
        val finish = { loc: Location? -> if (!finished) { finished = true; done(loc) } }
        ui.postDelayed({ cancel.cancel(); finish(last) }, WAIT_MS)
        lm.getCurrentLocation(providers.first(), cancel, ctx.mainExecutor) { loc -> finish(loc ?: last) }
    }
}
