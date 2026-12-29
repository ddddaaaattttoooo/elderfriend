package ge.elderfriend.launcher

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Looper
import android.telephony.TelephonyManager
import android.util.Log

/**
 * Contacts on the SIM card. Most phones don't show these to apps, so Elderfriend reads and writes the SIM itself.
 * The SIM is slow and holds just a short name and a number; what was read is kept in memory.
 */
object SimContacts {
    /** Where the dialer saves new contacts. */
    const val BOTH = "both"
    const val SIM = "sim"
    const val PHONE = "phone"

    private val BOOK = Uri.parse("content://icc/adn")
    @Volatile private var known: List<Favourites.Fav>? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    fun place(ctx: Context): String = prefs(ctx).getString("save_contacts", BOTH) ?: BOTH

    fun setPlace(ctx: Context, place: String) = prefs(ctx).edit().putString("save_contacts", place).apply()

    /** What was read so far. Reads the SIM first if needed, but never on the main thread. */
    fun all(ctx: Context): List<Favourites.Fav> =
        known ?: if (Looper.myLooper() == Looper.getMainLooper()) emptyList() else load(ctx)

    /** Reads the SIM again. Not for the main thread. */
    fun load(ctx: Context): List<Favourites.Fav> {
        val found = mutableListOf<Favourites.Fav>()
        if (hasSim(ctx)) try {
            ctx.contentResolver.query(BOOK, null, null, null, null)?.use { c ->
                val name = c.getColumnIndex("name")
                val number = c.getColumnIndex("number")
                while (name >= 0 && number >= 0 && c.moveToNext()) {
                    val n = c.getString(name)?.trim().orEmpty()
                    val p = c.getString(number)?.trim().orEmpty()
                    if (n.isNotEmpty() && p.isNotEmpty()) found += Favourites.Fav(0, n, p)
                }
            }
        } catch (e: Exception) {
            Log.w("ElderfriendSim", "not read", e)  // no permission yet, or a SIM without contacts
            return emptyList()
        }
        known = found
        return found
    }

    fun hasSim(ctx: Context): Boolean = try {
        ctx.getSystemService(TelephonyManager::class.java)?.simState == TelephonyManager.SIM_STATE_READY
    } catch (e: Exception) {
        false
    }

    /**
     * False when the SIM is full or refuses. Slow (the SIM is written directly): not for the main thread.
     * A SIM has room for about 14 Latin or 6 Georgian letters, so a name that doesn't fit is tried shorter.
     */
    fun save(ctx: Context, name: String, number: String): Boolean {
        val plain = number.filter { it.isDigit() || it == '+' }
        for (length in listOf(name.length, 18, 14, 10, 8, 6).filter { it <= name.length }.distinct()) {
            val tag = name.take(length).trim()
            try {
                val row = ctx.contentResolver.insert(BOOK, ContentValues().apply {
                    put("tag", tag)
                    put("number", plain)
                })
                if (row != null) { load(ctx); return true }
            } catch (e: Exception) {
                Log.w("ElderfriendSim", "not saved", e)
                return false
            }
        }
        return false
    }
}
