package ge.elderfriend.launcher

import android.Manifest
import android.content.ContentProviderOperation
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.ContactsContract
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

/** Saves a number typed in the dialer: one field for the name, one button. */
class AddContactActivity : ElderActivity() {
    private lateinit var input: EditText
    private var saving = false
    private val number by lazy { intent.getStringExtra(EXTRA_NUMBER).orEmpty() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        input = EditText(this).apply {
            id = android.R.id.edit  // keeps the text when the screen is rebuilt
            hint = getString(R.string.contact_name)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 32f * Ui.scale(context))
            setTextColor(Ui.INK)
            setHintTextColor(Ui.SOFT)
            background = Ui.outlined(context, Ui.CARD)
            setPadding(Ui.dp(context, 18), Ui.dp(context, 14), Ui.dp(context, 18), Ui.dp(context, 14))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME or InputType.TYPE_TEXT_FLAG_CAP_WORDS
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(android.text.InputFilter.LengthFilter(60))
            setOnEditorActionListener { _, _, _ -> save(); true }
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(Ui.text(context, number, 32f, Ui.INK, true), Ui.matchWrap(4, context))
            addView(input, Ui.matchWrap(12, context))
        }
        val buttons = LinearLayout(this).apply {
            addView(Ui.bigButton(context, getString(R.string.back), Ui.CARD, 26f, 84) { finish() }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
            addView(Ui.bigButton(context, getString(R.string.save), Ui.GREEN, 30f, 84) { save() },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1.5f).also { it.marginStart = Ui.dp(context, 10) })
        }
        setContentView(Ui.page(this, getString(R.string.add_contact), Ui.scroll(this, body), buttons))
        input.requestFocus()
    }

    private fun save() {
        if (saving) return  // a second tap while it is being saved
        val name = input.text.toString().trim()
        if (name.isEmpty() || number.isEmpty()) { input.requestFocus(); return }
        val missing = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
            .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) return requestPermissions(missing.toTypedArray(), 1)
        // The contact list shows each name once, so a second "Nino" would never appear there.
        if (Favourites.all(this).any { it.name.equals(name, ignoreCase = true) }) {
            return Ui.info(this, getString(R.string.name_taken, name))
        }
        saving = true
        val place = SimContacts.place(this)
        kotlin.concurrent.thread {  // the SIM is slow
            val app = applicationContext
            val simTried = place != SimContacts.PHONE
            val onSim = simTried && SimContacts.hasSim(app) && SimContacts.save(app, name, number)
            // a full or missing SIM must not lose the contact
            val onPhone = if (place == SimContacts.SIM && onSim) false else saveOnPhone(name)
            runOnUiThread {
                saving = false
                if (!onSim && !onPhone) {
                    if (!isFinishing) Ui.info(this, getString(R.string.not_saved))
                    return@runOnUiThread
                }
                if (simTried && !onSim) Toast.makeText(app, getString(R.string.sim_not_saved), Toast.LENGTH_LONG).show()
                finish()  // the dialer now shows the name
            }
        }
    }

    private fun saveOnPhone(name: String): Boolean = try {
        fun data(type: String) = ContentProviderOperation.newInsert(ContactsContract.Data.CONTENT_URI)
            .withValueBackReference(ContactsContract.Data.RAW_CONTACT_ID, 0)
            .withValue(ContactsContract.Data.MIMETYPE, type)
        contentResolver.applyBatch(ContactsContract.AUTHORITY, arrayListOf(
            ContentProviderOperation.newInsert(ContactsContract.RawContacts.CONTENT_URI)
                .withValue(ContactsContract.RawContacts.ACCOUNT_TYPE, null)
                .withValue(ContactsContract.RawContacts.ACCOUNT_NAME, null).build(),
            data(ContactsContract.CommonDataKinds.StructuredName.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.StructuredName.DISPLAY_NAME, name).build(),
            data(ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE)
                .withValue(ContactsContract.CommonDataKinds.Phone.NUMBER, number)
                .withValue(ContactsContract.CommonDataKinds.Phone.TYPE, ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE).build()
        ))
        true
    } catch (e: Exception) {
        Log.w("ElderfriendContact", "not saved", e)
        false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) save()
        else Apps.openSettingsIfBlocked(this, permissions, grantResults)
    }

    companion object { const val EXTRA_NUMBER = "number" }
}
