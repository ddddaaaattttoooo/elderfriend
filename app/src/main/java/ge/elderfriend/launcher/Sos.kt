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
 * SOS: text the SOS number a map link (when location and SMS are allowed), then call it.
 * Every failure still ends in a call.
 */
object Sos {

    /** Asked for only once an SOS number is set. */
    val PERMISSIONS = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.SEND_SMS)

    private const val KEY = "sos_number"
    private const val FRESH_MS = 10 * 60 * 1000L
    private const val WAIT_MS = 15_000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    /** Older versions stored up to 3 comma-separated numbers here; the first one is kept. */
    fun number(ctx: Context): String =
        prefs(ctx).getString(KEY, "").orEmpty().split(',').map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    fun setNumber(ctx: Context, number: String) {
        prefs(ctx).edit().putString(KEY, number.replace(",", "").trim()).apply()
    }

    private fun granted(ctx: Context, p: String) =
        ctx.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    fun send(activity: Activity) {
        val number = number(activity).ifEmpty { return }
        if (!granted(activity, Manifest.permission.SEND_SMS)) return Apps.call(activity, number)
        android.widget.Toast.makeText(activity, R.string.sos_sending, android.widget.Toast.LENGTH_LONG).show()
        locate(activity) { loc ->
            val where = loc?.let { "https://maps.google.com/?q=%.6f,%.6f".format(java.util.Locale.US, it.latitude, it.longitude) }
                ?: activity.getString(R.string.sos_no_location)
            text(activity, number, activity.getString(R.string.sos_sms, where))  // even if this fails, the call goes through
            Apps.call(activity, number)
        }
    }

    /** False when the phone refuses to send (no SIM, SMS blocked). */
    fun text(ctx: Context, number: String, message: String): Boolean = try {
        // Georgian/Russian text is UCS-2: 70 chars per SMS, so always split.
        @Suppress("DEPRECATION")
        val sms = SmsManager.getDefault()
        sms.sendMultipartTextMessage(number, null, sms.divideMessage(message), null, null)
        true
    } catch (e: Exception) {
        false
    }

    /** Recent last-known fix right away, else ask every enabled provider and take the first answer (max 15 s). */
    @SuppressLint("MissingPermission")
    private fun locate(ctx: Context, done: (Location?) -> Unit) {
        if (!granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) return done(null)
        val lm = ctx.getSystemService(LocationManager::class.java)
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val last = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < FRESH_MS) return done(last)
        if (providers.isEmpty()) return done(last)

        val ui = Handler(Looper.getMainLooper())
        val cancels = mutableListOf<() -> Unit>()
        var finished = false
        val finish = { loc: Location? ->
            if (!finished) {
                finished = true
                cancels.forEach { runCatching { it() } }
                done(loc)
            }
        }
        ui.postDelayed({ finish(last) }, WAIT_MS)
        // GPS indoors can take minutes; the network answers in seconds. Whichever comes first wins.
        for (p in providers) {
            if (Build.VERSION.SDK_INT >= 30) {
                val cancel = CancellationSignal()
                cancels += { cancel.cancel() }
                runCatching { lm.getCurrentLocation(p, cancel, ctx.mainExecutor) { loc -> if (loc != null) finish(loc) } }
            } else {
                val listener = object : android.location.LocationListener {
                    override fun onLocationChanged(loc: Location) = finish(loc)
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                cancels += { lm.removeUpdates(listener) }
                @Suppress("DEPRECATION")
                runCatching { lm.requestSingleUpdate(p, listener, Looper.getMainLooper()) }
            }
        }
    }
}
