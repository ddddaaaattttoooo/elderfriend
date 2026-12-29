package ge.elderfriend.launcher

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.PhoneNumberUtils

/** Who a phone number belongs to, and whether it may ring. */
object People {

    /** [name] is null for a number that isn't saved. */
    data class Person(val name: String?, val photo: Drawable?)

    private const val EMERGENCY_MS = 6 * 60 * 60 * 1000L
    private const val CALLED_MS = 30 * 24 * 60 * 60 * 1000L

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    fun contactsOnly(ctx: Context) = prefs(ctx).getBoolean("contacts_only", false)

    fun setContactsOnly(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("contacts_only", on).apply()

    /** The same number written differently (+995 5… / 5…) is the same person; short numbers must match exactly. */
    fun same(a: String, b: String): Boolean {
        val x = a.filter(Char::isDigit).takeLast(9)
        return x.isNotEmpty() && x == b.filter(Char::isDigit).takeLast(9)
    }

    fun find(ctx: Context, number: String): Person {
        if (number.isBlank()) return Person(null, null)
        val fav = Favourites.list(ctx).firstOrNull { same(it.number, number) }
        if (fav != null) return Person(fav.name, Favourites.photo(ctx, fav))
        val (id, name) = lookup(ctx, number) ?: return Person(null, null)
        return Person(name, Favourites.photo(ctx, Favourites.Fav(id, name, number)))
    }

    fun name(ctx: Context, number: String): String? =
        Favourites.list(ctx).firstOrNull { same(it.number, number) }?.name ?: lookup(ctx, number)?.second

    private fun lookup(ctx: Context, number: String): Pair<Long, String>? = try {
        query(ctx, number)
    } catch (e: Exception) {
        null  // no permission or provider
    } ?: onSim(ctx, number)

    private fun onSim(ctx: Context, number: String): Pair<Long, String>? =
        SimContacts.all(ctx).firstOrNull { same(it.number, number) }?.let { 0L to it.name }

    private fun query(ctx: Context, number: String): Pair<Long, String>? = ctx.contentResolver.query(
        Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
        arrayOf(ContactsContract.PhoneLookup.CONTACT_ID, ContactsContract.PhoneLookup.DISPLAY_NAME),
        null, null, null
    )?.use { c -> if (c.moveToFirst() && !c.getString(1).isNullOrBlank()) c.getLong(0) to c.getString(1) else null }

    /** Remembers an outgoing emergency call: the ambulance or police may call back from any number. */
    fun calling(ctx: Context, number: String) {
        val emergency = same(number, "112") ||
            (try { PhoneNumberUtils.isEmergencyNumber(number) } catch (e: Exception) { false })
        if (emergency || same(number, Sos.number(ctx))) {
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
        if (same(number, Sos.number(ctx)) || Favourites.list(ctx).any { same(it.number, number) }) return true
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
            while (!hit && c.moveToNext()) hit = same(c.getString(0).orEmpty(), number)
            hit
        } ?: false
    }
}
