package ge.elderfriend.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.telecom.Call
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.text.SpannableString
import android.text.format.DateUtils
import android.text.style.ImageSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The call screen: the red phone from the logo, the person, and two or three big buttons. Shows over the lock
 * screen. Leaving it with Back or Home doesn't end the call; the home screen has a way back.
 */
@Suppress("DEPRECATION")  // Call.state: its replacement needs Android 12
class CallActivity : ElderActivity() {
    private val ui = Handler(Looper.getMainLooper())
    private val refresh = { render() }
    private var drawn: List<Any?> = emptyList()
    private var call: Call? = null
    private var state = -1
    private var changedAt = 0L
    private var keypad = false
    private var typed = ""
    private var timer: TextView? = null
    private var ended = false
    private var nearEar: PowerManager.WakeLock? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = android.media.AudioManager.STREAM_VOICE_CALL
        val power = getSystemService(PowerManager::class.java)
        if (power.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            nearEar = power.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "elderfriend:call").apply { setReferenceCounted(false) }
        }
        Calls.listen(refresh)
        render()
    }

    override fun onStart() {
        super.onStart()
        visible = true
        render()
        ui.post(tick)
    }

    override fun onStop() {
        visible = false
        ui.removeCallbacks(tick)
        ui.removeCallbacks(sayName)
        nearEar?.release()
        super.onStop()
    }

    override fun onDestroy() {
        Calls.unlisten(refresh)
        ui.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    /** Back must not decide about a ringing phone. */
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        when {
            state == Call.STATE_RINGING -> {}
            keypad -> { keypad = false; render() }
            else -> finish()
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            val from = call?.details?.connectTimeMillis ?: 0L
            if (from > 0) timer?.text = DateUtils.formatElapsedTime(((System.currentTimeMillis() - from) / 1000).coerceAtLeast(0))
            ui.postDelayed(this, 1_000)
        }
    }

    /** With "Read aloud" on, says who is calling again and again while it rings. */
    private val sayName = object : Runnable {
        override fun run() {
            val c = call ?: return
            Speech.say(this@CallActivity, name(c) + " " + getString(R.string.is_calling))
            ui.postDelayed(this, 6_000)
        }
    }

    private fun name(c: Call): String =
        Calls.person(c).name ?: Calls.number(c.details).ifEmpty { getString(R.string.unknown_caller) }

    private fun render() {
        if (isFinishing || ended) return
        val now = Calls.current()
        if (now == null) return end()
        if (now !== call || now.state != state) {
            changedAt = SystemClock.elapsedRealtime()
            keypad = keypad && now === call && now.state == Call.STATE_ACTIVE
            if (now !== call) typed = ""
            ui.removeCallbacks(sayName)
            Speech.hush()
        }
        call = now
        state = now.state
        val speaker = Calls.service?.speaker == true
        val inCall = state != Call.STATE_RINGING && state != Call.STATE_SELECT_PHONE_ACCOUNT
        // screen off at the ear, but not with the speaker on: the phone is in the hand or on the table
        nearEar?.let { if (inCall && !speaker && visible) it.acquire(4 * 60 * 60 * 1000L) else it.release() }
        val key = listOf(now, state, Calls.person(now), speaker, keypad, visible)
        if (key == drawn) return
        drawn = key
        timer = null
        setContentView(when {
            state == Call.STATE_SELECT_PHONE_ACCOUNT -> chooseSim(now)
            state == Call.STATE_RINGING -> Ui.page(this, null, who(now, getString(R.string.is_calling), true),
                button(R.string.answer, R.drawable.ic_tile_call, Ui.GREEN, 36f, 126) { now.answer(VideoProfile.STATE_AUDIO_ONLY) },
                button(R.string.hang_up, R.drawable.ic_hang_up, Ui.RED, 28f, 90) { now.reject(false, null) })
            else -> Ui.page(this, null,
                if (keypad) keys(now) else who(now, if (state == Call.STATE_ACTIVE) "" else getString(R.string.calling), false),
                pair(speaker, now), button(R.string.hang_up, R.drawable.ic_hang_up, Ui.RED, 36f, 116) { now.disconnect() })
        })
        if (state == Call.STATE_RINGING && visible) {
            ui.removeCallbacks(sayName)
            if (Speech.enabled(this)) ui.postDelayed(sayName, 800)
        }
        if (visible) { ui.removeCallbacks(tick); ui.post(tick) }
    }

    /** A call that was running says so when it ends; one that only rang just closes. */
    private fun end() {
        ended = true
        nearEar?.release()
        ui.removeCallbacksAndMessages(null)
        Speech.hush()
        val last = call
        if (last == null || state == Call.STATE_RINGING || !visible) return finish()
        val text = Ui.text(this, getString(R.string.call_ended), 38f, Ui.INK, true)
        setContentView(Ui.page(this, null, Ui.scroll(this, text, true)))
        ui.postDelayed({ finish() }, 1_500)
    }

    /** The red phone, the photo or first letter, the name, and a line below. */
    private fun who(c: Call, line: String, ringing: Boolean): View {
        val person = Calls.person(c)
        val name = name(c)
        val photo = (resources.configuration.screenHeightDp - 535).coerceIn(90, 210)
        val below = Ui.text(this, line, 26f, if (ringing) Ui.SOFT else Ui.GREEN, true)
        if (state == Call.STATE_ACTIVE) timer = below
        return Ui.scroll(this, LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(RedPhone(context, ringing), LinearLayout.LayoutParams(MATCH_PARENT, Ui.dp(context, 112)))
            addView(Ui.avatar(context, name, person.photo, photo), LinearLayout.LayoutParams(Ui.dp(context, photo), Ui.dp(context, photo)))
            addView(Ui.text(context, name, if (name.length > 14) 34f else 48f, Ui.INK, true).apply {
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, Ui.matchWrap(12, context))
            // a saved person still shows the number, so two "Nino"s can be told apart
            if (ringing && person.name != null) addView(Ui.text(context, Calls.number(c.details), 20f, Ui.SOFT), Ui.matchWrap(2, context))
            addView(below, Ui.matchWrap(6, context))
        }, true)
    }

    private fun pair(speaker: Boolean, c: Call): View = LinearLayout(this).apply {
        val gap = Ui.dp(context, 10)
        addView(button(R.string.speaker, R.drawable.ic_speaker, if (speaker) Ui.GREEN else Ui.CARD, 21f, 84) {
            Calls.service?.setSpeaker(!speaker)
        }.apply { isSelected = speaker }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        addView(button(R.string.keypad, R.drawable.ic_keypad, if (keypad) Ui.GREEN else Ui.CARD, 21f, 84) {
            if (c.state == Call.STATE_ACTIVE) { keypad = !keypad; render() }
        }.apply { isSelected = keypad }, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).also { it.marginStart = gap })
    }

    /** For "press 1 for…" menus. */
    private fun keys(c: Call): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        val shown = Ui.text(context, typed, 34f, Ui.INK, true).apply {
            maxLines = 1
            textDirection = View.TEXT_DIRECTION_LTR
            minHeight = Ui.dp(context, 56)
        }
        addView(shown, Ui.matchWrap())
        addView(Ui.keypad(context) { key ->
            if (key == '+') return@keypad
            typed = (typed + key).takeLast(16)
            shown.text = typed
            c.playDtmfTone(key)
            ui.postDelayed({ c.stopDtmfTone() }, 180)
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    /** Two SIM cards and no default one: Android waits until one is picked. */
    private fun chooseSim(c: Call): View {
        val accounts: List<PhoneAccountHandle> =
            (c.details.intentExtras ?: Bundle.EMPTY).getParcelableArrayList<PhoneAccountHandle>(Call.AVAILABLE_PHONE_ACCOUNTS).orEmpty()
                .ifEmpty { c.details.extras?.getParcelableArrayList<PhoneAccountHandle>(Call.AVAILABLE_PHONE_ACCOUNTS).orEmpty() }
                .ifEmpty { try { getSystemService(TelecomManager::class.java).callCapablePhoneAccounts } catch (e: SecurityException) { emptyList() } }
        val telecom = getSystemService(TelecomManager::class.java)
        val buttons = accounts.mapIndexed { i, account ->
            val label = try { telecom.getPhoneAccount(account)?.label } catch (e: Exception) { null }
            Ui.bigButton(this, "${i + 1}. ${label ?: "SIM ${i + 1}"}", Ui.GREEN, 28f, 100) { guarded { c.phoneAccountSelected(account, false) } }
        }
        return Ui.page(this, null, who(c, "SIM?", false), *buttons.toTypedArray(),
            button(R.string.hang_up, R.drawable.ic_hang_up, Ui.RED, 28f, 84) { c.disconnect() })
    }

    /** The buttons change places when a call is answered: a shaky second tap must not hang up. */
    private fun guarded(action: () -> Unit) {
        if (SystemClock.elapsedRealtime() - changedAt > 900) action()
    }

    private fun button(label: Int, icon: Int, bg: Int, size: Float, height: Int, onClick: () -> Unit): Button {
        val text = getString(label)
        val image = getDrawable(icon)!!.mutate().apply {
            setTint(Ui.onColor(bg))
            val px = (size * 1.25f * resources.displayMetrics.scaledDensity * Ui.scale(this@CallActivity)).toInt()
            setBounds(0, 0, px, px)
        }
        val withIcon = SpannableString("i  $text").apply { setSpan(ImageSpan(image, ImageSpan.ALIGN_CENTER), 0, 1, 0) }
        return Ui.bigButton(this, withIcon, bg, size, height) { guarded(onClick) }.apply { contentDescription = text }
    }

    companion object {
        var visible = false
            private set
    }
}

/** The phone from the logo; while [ringing] it shakes, with ring lines on both sides. */
private class RedPhone(ctx: Context, private val ringing: Boolean) : View(ctx) {
    private val phone = ctx.getDrawable(R.drawable.red_phone)!!
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#FFD4553A")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = Ui.dp(ctx, 5).toFloat()
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        val h = height * 0.94f
        val w = h * phone.intrinsicWidth / phone.intrinsicHeight
        val t = SystemClock.uptimeMillis() % 1_800
        val shaking = ringing && t < 1_000 && android.animation.ValueAnimator.areAnimatorsEnabled()
        canvas.save()
        canvas.translate(width / 2f, height / 2f)
        if (shaking) canvas.rotate(6f * kotlin.math.sin(t / 1_000f * 2 * Math.PI.toFloat() * 7))
        phone.setBounds((-w / 2).toInt(), (-h / 2).toInt(), (w / 2).toInt(), (h / 2).toInt())
        phone.draw(canvas)
        canvas.restore()
        if (!ringing) return
        for (i in 0..1) {
            val r = w * 0.62f + i * Ui.dp(context, 17)
            val cx = width / 2f
            val cy = height / 2f
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, -18f, 36f, false, line)
            canvas.drawArc(cx - r, cy - r, cx + r, cy + r, 162f, 36f, false, line)
        }
        postInvalidateDelayed(33)
    }
}
