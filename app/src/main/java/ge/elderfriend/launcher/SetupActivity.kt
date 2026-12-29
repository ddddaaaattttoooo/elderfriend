package ge.elderfriend.launcher

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * First-run setup for the person who prepares the phone, one question per page: permissions, buttons, apps,
 * calls and making Elderfriend the home app. Every step is optional and can be repeated later from caregiver mode,
 * which also opens the buttons page by itself ([EXTRA_BUTTONS]).
 */
class SetupActivity : ElderActivity() {

    private val requestCode = 3
    private val onlyButtons by lazy { intent.getBooleanExtra(EXTRA_BUTTONS, false) }
    private lateinit var store: TileStore
    private var step = 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = TileStore(this)
        step = savedInstanceState?.getInt("step") ?: 1
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("step", step)
    }

    /** Rebuilt on every resume so the apps page shows what the picker saved. */
    override fun onResume() {
        super.onResume()
        showScreen()
    }

    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (step > 1) go(step - 1) else super.onBackPressed()
    }

    private fun go(to: Int) {
        step = to
        showScreen()
    }

    private fun showScreen() {
        if (onlyButtons) {
            show(getString(R.string.caregiver_tiles), listOf(Ui.note(this, getString(R.string.setup_tiles_note)), Ui.builtInTiles(this, store)),
                main(R.string.setup_done) { finish() })
            return
        }
        val back = Ui.bigButton(this, getString(R.string.back), Ui.CARD, 24f, 64) { go(step - 1) }
        when (step) {
            1 -> {
                val rows = PERMISSIONS.map { (names, label, why) ->
                    Ui.row(this, getString(label), sub = getString(why), end = Ui.tick(this, names.all(::granted)))
                }
                // "Language" stays readable for someone who can't read the current one
                val english = if (getString(R.string.speech_lang) == "en") null else "Language"
                val language = Ui.row(this, getString(R.string.language), Lang.name(getString(R.string.speech_lang).replace("zh-CN", "zh-Hans").replace("zh-TW", "zh-Hant")), sub = english) {
                    startActivity(Intent(this, LanguageActivity::class.java))
                }
                val logo = ImageView(this).apply {
                    setImageResource(R.drawable.logo_banner)
                    adjustViewBounds = true
                    contentDescription = getString(R.string.app_name)
                    setPadding(Ui.dp(context, 6), Ui.dp(context, 4), Ui.dp(context, 6), Ui.dp(context, 14))
                }
                val body = listOf(logo, Ui.title(this, getString(R.string.setup_title)),
                    Ui.note(this, getString(R.string.setup_intro)), Ui.group(this, listOf(language)),
                    android.view.View(this).apply { minimumHeight = Ui.dp(context, 12) }, Ui.group(this, rows), Ui.madeBy(this))
                if (PERMISSIONS.all { (names) -> names.all(::granted) }) {
                    show(null, body, main(R.string.next) { go(2) })
                } else {
                    show(null, body, main(R.string.grant_access) { askPermissions() },
                        Ui.bigButton(this, getString(R.string.skip), Ui.CARD, 24f, 64) { go(2) })
                }
            }
            2 -> show(getString(R.string.caregiver_tiles),
                listOf(Ui.note(this, getString(R.string.setup_tiles_note)), Ui.builtInTiles(this, store)),
                main(R.string.next) { go(3) }, back)
            3 -> {
                val chosen = store.apps().filter { Apps.isInstalled(this, it) }
                val list = if (chosen.isEmpty()) Ui.note(this, getString(R.string.no_apps_chosen))
                else Ui.group(this, chosen.map { Ui.row(this, Apps.label(this, it), icon = Apps.icon(this, it)) })
                val pick = Ui.bigButton(this, getString(R.string.choose_apps), Ui.CARD, 24f, 68) {
                    startActivity(Intent(this, AppPickerActivity::class.java))
                }
                pick.layoutParams = Ui.matchWrap(12, this)
                show(getString(R.string.caregiver_apps), listOf(Ui.note(this, getString(R.string.apps_note)), list, pick),
                    main(R.string.next) { go(4) }, back)
            }
            4 -> show(getString(R.string.tile_calls), listOf(CallSettings.rows(this) { showScreen() }),
                main(R.string.next) { go(5) }, back)
            else -> {
                val steps = Ui.text(this, getString(R.string.setup_home_steps), 21f, Ui.INK, true).apply {
                    gravity = android.view.Gravity.START
                    setLineSpacing(Ui.dp(context, 10).toFloat(), 1f)
                    background = Ui.outlined(context, Ui.CARD)
                    setPadding(Ui.dp(context, 18), Ui.dp(context, 14), Ui.dp(context, 18), Ui.dp(context, 14))
                }
                show(getString(R.string.setup_home_title), listOf(Ui.note(this, getString(R.string.setup_home_note)), steps),
                    main(R.string.caregiver_home) {
                        try {
                            startActivity(Intent(android.provider.Settings.ACTION_HOME_SETTINGS))
                        } catch (e: Exception) {
                            Ui.info(this, getString(R.string.unknown))
                        }
                    },
                    Ui.bigButton(this, getString(R.string.setup_done), Ui.CARD, 24f, 64) { finishSetup() })
            }
        }
    }

    private fun main(label: Int, onClick: () -> Unit) = Ui.bigButton(this, getString(label), Ui.GREEN, 27f, 84, onClick)

    /** The page: progress on top, the content (scrolls when it has to), the buttons always in reach. */
    private fun show(title: String?, content: List<View>, vararg buttons: View) {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (!onlyButtons) addView(progress(), Ui.matchWrap())
            if (title != null) addView(Ui.title(context, title), Ui.matchWrap())
            for (v in content) addView(v, v.layoutParams ?: Ui.matchWrap())
        }
        setContentView(Ui.page(this, null, Ui.scroll(this, column), *buttons))
    }

    private fun progress(): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(Ui.dp(context, 6), Ui.dp(context, 4), Ui.dp(context, 6), Ui.dp(context, 10))
        addView(LinearLayout(context).apply {
            for (i in 1..STEPS) addView(View(context).apply {
                background = Ui.rounded(context, if (i <= step) Ui.GREEN else 0xFFDDBF98.toInt(), 5)
            }, LinearLayout.LayoutParams(0, Ui.dp(context, 10), 1f).also { if (i > 1) it.marginStart = Ui.dp(context, 8) })
        }, Ui.matchWrap())
        addView(Ui.text(context, getString(R.string.setup_step, step, STEPS), 16f, Ui.SOFT, true).apply {
            gravity = android.view.Gravity.START
            setPadding(0, Ui.dp(context, 8), 0, 0)
        }, Ui.matchWrap())
    }

    private fun granted(permission: String) = checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() =
        requestPermissions(PERMISSIONS.flatMap { it.first }.filterNot(::granted).toTypedArray(), requestCode)

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Apps.openSettingsIfBlocked(this, permissions, grantResults)
        if (requestCode == this.requestCode) showScreen()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) = CallSettings.onResult(this, requestCode)

    private fun finishSetup() {
        getSharedPreferences("elder", MODE_PRIVATE).edit()
            .putBoolean("setup_done", true).apply()
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }

    companion object {
        const val EXTRA_BUTTONS = "buttons"
        private const val STEPS = 5

        /** permissions, their name, why they are needed */
        private val PERMISSIONS = listOf(
            Triple(listOf(Manifest.permission.READ_CONTACTS), R.string.contacts, R.string.why_contacts),
            Triple(listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE), R.string.group_phone, R.string.why_phone),
            Triple(listOf(Manifest.permission.READ_CALL_LOG), R.string.perm_call_log, R.string.why_call_log)
        )
    }
}
