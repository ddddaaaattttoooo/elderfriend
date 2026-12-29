package ge.elderfriend.launcher

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.widget.LinearLayout
import java.util.Date

/**
 * Recent calls, newest first. Missed calls are red and say so, so one screen covers
 * both "who called me" and "whom did I miss". Opening it counts the missed calls as seen.
 */
class CallsActivity : ElderActivity() {

    private val requestCode = 2

    private data class Entry(val label: String, val number: String, val time: String, val missed: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showScreen()
    }

    private fun showScreen() {
        getSharedPreferences("elder", MODE_PRIVATE).edit()
            .putLong("missed_seen", System.currentTimeMillis()).apply()
        val entries = loadCalls()
        val granted = checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED
        val body = if (entries.isEmpty()) {
            Ui.text(this, if (granted) getString(R.string.no_recent) else "", 28f, Ui.INK, true)
        } else {
            val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            for (entry in entries) {
                val sub = if (entry.missed) getString(R.string.missed_mark) + " · " + entry.time else entry.time
                val row = Ui.person(this, entry.label, sub, if (entry.missed) Ui.RED else Ui.SOFT) {
                    Ui.confirm(this, getString(R.string.call_question, entry.label), entry.number, who = entry.label) {
                        Apps.call(this, entry.number)
                    }
                }
                rows.addView(row, Ui.matchWrap().also { it.bottomMargin = Ui.dp(this, 10) })
            }
            Ui.scroll(this, rows)
        }
        val ask = if (granted) null else Ui.bigButton(this, getString(R.string.grant_access), Ui.GREEN, 28f, 104) {
            requestPermissions(arrayOf(Manifest.permission.READ_CALL_LOG), requestCode)
        }
        setContentView(Ui.page(this, getString(R.string.recent_title), body, *listOfNotNull(ask, Ui.homeButton(this)).toTypedArray()))
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Apps.openSettingsIfBlocked(this, permissions, grantResults)
        if (requestCode == this.requestCode) showScreen()
    }

    /** Newest first, at most 60 rows; names resolved once per number. */
    private fun loadCalls(): List<Entry> {
        if (checkSelfPermission(Manifest.permission.READ_CALL_LOG) !=
            PackageManager.PERMISSION_GRANTED
        ) return emptyList()
        val out = mutableListOf<Entry>()
        val names = HashMap<String, String?>()
        // "today 16:12", "yesterday 9:00 AM", "2 days ago …": words instead of "20.11 08:58"
        val timeFmt = android.text.format.DateFormat.getTimeFormat(this)
        fun whenText(ms: Long): String {
            val day = android.text.format.DateUtils.getRelativeTimeSpanString(
                ms, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS
            ).toString().let { d -> if (d.any(Char::isDigit)) d else d.lowercase() }
            return day + " " + timeFmt.format(Date(ms))
        }
        try {
            contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.DATE,
                    CallLog.Calls.TYPE
                ),
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { c ->
                val nameIdx = c.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val numIdx = c.getColumnIndex(CallLog.Calls.NUMBER)
                val dateIdx = c.getColumnIndex(CallLog.Calls.DATE)
                val typeIdx = c.getColumnIndex(CallLog.Calls.TYPE)
                while (c.moveToNext() && out.size < 60) {
                    val number = c.getString(numIdx) ?: continue
                    if (number.isBlank()) continue
                    var label = c.getString(nameIdx)
                    if (label.isNullOrBlank()) {
                        if (!names.containsKey(number)) {
                            names[number] = lookupName(number)
                        }
                        label = names[number]
                    }
                    out.add(
                        Entry(
                            label?.takeIf { it.isNotBlank() } ?: number,
                            number,
                            whenText(c.getLong(dateIdx)),
                            c.getInt(typeIdx) == CallLog.Calls.MISSED_TYPE
                        )
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("ElderfriendCalls", "loadCalls failed", e)
        }
        return out
    }

    private fun lookupName(number: String): String? = try {
        contentResolver.query(
            android.net.Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                android.net.Uri.encode(number)
            ),
            arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
            null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) {
        null
    }
}
