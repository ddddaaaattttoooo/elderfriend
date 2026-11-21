package ge.elderfriend.launcher

import android.app.Activity
import android.app.NotificationManager
import android.graphics.Color
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout

/** Full-screen "Time for your medicine" with one big OK. Rings until OK, at most one minute. */
class ReminderActivity : Activity() {
    private var ring: Ringtone? = null
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        val pad = Ui.dp(this, 20)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            setPadding(pad, pad, pad, pad)
        }
        val message = getString(R.string.reminder_title)
        root.addView(Ui.text(this, "💊", 90f), LinearLayout.LayoutParams(-1, -2))
        root.addView(Ui.text(this, message, 40f, Color.WHITE, true), LinearLayout.LayoutParams(-1, -2).also {
            it.setMargins(0, pad, 0, pad * 2)
        })
        root.addView(Ui.bigButton(this, getString(R.string.reminder_ok), Color.parseColor("#FF146C3A"), 40f, 160) { finish() },
            LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        getSystemService(NotificationManager::class.java).cancel(1)
        ring = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.apply {
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            isLooping = true
            runCatching { play() }
        }
        Speech.say(this, message)
        handler.postDelayed({ ring?.stop() }, 60_000)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        ring?.stop()
        super.onDestroy()
    }
}
