package ge.elderfriend.launcher

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.telephony.PhoneStateListener
import android.telephony.SignalStrength
import android.telephony.TelephonyManager
import android.text.format.DateFormat
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * The home screen.
 *
 * Header: time, date, battery, network. Long-press the header for 3 s to reach
 * caregiver mode (a 1.5 s system long-press would be too easy to hit).
 * Body: a 2-column grid of tiles. Tiles whose app is not installed are hidden
 * automatically, so the home screen never shows a dead button.
 *
 * Crash safety: an uncaught exception increments a persisted counter; two
 * crashes in a row show a plain fallback screen with a big "Continue" button.
 * A crash counter — not "the screen was left quickly" — decides this, because
 * pressing Back used to be counted as a crash (that put the real phone on the
 * fallback screen).
 */
class MainActivity : ElderActivity() {

    private companion object {
        const val TAG = "ElderfriendHome"
        const val PREFS = "elder"
        /** Tile id that spans the whole row. */
        const val WIDE = "favourites"
        const val SOS_HOLD_MS = 3000L
        const val SOS_COUNTDOWN_S = 5
        /** One recorder per process: a second one would count the same crash twice. */
        var recorderInstalled = false
    }

    private data class TileSpec(
        val id: String,
        val label: String,
        val color: Int,
        val filled: Boolean = false,
        val pkg: String? = null,
        val iconRes: Int? = null,
        val onClick: (Activity) -> Unit
    )

