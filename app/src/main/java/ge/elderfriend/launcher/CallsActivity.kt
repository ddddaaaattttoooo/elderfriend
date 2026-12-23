package ge.elderfriend.launcher

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.CallLog
import android.provider.ContactsContract
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.Date

/**
 * Recent calls, newest first. Missed calls are red and say so, so one screen covers
 * both "who called me" and "whom did I miss". Opening it counts the missed calls as seen.
 */
class CallsActivity : Activity() {

    private val requestCode = 2

    private data class Entry(val label: String, val number: String, val time: String, val missed: Boolean)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showScreen()
    }

    private fun showScreen() {
        getSharedPreferences("elder", MODE_PRIVATE).edit()
            .putLong("missed_seen", System.currentTimeMillis()).apply()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_home)
            setPadding(Ui.dp(this@CallsActivity, 8), Ui.dp(this@CallsActivity, 10), Ui.dp(this@CallsActivity, 8), Ui.dp(this@CallsActivity, 8))
        }
        root.addView(
            Ui.text(
                this,
                getString(R.string.recent_title),
                26f,
                Color.parseColor("#FFB9C6D2")
            ),
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val entries = loadCalls()
        if (entries.isEmpty()) {
            val granted = checkSelfPermission(Manifest.permission.READ_CALL_LOG) ==
                PackageManager.PERMISSION_GRANTED
            root.addView(
                if (granted) {
                    Ui.text(
                        this,
                        getString(R.string.no_recent),
                        26f,
                        Color.parseColor("#FFB9C6D2"),
                        true
                    ).apply { gravity = android.view.Gravity.CENTER }
                } else {
                    Ui.bigButton(
                        this,
                        getString(R.string.grant_access),
                        Color.parseColor("#FF0B4F9C"),
                        30f,
                        160
                    ) {
                        requestPermissions(arrayOf(Manifest.permission.READ_CALL_LOG), requestCode)
                    }
                },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
        } else {
            val scroll = ScrollView(this)
            val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val margin = Ui.dp(this, 5)
            val columns = 1
            val tileHeight = Ui.dp(this, 116)
            val colors = intArrayOf(Color.parseColor("#FF146C3A"), Color.parseColor("#FF0B4F9C"))
            entries.forEachIndexed { index, entry ->
                val tile = Ui.tile(
                    this,
                    entry.label,
                    if (entry.missed) Color.parseColor("#FFA32B26") else colors[(index / columns) % colors.size],
                    subtitle = if (entry.missed) {
                        getString(R.string.missed_mark) + " · " + entry.time
                    } else {
                        entry.time
                    }
                ) {
                    Ui.confirm(this, getString(R.string.call_question, entry.label), entry.number) {
                        Apps.call(this, entry.number)
                    }
                }
                val params = LinearLayout.LayoutParams(0, tileHeight, 1f).also {
                    it.setMargins(margin, margin, margin, margin)
                }
                if (index % columns == 0) {
                    rows.addView(
                        LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL },
                        LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
                (rows.getChildAt(rows.childCount - 1) as LinearLayout).addView(tile, params)
            }
            scroll.addView(
                rows,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
            root.addView(
                scroll,
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            )
        }

        root.addView(
            Ui.bigButton(this, getString(R.string.home), Color.parseColor("#FF2A2A2A"), 30f, 96) {
                finish()
            },
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        setContentView(root)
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
