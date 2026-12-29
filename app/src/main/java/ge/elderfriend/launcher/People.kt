package ge.elderfriend.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import java.util.Locale

/** Who a phone number belongs to, and whether it may ring. */
object People {

    /** [name] is null for a number that isn't saved. */
    data class Person(val name: String?, val photo: Drawable?)

    private const val EMERGENCY_MS = 6 * 60 * 60 * 1000L
    private const val CALLED_MS = 30 * 24 * 60 * 60 * 1000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    fun contactsOnly(ctx: Context) = prefs(ctx).getBoolean("contacts_only", false)

    fun setContactsOnly(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("contacts_only", on).apply()

    private val full = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The number with its country code (+995…), or only its digits when the phone can't tell the country. */
    fun full(ctx: Context, number: String): String {
        val tel = ctx.getSystemService(TelephonyManager::class.java)
        val home = (tel?.simCountryIso?.ifBlank { null } ?: tel?.networkCountryIso?.ifBlank { null } ?: Locale.getDefault().country).uppercase(Locale.ROOT)
        return full.getOrPut("$home $number") {
            val digits = number.filter(Char::isDigit)
            when {
                number.trim().startsWith("+") -> "+$digits"
                digits.startsWith("00") -> "+" + digits.drop(2)
                else -> PhoneNumberUtils.formatNumberToE164(digits, home) ?: digits
            }
        }
    }

    /** The same number written differently (+995 5… / 5…) is the same person; another country's number never is. */
    fun same(ctx: Context, a: String, b: String): Boolean {
        val x = full(ctx, a)
        val y = full(ctx, b)
        if (x.none(Char::isDigit) || y.none(Char::isDigit)) return false
        if (x == y || x.removePrefix("+") == y.removePrefix("+")) return true
        // no country known: only a number short enough to have no country code may match by its ending
        val local = listOf(x, y).filter { it[0] != '+' }
        return local.isNotEmpty() && local.all { it.length in 9..10 } && x.takeLast(9) == y.takeLast(9)
    }

    fun find(ctx: Context, number: String): Person {
        if (number.isBlank()) return Person(null, null)
        val fav = Favourites.list(ctx).firstOrNull { same(ctx, it.number, number) }
        if (fav != null) return Person(fav.name, Favourites.photo(ctx, fav))
        val (id, name) = lookup(ctx, number) ?: return Person(null, null)
        return Person(name, Favourites.photo(ctx, Favourites.Fav(id, name, number)))
    }

    fun name(ctx: Context, number: String): String? =
        Favourites.list(ctx).firstOrNull { same(ctx, it.number, number) }?.name ?: lookup(ctx, number)?.second

    private fun lookup(ctx: Context, number: String): Pair<Long, String>? = try {
        query(ctx, number)
    } catch (e: Exception) {
        null  // no permission or provider
    } ?: onSim(ctx, number)

    private fun onSim(ctx: Context, number: String): Pair<Long, String>? =
        SimContacts.all(ctx).firstOrNull { same(ctx, it.number, number) }?.let { 0L to it.name }

    private fun query(ctx: Context, number: String): Pair<Long, String>? = ctx.contentResolver.query(
        Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
        arrayOf(ContactsContract.PhoneLookup.CONTACT_ID, ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.NUMBER),
        null, null, null
    )?.use { c ->
        // Android's own search is loose too
        while (c.moveToNext()) if (!c.getString(1).isNullOrBlank() && same(ctx, c.getString(2).orEmpty(), number)) return@use c.getLong(0) to c.getString(1)
        null
    }

    /** Remembers an outgoing emergency call: the ambulance or police may call back from any number. */
    fun calling(ctx: Context, number: String) {
        val emergency = same(ctx, number, "112") ||
            (try { PhoneNumberUtils.isEmergencyNumber(number) } catch (e: Exception) { false })
        if (emergency || same(ctx, number, Sos.number(ctx))) {
            prefs(ctx).edit().putLong("emergency_at", System.currentTimeMillis()).apply()
        }
    }

    /**
     * With "only contacts can ring" on: contacts, favourites, the SOS number and numbers called in the last
     * 30 days ring; everyone does for 6 hours after an emergency call. When it can't be checked, let it ring:
     * a missed relative is worse than a stranger. Reads the database, so keep it off the main thread.
     */
    fun mayRing(ctx: Context, number: String): Boolean {
        if (!contactsOnly(ctx)) return true
        val now = System.currentTimeMillis()
        if (now - prefs(ctx).getLong("emergency_at", 0L) in 0 until EMERGENCY_MS) return true
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return true
        if (number.isBlank()) return false  // hidden number
        if (same(ctx, number, Sos.number(ctx)) || Favourites.list(ctx).any { same(ctx, it.number, number) }) return true
        return try {
            query(ctx, number) != null || onSim(ctx, number) != null || calledSince(ctx, number, now - CALLED_MS)
        } catch (e: Exception) {
            true
        }
    }

    private fun calledSince(ctx: Context, number: String, since: Long): Boolean {
        if (ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return false
        return ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER),
            "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.DATE} > ?",
            arrayOf(CallLog.Calls.OUTGOING_TYPE.toString(), since.toString()), null
        )?.use { c ->
            var hit = false
            while (!hit && c.moveToNext()) hit = same(ctx, c.getString(0).orEmpty(), number)
            hit
        } ?: false
    }
}
