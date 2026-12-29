package ge.elderfriend.launcher

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Contacts screen: every contact in the phone book, one big row each. Tapping one asks "Call <name>?" with an
 * enormous Yes / No. Nothing here is hidden or filtered.
 *
 * Everything happens here: if contacts cannot be read, the screen asks for
 * access itself and never hands the user off to the stock contacts app.
 */
class ContactsActivity : ElderActivity() {

    private val requestCode = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showScreen()
    }

    private fun showScreen() {
        val people = loadContacts()
        val granted = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        val title = Ui.title(this, getString(R.string.contacts))
        val body = when {
            people.isNotEmpty() -> buildList(people, title)
            else -> Ui.text(this, getString(if (granted) R.string.no_contacts else R.string.need_permission), 28f, Ui.INK, true)
        }
        val ask = if (granted) null else Ui.bigButton(this, getString(R.string.grant_access), Ui.GREEN, 28f, 104) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), requestCode)
        }
        val page = Ui.page(this, null, body, *listOfNotNull(ask, Ui.homeButton(this)).toTypedArray())
        page.addView(title, 0, Ui.matchWrap())
        setContentView(page)
    }

    /** Rebuild in place after the user allows access; no restart, no other app. */
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Apps.openSettingsIfBlocked(this, permissions, grantResults)
        if (requestCode == this.requestCode) {
            showScreen()
        }
    }

    /**
     * The contacts, and next to them one big key per first letter in use (Latin, Cyrillic, Georgian, digit);
     * tapping a key jumps to that letter and shows it in the title for a moment.
     */
    private fun buildList(people: List<Pair<String, String>>, title: TextView): View {
        val gap = Ui.dp(this, 10)
        val letterRows = LinkedHashMap<String, View>()
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for ((name, number) in people) {
            val row = Ui.person(this, name, number) {
                Ui.confirm(this, getString(R.string.call_question, name), number, who = name) { Apps.call(this, number) }
            }
            rows.addView(row, Ui.matchWrap().also { it.bottomMargin = gap })
            letterRows.putIfAbsent(indexKey(name), row)
        }
        val list = Ui.scroll(this, rows)

        val keys = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cells = HashMap<String, TextView>()
        fun paint(cell: TextView, selected: Boolean) {
            cell.background = Ui.outlined(this, if (selected) Ui.INK else Ui.CARD, 14)
            cell.setTextColor(if (selected) Ui.CARD else Ui.INK)
        }
        val reset = Runnable {
            cells.values.forEach { paint(it, false) }
            title.text = getString(R.string.contacts)
        }
        for ((letter, row) in letterRows) {
            val cell = Ui.text(this, letter, 25f, Ui.INK, true).apply {
                includeFontPadding = false
                minimumHeight = Ui.dp(context, 56)
                setOnClickListener {
                    reset.run()
                    paint(this, true)
                    title.text = letter
                    list.scrollTo(0, row.top)
                    title.removeCallbacks(reset)
                    title.postDelayed(reset, 1600)
                }
            }
            paint(cell, false)
            cells[letter] = cell
            keys.addView(cell, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).also {
                it.bottomMargin = Ui.dp(this, 6)
            })
        }
        return LinearLayout(this).apply {
            addView(list, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            if (letterRows.size > 1) addView(
                Ui.scroll(context, keys, true),
                LinearLayout.LayoutParams(Ui.dp(context, 56), LinearLayout.LayoutParams.MATCH_PARENT).also { it.marginStart = gap }
            )
        }
    }

    private fun indexKey(name: String): String {
        val ch = name.trim().take(1)
        if (ch.isEmpty()) return "#"
        if (!ch[0].isLetterOrDigit()) return "#"
        val code = ch[0].code
        val georgian = (code in 0x10A0..0x10FF) || (code in 0x1C90..0x1CBF) || (code in 0x2D00..0x2D2F)
        return if (georgian) ch.lowercase() else ch.uppercase()
    }

    /** name -> number, first number per name, alphabetical. No cap: show all. */
    private fun loadContacts(): List<Pair<String, String>> {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) return emptyList()

        val found = LinkedHashMap<String, String>()
        try {
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE LOCALIZED ASC"
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val name = cursor.getString(0)?.trim().orEmpty()
                    val number = cursor.getString(1)?.trim().orEmpty()
                    if (name.isNotEmpty() && number.isNotEmpty() && !found.containsKey(name)) {
                        found[name] = number
                    }
                }
            }
        } catch (e: Exception) {
            // Provider unavailable: the empty list path offers the stock app.
        }
        return found.map { it.key to it.value }
    }
}