    private val callChanged = { if (ready) showMissedBanner() }
    private var newMessages: List<Sms.Thread> = emptyList()
    private val smsChanged = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = loadMessages()
    }

    private fun loadMessages() {
        if (!Sms.isApp(this) && newMessages.isEmpty()) return
        kotlin.concurrent.thread {
            val now = Sms.unread(this)
            runOnUiThread {
                if (!ready || isDestroyed || now == newMessages) return@runOnUiThread
                newMessages = now
                showMissedBanner()
                buildTiles()  // the banner takes room, and the badge changed
            }
        }
    }
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var store: TileStore
    private var clock: TextView? = null
    private var dateView: TextView? = null
    private var batteryView: TextView? = null
    private var signalView: SignalBars? = null
    private var noNetworkView: TextView? = null
    private var phoneListener: PhoneStateListener? = null
    private var ready = false

    private val ticker = object : Runnable {
        override fun run() {
            refreshClock()
            ui.postDelayed(this, 15_000)
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = showBattery(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = TileStore(this)
        dropOldReminders()
        installCrashRecorder()
        kotlin.concurrent.thread { SimContacts.load(applicationContext) }  // slow: have the names ready before a call

        try {
            if (prefs().getInt("crash_streak", 0) >= 2) {
                showSafeMode()
                return
            }
            setContentView(R.layout.activity_main)
            ready = true
            bindHeader()
            watchTileSpace()
            bindFooter()
            bindSos()
            buildTiles()
            if (!prefs().getBoolean("setup_done", false)) {
                startActivity(Intent(this, SetupActivity::class.java))
            }
        } catch (t: Throwable) {
            Log.e(TAG, "home screen failed to build", t)
            ready = false
            showSafeMode()
        }
    }

    /**
     * SOS needs a 3-second hold (a red fill shows progress), so a pocket or a stray tap can't start it.
     * Then a 5-second countdown with a big CANCEL, then texts + call. A short tap only explains this.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun bindSos() {
        val button = findViewById<View>(R.id.sos)
        val fill = android.graphics.drawable.ClipDrawable(
            Ui.rounded(this, 0x66FFFFFF, 46), Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL
        )
        button.background = android.graphics.drawable.LayerDrawable(arrayOf(getDrawable(R.drawable.sos_bg), fill))
        val progress = android.animation.ValueAnimator.ofInt(0, 10000).setDuration(SOS_HOLD_MS)
        progress.addUpdateListener { fill.level = it.animatedValue as Int }
        var fired = false
        val trigger = Runnable {
            fired = true
            progress.cancel()
            fill.level = 0
            button.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            Ui.countdown(this, SOS_COUNTDOWN_S, { getString(R.string.sos_countdown, it) }) { Sos.send(this) }
        }
        // TalkBack sends clicks, not touches: double-tap explains, double-tap-and-hold starts the countdown.
        button.setOnClickListener {
            val hint = getString(R.string.sos_hold_hint)
            android.widget.Toast.makeText(this, hint, android.widget.Toast.LENGTH_LONG).show()
            Speech.say(this, hint)
        }
        button.setOnLongClickListener { trigger.run(); true }
        button.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    fired = false
                    progress.start()
                    ui.postDelayed(trigger, SOS_HOLD_MS)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(trigger)
                    progress.cancel()
                    fill.level = 0
                    // On a slow start the timer begins late, so go by how long the finger was really down.
                    if (!fired && event.actionMasked == MotionEvent.ACTION_UP && event.eventTime - event.downTime >= SOS_HOLD_MS) {
                        trigger.run()
                    } else if (!fired && event.actionMasked == MotionEvent.ACTION_UP) {
                        val hint = getString(R.string.sos_hold_hint)
                        android.widget.Toast.makeText(this, hint, android.widget.Toast.LENGTH_LONG).show()
                        Speech.say(this, hint)
                    }
                }
            }
            true
        }
    }

    override fun onResume() {
        super.onResume()
        if (!ready) return
        try {
            val sos = Sos.number(this).isNotEmpty()
            findViewById<View>(R.id.sos).visibility = if (sos) View.VISIBLE else View.GONE
            refreshClock()
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            showBattery(null)
            placeStatus()  // needs the date and battery text; before buildTiles, which sizes buttons to what's left
            buildTiles()
            Calls.listen(callChanged)
            if (Sms.isApp(this)) contentResolver.registerContentObserver(android.provider.Telephony.Sms.CONTENT_URI, true, smsChanged)
            loadMessages()
            showMissedBanner()
            // Home pressed while it rings: bring the call back, or nobody finds how to answer.
            @Suppress("DEPRECATION")
            if (Calls.current()?.state == android.telecom.Call.STATE_RINGING) startActivity(Intent(this, CallActivity::class.java))
            startSignal()
            ui.removeCallbacks(ticker)
            ui.post(ticker)
            // Survived long enough to be usable: clear any previous crash streak.
            ui.postDelayed({ prefs().edit().putInt("crash_streak", 0).apply() }, 4_000)
            askPermissions()
        } catch (t: Throwable) {
            Log.e(TAG, "home screen failed to resume", t)
            ready = false
            showSafeMode()
        }
    }

    override fun onPause() {
        super.onPause()
        Calls.unlisten(callChanged)
        contentResolver.unregisterContentObserver(smsChanged)
        // Also cancels a pending caregiver timer and the crash-streak reset.
        ui.removeCallbacksAndMessages(null)
        try {
            unregisterReceiver(batteryReceiver)
        } catch (e: Exception) {
            // not registered
        }
        phoneListener?.let { listener ->
            try {
                val tm = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
                @Suppress("DEPRECATION")
                tm.listen(listener, PhoneStateListener.LISTEN_NONE)
            } catch (e: Exception) {
                // ignore
            }
        }
        phoneListener = null
    }

    /**
     * A home screen must not close. Back used to finish this activity, and a
     * repeated Back ended up on the safe-mode screen; refresh instead.
     */
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (ready) {
            buildTiles()
            refreshClock()
        }
    }

    private fun prefs() = getSharedPreferences(PREFS, MODE_PRIVATE)

    /** Medicine reminders were removed in 1.5.0: cancel alarms an older version booked (they show an alarm icon). */
    private fun dropOldReminders() {
        val old = prefs().getString("reminders", null) ?: return
        val am = getSystemService(android.app.AlarmManager::class.java)
        old.split(',').mapNotNull { it.toIntOrNull() }.forEach { minutes ->
            android.app.PendingIntent.getBroadcast(
                this, minutes, Intent().setClassName(packageName, "ge.elderfriend.launcher.ReminderReceiver"),
                android.app.PendingIntent.FLAG_NO_CREATE or android.app.PendingIntent.FLAG_IMMUTABLE
            )?.let { am.cancel(it); it.cancel() }
        }
        getSystemService(android.app.NotificationManager::class.java).deleteNotificationChannel("medicine")
        prefs().edit().remove("reminders").apply()
    }

    private fun installCrashRecorder() {
        if (recorderInstalled) return
        recorderInstalled = true
        val p = applicationContext.getSharedPreferences(PREFS, MODE_PRIVATE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                // commit, not apply: the process is killed right after this
                p.edit().putInt("crash_streak", p.getInt("crash_streak", 0) + 1).commit()
                Log.e(TAG, "uncaught exception recorded", error)
            } catch (e: Exception) {
                // never mask the original crash
            }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                Process.killProcess(Process.myPid())
            }
        }
    }

    // ---------------------------------------------------------------- header

    private fun bindHeader() {
        clock = findViewById(R.id.clock)
        dateView = findViewById(R.id.date)
        batteryView = findViewById(R.id.battery)
        signalView = findViewById(R.id.signal)
        noNetworkView = findViewById(R.id.no_network)

        val openCaregiver = Runnable {
            try {
                startActivity(Intent(this, CaregiverActivity::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "caregiver: could not start", e)
            }
        }
        val tolerance = Ui.dp(this, 30).toFloat()
        var downX = 0f
        var downY = 0f
        findViewById<View>(R.id.header).setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    ui.postDelayed(openCaregiver, 3_000)
                }
                MotionEvent.ACTION_MOVE -> {
                    // A finger always drifts a little: only a real drag cancels,
                    // otherwise "input swipe" style presses can never fire.
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (dx * dx + dy * dy > tolerance * tolerance) {
                        ui.removeCallbacks(openCaregiver)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    ui.removeCallbacks(openCaregiver)
                    // A short tap reads the time and date aloud (only when "Read aloud" is on).
                    if (event.eventTime - event.downTime < 1_000) Speech.say(this, "${clock?.text}. ${dateView?.text}")
                }
                MotionEvent.ACTION_CANCEL -> ui.removeCallbacks(openCaregiver)
            }
            // Must consume the gesture: returning false on ACTION_DOWN means the
            // header never sees ACTION_UP, the timer is never cancelled, and a
            // plain tap opens caregiver mode 3 s later (verified on the A7 Pro).
            true
        }
    }

    /**
     * Restart handle: a dim strip at the bottom that only fires after a 10 s
     * hold, so she cannot restart the launcher by accident but a caregiver
     * always has a way back to a fresh home screen.
     */
    /** Banners or the status row appearing change the space left for the buttons: size them again. */
    private fun watchTileSpace() {
        findViewById<View>(R.id.tiles_scroll).addOnLayoutChangeListener { v, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (ready && bottom - top != oldBottom - oldTop && oldBottom - oldTop > 0) v.post { if (ready) buildTiles() }
        }
    }

    private fun bindFooter() {
        val restart = Runnable { restartHome() }
        val tolerance = Ui.dp(this, 30).toFloat()
        var downX = 0f
        var downY = 0f
        findViewById<View>(R.id.footer).setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    ui.postDelayed(restart, 10_000)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    if (dx * dx + dy * dy > tolerance * tolerance) {
                        ui.removeCallbacks(restart)
                    }
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> ui.removeCallbacks(restart)
            }
            true
        }
    }

    private fun restartHome() {
        Log.i(TAG, "restart requested")
        recreate()  // finish() would close the home screen when it is not the default one
    }

    private fun refreshClock() {
        clock?.text = DateFormat.getTimeFormat(this).format(Date())
        val locale = Locale.getDefault()
        // day and month in the order each language writes them
        val pattern = if (locale.language == "en") "EEEE, d MMMM" else DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")
        val raw = LocalDate.now().format(DateTimeFormatter.ofPattern(pattern, locale))
        dateView?.text = raw.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    /**
     * Battery, signal and "no network": on the date's line if everything fits, otherwise on their own row.
     */
    private fun placeStatus() {
        val dateRow = findViewById<LinearLayout>(R.id.date_row)
        if (dateRow.width == 0) {  // not measured yet
            dateRow.post { if (ready) { placeStatus(); buildTiles() } }
        }
        val ids = listOf(R.id.battery, R.id.signal, R.id.no_network)
        val battery = findViewById<TextView>(R.id.battery)
        val date = findViewById<TextView>(R.id.date)
        val bolt = if (battery.compoundDrawablesRelative[2] != null) 24 else 0
        val statusWidth = battery.paint.measureText(battery.text.toString()) + Ui.dp(this, 16 + 38 + 16 + bolt)
        val fits = dateRow.width > 0 && date.paint.measureText(date.text.toString()) + statusWidth <= dateRow.width
        val targetId = if (fits) R.id.date_row else R.id.status_row
        val target = findViewById<LinearLayout>(targetId)
        for ((n, id) in ids.withIndex()) {
            val v = findViewById<View>(id)
            if (v.parent !== target) {
                (v.parent as android.view.ViewGroup).removeView(v)
                target.addView(v)
            }
            (v.layoutParams as LinearLayout.LayoutParams).marginStart =
                Ui.dp(this, if (n == 0 && targetId == R.id.status_row) 0 else if (n == 2) 12 else 16)
        }
        findViewById<View>(R.id.status_row).visibility = if (targetId == R.id.status_row) View.VISIBLE else View.GONE
    }

    private fun showBattery(intent: Intent?) {
        val info = intent
            ?: registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return
        val level = info.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = info.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val status = info.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        batteryView?.text = if (level < 0) "" else
            "${level * 100 / scale}%"
        batteryView?.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (level >= 0 && charging) R.drawable.ic_bolt else 0, 0)
        val pct = level * 100 / scale
        val low = level >= 0 && pct <= 20 && !charging
        batteryView?.setTextColor(if (low) Ui.RED else Ui.INK)  // red while low, like the banner
        findViewById<TextView>(R.id.battery_banner)?.apply {
            text = getString(R.string.battery_low, pct)
            visibility = if (low) View.VISIBLE else View.GONE
        }
    }

    private fun startSignal() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "signal: READ_PHONE_STATE not granted")
            return
        }
        val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
        @Suppress("DEPRECATION")
        val listener = object : PhoneStateListener() {
            override fun onSignalStrengthsChanged(signalStrength: SignalStrength?) {
                signalStrength?.let { showSignal(it.level) }
            }

            override fun onServiceStateChanged(serviceState: android.telephony.ServiceState?) {
                if (serviceState == null) return
                if (serviceState.state != android.telephony.ServiceState.STATE_IN_SERVICE) {
                    showNoNetwork()
                }
            }
        }
        phoneListener = listener
        try {
            @Suppress("DEPRECATION")
            tm.listen(
                listener,
                PhoneStateListener.LISTEN_SIGNAL_STRENGTHS or
                    PhoneStateListener.LISTEN_SERVICE_STATE
            )
        } catch (e: Exception) {
            Log.w(TAG, "signal: listen() refused", e)
        }
        // This ROM returns null for both getSignalStrength() and
        // getServiceState() (verified on the A7 Pro), so the only reliable
        // initial reading is the SIM state: absent SIM means no network.
        var shown = false
        try {
            val strength = tm.signalStrength
            Log.i(TAG, "signal: initial level=${strength?.level}")
            if (strength != null) {
                showSignal(strength.level)
                shown = true
            }
        } catch (e: Exception) {
            Log.w(TAG, "signal: getSignalStrength failed", e)
        }
        if (!shown) {
            try {
                val sim = tm.simState
                Log.i(TAG, "signal: sim state=$sim (no signal reading)")
                if (sim == TelephonyManager.SIM_STATE_ABSENT ||
                    sim == TelephonyManager.SIM_STATE_NOT_READY ||
                    sim == TelephonyManager.SIM_STATE_PIN_REQUIRED
                ) {
                    showNoNetwork()
                }
            } catch (e: Exception) {
                Log.w(TAG, "signal: getSimState failed", e)
            }
        }
    }

    private fun showSignal(level: Int) {
        val view = signalView ?: return
        if (level <= 0) {
            showNoNetwork()
            return
        }
        noNetworkView?.visibility = View.GONE
        view.setLevel(level)
    }

    private fun showNoNetwork() {
        signalView?.setLevel(0)
        noNetworkView?.visibility = View.VISIBLE
    }

    // ----------------------------------------------------------------- tiles

    private fun badge(count: Int): TextView = TextView(this).apply {
        text = if (count > 9) "9+" else count.toString()
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        isClickable = false
        elevation = Ui.dp(this@MainActivity, 8).toFloat()
        background = Ui.rounded(this@MainActivity, Ui.RED, 18)
    }

    private fun buildTiles() {
        val scroll = findViewById<View>(R.id.tiles_scroll)
        val grid = findViewById<GridLayout>(R.id.tiles)
        grid.removeAllViews()
        val margin = Ui.dp(this, 5)
        val specs = tileSpecs().filter { spec ->
            // Never show a dead button for an app that is not installed.
            store.visible(spec.id) && (spec.pkg == null || Apps.isInstalled(this, spec.pkg))
        }
        if (scroll.height == 0) {
            // First pass happens before layout; build again once the size is known.
            scroll.post { if (ready) buildTiles() }
            return
        }
        // Always 2 columns: 3 made the buttons so narrow that names were cut off ("Faceboo").
        // Everything stays on one page, never scrolling: the full-width Favourites row becomes a
        // normal button when room is short, and buttons shrink to fit.
        val cols = 2
        fun rowsFor(wideAt: Int): Int {
            if (wideAt < 0) return (specs.size + cols - 1) / cols
            val after = specs.size - wideAt - 1
            return (wideAt + cols - 1) / cols + 1 + (after + cols - 1) / cols
        }
        fun fitFor(wideAt: Int) = rowsFor(wideAt).let { if (it == 0) 0 else scroll.height / it - 2 * margin }
        val minTile = Ui.dp(this, 80)
        val wideIdx = specs.indexOfFirst { it.id == WIDE }
        val wideAt = if (wideIdx >= 0 && fitFor(wideIdx) < minTile) -1 else wideIdx
        grid.columnCount = cols
        val tileHeight = maxOf(fitFor(wideAt), Ui.dp(this, 48))
        // The tile just before the full-width row, and the very last tile, stretch over any empty cells,
        // so no gap is left.
        fun span(i: Int): Int = when {
            i == wideAt -> cols
            i == wideAt - 1 || i == specs.lastIndex -> cols - i % cols
            else -> 1
        }
        for ((i, spec) in specs.withIndex()) {
            val icon = if (spec.pkg != null) {
                Apps.icon(this, spec.pkg)
            } else {
                spec.iconRes?.let { id ->
                    try {
                        getDrawable(id)
                    } catch (e: Exception) {
                        null
                    }
                }
            }
            val view = Ui.tile(this, spec.label, spec.color, icon, spec.pkg == null, spec.filled, span(i) == cols) {
                // A missing dialer/camera/etc. must show a message, not crash the home screen.
                try {
                    spec.onClick(this)
                } catch (e: Exception) {
                    Log.w(TAG, "tile ${spec.id} failed", e)
                    Ui.info(this, getString(R.string.unknown))
                }
            }
            val missed = if (spec.id == "calls") {
                CallLogs.missedSince(this, prefs().getLong("missed_seen", 0L))
            } else if (spec.id == "messages") {
                newMessages.size
            } else {
                0
            }
            val child: View = if (missed > 0) {
                FrameLayout(this).apply {
                    addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                    // smaller on short buttons, so it stays clear of the name
                    val size = Ui.dp(this@MainActivity, if (tileHeight < Ui.dp(this@MainActivity, 70)) 26 else 36)
                    addView(
                        badge(missed).apply {
                            if (tileHeight < Ui.dp(this@MainActivity, 70)) setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                        },
                        FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END).also {
                            it.setMargins(0, Ui.dp(this@MainActivity, 8), Ui.dp(this@MainActivity, 8), 0)
                        }
                    )
                }
            } else {
                view
            }
            val lp = GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED),
                GridLayout.spec(GridLayout.UNDEFINED, span(i), 1f)
            )
            lp.width = 0
            lp.height = tileHeight
            // Too short for a useful icon (it would be a dot): show the name alone.
            if (tileHeight < Ui.dp(this, 82)) (view as? android.view.ViewGroup)?.let { g ->
                for (k in 0 until g.childCount) if (g.getChildAt(k) is android.widget.ImageView) g.getChildAt(k).visibility = View.GONE
            }
            lp.setMargins(margin, margin, margin, margin)
            grid.addView(child, lp)
        }
        grid.requestLayout()
        // Each name shrinks to fit its own button; then all take the smallest size, so a wide button
        // doesn't get bigger text than its neighbours.
        grid.post { Ui.sameLabelSize(grid) }
        // Coming home always starts at the top, like a fresh screen.
        scroll.scrollTo(0, 0)
    }

    private fun showMissedBanner() {
        val banner = findViewById<TextView>(R.id.missed_banner) ?: return
        val size = Ui.dp(this, 34)
        banner.setCompoundDrawablesRelative(getDrawable(R.drawable.ic_tile_call)?.apply { setTint(Color.WHITE); setBounds(0, 0, size, size) }, null, null, null)
        banner.compoundDrawablePadding = Ui.dp(this, 12)
        banner.setBackgroundResource(R.drawable.banner_call)
        if (Calls.current() != null) {
            banner.text = getString(R.string.return_to_call)
            banner.visibility = View.VISIBLE
            banner.setOnClickListener { startActivity(Intent(this, CallActivity::class.java)) }
            return
        }
        val since = prefs().getLong("missed_seen", 0L)
        // Strangers who were kept silent stay in the call list, but don't ask to be called back.
        val quiet = People.contactsOnly(this) && CallSettings.isPhoneApp(this)
        val calls = CallLogs.missedCalls(this, since).filter { !quiet || People.name(this, it.number) != null }
        val missed = calls.firstOrNull()
        val writer = newMessages.firstOrNull()
        if (missed == null && writer != null) {
            banner.background = Ui.pressable(this, Ui.PURPLE)
            banner.setCompoundDrawablesRelative(getDrawable(R.drawable.ic_tile_messages)?.apply { setTint(Color.WHITE); setBounds(0, 0, size, size) }, null, null, null)
            banner.text = getString(R.string.new_message, writer.title)
            banner.visibility = View.VISIBLE
            banner.setOnClickListener {
                startActivity(if (newMessages.size > 1) Intent(this, MessagesActivity::class.java)
                else Intent(this, MessageActivity::class.java).putExtra(MessageActivity.EXTRA_ADDRESS, writer.address))
            }
            return
        }
        if (missed == null) {
            banner.visibility = View.GONE
            return
        }
        // Same number written differently (+995… vs 5…) still counts as one person.
        val people = calls.map { it.number.filter(Char::isDigit).takeLast(9) }.distinct().size
        if (people > 1) {
            // Several callers: show who was last and open the list instead of guessing whom to call.
            banner.text = getString(R.string.missed_banner_many, missed.name, people - 1)
            banner.visibility = View.VISIBLE
            banner.setOnClickListener {
                startActivity(Intent(this, CallsActivity::class.java))
            }
            return
        }
        // "at 16:12" today; "yesterday at 16:12" / "2 days ago at …" later, never a bare 11/20/26
        val time = android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date(missed.date))
        val now = System.currentTimeMillis()
        val today = android.text.format.DateUtils.isToday(missed.date)
        val day = android.text.format.DateUtils.getRelativeTimeSpanString(
            missed.date, now, android.text.format.DateUtils.DAY_IN_MILLIS
        ).toString().let { d -> if (d.any(Char::isDigit)) d else d.lowercase() }  // "Yesterday" -> "yesterday", keep "Nov 20"
        banner.text = when {
            calls.size > 1 -> getString(R.string.missed_banner_repeat, missed.name, calls.size)
            today -> getString(R.string.missed_banner, missed.name, time)
            else -> getString(R.string.missed_banner_day, missed.name, day, time)
        }
        banner.visibility = View.VISIBLE
        banner.setOnClickListener {
            Ui.confirm(this, getString(R.string.confirm_call, missed.name), missed.number, who = missed.name) {
                // Calling back answers the missed call, so the banner and badge clear.
                prefs().edit().putLong("missed_seen", System.currentTimeMillis()).apply()
                Apps.call(this, missed.number)
            }
        }
    }

    /** Order matters: left to right, top to bottom, two per row. */
    private fun tileSpecs(): List<TileSpec> = listOf(
        TileSpec("call", getString(R.string.tile_call), Ui.GREEN, filled = true,
            iconRes = R.drawable.ic_tile_call) { a ->
            a.startActivity(Intent(a, DialActivity::class.java))
        },
        TileSpec("contacts", getString(R.string.tile_contacts), Ui.BLUE,
            iconRes = R.drawable.ic_tile_contacts) { a ->
            a.startActivity(Intent(a, ContactsActivity::class.java))
        },
        TileSpec("calls", getString(R.string.tile_calls), Ui.GREEN,
            iconRes = R.drawable.ic_tile_recent) { a ->
            a.startActivity(Intent(a, CallsActivity::class.java))
        },
        TileSpec("camera", getString(R.string.tile_camera), Ui.BROWN,
            iconRes = R.drawable.ic_tile_camera) { a ->
            a.startActivity(Intent(a, CameraActivity::class.java))
        },
        TileSpec("messages", getString(R.string.tile_messages), Ui.PURPLE,
            iconRes = R.drawable.ic_tile_messages) { a ->
            if (Sms.isApp(a)) a.startActivity(Intent(a, MessagesActivity::class.java)) else Apps.openSms(a)
        },
    ) + (
        // Full-width row under the built-ins, only once the caregiver pinned someone.
        if (Favourites.list(this).isEmpty()) emptyList() else listOf(
            TileSpec(WIDE, getString(R.string.tile_favourites), Ui.TERRACOTTA, filled = true,
                iconRes = R.drawable.ic_tile_favourites) { a ->
                a.startActivity(Intent(a, FavouritesActivity::class.java))
            }
        )
    ) + store.apps().map { pkg ->
        // Apps the caregiver picked; the id is the package, never a built-in id.
        val label = Apps.label(this, pkg)
        TileSpec("app:$pkg", label, Ui.INK, pkg = pkg) { a -> Apps.launchOrSay(a, pkg, label) }
    }

    // ------------------------------------------------- flight-safety systems

    /**
     * Ask once per install, never on every return to the home screen: a denial
     * loop in front of an 87-year-old is worse than degraded behaviour. The
     * caregiver screen can request again at any time.
     */
    private fun askPermissions() {
        val p = prefs()
        if (p.getBoolean("perm_asked", false)) return
        val wanted = listOf(
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.READ_CALL_LOG,
            Manifest.permission.READ_PHONE_STATE
        )
        val missing = wanted.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        p.edit().putBoolean("perm_asked", true).apply()
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private fun showSafeMode() {
        ready = false
        val message = Ui.text(this, getString(R.string.safe_mode), 26f, Ui.INK, true)
        setContentView(Ui.page(this, null, Ui.scroll(this, message, true),
            Ui.bigButton(this, getString(R.string.retry), Ui.GREEN, 30f, 110) {
                prefs().edit().putInt("crash_streak", 0).apply()
                recreate()
            },
            Ui.bigButton(this, getString(R.string.caregiver_settings), Ui.CARD, 26f, 84) {
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_SETTINGS))
                } catch (e: Exception) {
                    // nothing else we can do here
                }
            },
            Ui.bigButton(this, getString(R.string.caregiver), Ui.CARD, 26f, 84) {
                startActivity(Intent(this, CaregiverActivity::class.java))
            }
        ))
    }
}
