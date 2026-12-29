package ge.elderfriend.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * Caregiver mode: reached only by long-pressing the home screen header for 3
 * seconds. From here the family can hide/show tiles, open the real Settings,
 * open Aurora or the Play Store, change the default home screen, or grant permissions.
 * Nothing here changes anything irreversible.
 */
class CaregiverActivity : ElderActivity() {

    private lateinit var store: TileStore
    private var scroll: ScrollView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = TileStore(this)
    }

    /** Rebuilt on every resume so the apps card shows what the picker saved. */
    override fun onResume() {
        super.onResume()
        showScreen()
    }

    private fun showScreen() {
        val y = scroll?.scrollY ?: 0  // changing a setting redraws the page: stay where the finger was
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun add(v: android.view.View) = column.addView(v, Ui.matchWrap())
        fun section(title: Int, vararg rows: LinearLayout?) {
            add(Ui.sectionTitle(this, getString(title)))
            add(Ui.group(this, rows.filterNotNull()))
        }

        add(Ui.title(this, getString(R.string.caregiver)))
        add(Ui.note(this, getString(R.string.caregiver_intro)))

        section(R.string.group_home,
            go(R.string.caregiver_tiles) { startActivity(Intent(this, SetupActivity::class.java).putExtra(SetupActivity.EXTRA_BUTTONS, true)) },
            Ui.row(this, getString(R.string.choose_apps), store.apps().count { Apps.isInstalled(this, it) }.toString()) {
                startActivity(Intent(this, AppPickerActivity::class.java))
            },
            Ui.row(this, getString(R.string.tile_favourites), Favourites.list(this).size.toString()) {
                startActivity(Intent(this, AppPickerActivity::class.java).putExtra(AppPickerActivity.EXTRA_CONTACTS, true))
            },
            go(R.string.caregiver_home) { safeStart(Intent(android.provider.Settings.ACTION_HOME_SETTINGS)) }
        )

        val sizes = listOf(1f to R.string.text_normal, 1.15f to R.string.text_large, 1.3f to R.string.text_xlarge)
        val current = sizes.minByOrNull { kotlin.math.abs(it.first - Ui.chosenScale(this)) }!!
        section(R.string.group_easier,
            Ui.row(this, getString(R.string.language), Lang.chosen(this).ifEmpty { null }?.let(Lang::name) ?: getString(R.string.language_phone)) {
                startActivity(Intent(this, LanguageActivity::class.java))
            },
            setting(getString(R.string.caregiver_text_size, getString(current.second))) {
                Ui.setScale(this, sizes[(sizes.indexOf(current) + 1) % sizes.size].first)
                showScreen()
            },
            setting(getString(if (Speech.enabled(this)) R.string.caregiver_read_aloud_on else R.string.caregiver_read_aloud_off)) {
                Speech.setEnabled(this, !Speech.enabled(this))
                Speech.say(this, getString(R.string.caregiver_read_aloud_on))
                showScreen()
            }
        )

        add(Ui.sectionTitle(this, getString(R.string.tile_calls)))
        add(CallSettings.rows(this) { showScreen() })

        val sosNumber = Sos.number(this)
        val missing = (listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_PHONE_STATE
        ) + (if (sosNumber.isEmpty()) emptyList() else Sos.PERMISSIONS)).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        section(R.string.group_safety,
            Ui.row(this, getString(R.string.caregiver_sos_set), sosNumber.ifEmpty { "›" }) { askSosNumber() },
            if (sosNumber.isEmpty() || checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) null
            else go(R.string.caregiver_sos_test) {
                Ui.confirm(this, getString(R.string.caregiver_sos_test_ask), sosNumber) {
                    val sent = Sos.text(this, sosNumber, getString(R.string.sos_test_sms))
                    Ui.info(this, getString(if (sent) R.string.sos_test_sent else R.string.sos_test_failed))
                }
            },
            if (missing.isEmpty()) Ui.row(this, getString(R.string.caregiver_permissions), "✓") {
                Ui.info(this, getString(R.string.caregiver_permissions) + ": OK")
            }
            // the only row that stands out: something will not work until this is allowed
            else Ui.row(this, getString(R.string.caregiver_permissions), getString(R.string.grant_access)) {
                requestPermissions(missing.toTypedArray(), 1)
            }.apply { setBackgroundColor(Ui.YELLOW) }
        )

        // No INTERNET permission: the browser shows the latest release and downloads the APK.
        val version = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { null }
        section(R.string.group_phone,
            go(R.string.caregiver_settings) { safeStart(Intent(android.provider.Settings.ACTION_SETTINGS)) },
            go(R.string.caregiver_play_store) { Apps.launchOrSay(this, Apps.PLAY_STORE, getString(R.string.caregiver_play_store)) },
            if (!Apps.isInstalled(this, Apps.AURORA)) null
            else go(R.string.caregiver_aurora) { Apps.launchOrSay(this, Apps.AURORA, getString(R.string.caregiver_aurora)) },
            Ui.row(this, getString(R.string.caregiver_update, version.orEmpty()), "›") {
                safeStart(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://gitlab.com/ddddaaaattttoooo/elderfriend/-/releases/permalink/latest")))
            },
            go(R.string.restart) {
                startActivity(Intent(this, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
                ))
                finish()
            }
        )
        add(Ui.madeBy(this))

        val view = Ui.scroll(this, column)
        scroll = view
        setContentView(Ui.page(this, null, view, Ui.bigButton(this, getString(R.string.close), Ui.GREEN, 27f, 76) { finish() }))
        view.post { view.scrollTo(0, y) }
    }

    private fun go(label: Int, onClick: () -> Unit) = Ui.row(this, getString(label), "›", onClick = onClick)

    /** "Text size: large" -> the name on the left, the current value on the right. */
    private fun setting(text: String, onClick: () -> Unit): LinearLayout {
        val colon = text.indexOfAny(charArrayOf(':', '：', '՝'))  // Latin, Chinese and Japanese, Armenian
        return Ui.row(this, text.substring(0, colon).trim(), text.substring(colon + 1).trim(), onClick = onClick)
    }

    /** One SOS number: gets a text with the location, then a call. Empty hides SOS; a number asks for location + SMS. */
    private fun askSosNumber() {
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_PHONE
            setText(Sos.number(this@CaregiverActivity))
            textSize = 24f
        }
        val box = LinearLayout(this).apply {
            setPadding(Ui.dp(this@CaregiverActivity, 20), 0, Ui.dp(this@CaregiverActivity, 20), 0)
            addView(input, Ui.matchWrap())
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.caregiver_sos_set)
            .setMessage(R.string.caregiver_sos_explain)
            .setView(box)
            .setPositiveButton(R.string.yes) { _, _ ->
                Sos.setNumber(this, input.text.toString())
                val need = Sos.PERMISSIONS.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                if (Sos.number(this).isNotEmpty() && need.isNotEmpty()) requestPermissions(need.toTypedArray(), 2)
                else showScreen()
            }
            .setNegativeButton(R.string.no, null)
            .show()
    }

    /** Redraw so the Permissions row shows a tick once everything is granted. */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        Apps.openSettingsIfBlocked(this, permissions, grantResults)
        showScreen()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) = CallSettings.onResult(this, requestCode)

    private fun safeStart(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Ui.info(this, getString(R.string.unknown))
        }
    }
}
