package ge.elderfriend.launcher

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import java.util.Calendar

/** Medicine reminders: daily times (minutes after midnight) set by the caregiver. */
object Reminders {
    private const val KEY = "reminders"
    private const val CHANNEL = "medicine"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    fun times(ctx: Context): List<Int> =
        prefs(ctx).getString(KEY, "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }.filter { it in 0 until 1440 }.distinct().sorted()

    fun setTimes(ctx: Context, times: List<Int>) {
        val old = times(ctx)
        old.forEach { cancel(ctx, it) }
        prefs(ctx).edit().putString(KEY, times.distinct().sorted().joinToString(",")).apply()
        scheduleAll(ctx)
    }

    fun label(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

    fun scheduleAll(ctx: Context) = times(ctx).forEach { schedule(ctx, it) }

    private fun pending(ctx: Context, minutes: Int): PendingIntent = PendingIntent.getBroadcast(
        ctx, minutes,
        Intent(ctx, ReminderReceiver::class.java).putExtra("minutes", minutes),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun cancel(ctx: Context, minutes: Int) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, minutes))
    }

    fun schedule(ctx: Context, minutes: Int) {
        val at = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutes / 60)
            set(Calendar.MINUTE, minutes % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }.timeInMillis
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx, minutes)
        // An alarm clock is exact and survives Doze; fall back to an inexact one if exact alarms are not allowed.
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(at, pi), pi)
        } catch (e: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun notify(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true)
        })
        val open = PendingIntent.getActivity(
            ctx, 0,
            Intent(ctx, ReminderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(ctx.getString(R.string.reminder_title))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(1, n) }
    }
}

/** Fires at a reminder time (and after a reboot): shows the reminder, then books tomorrow's. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        // Alarms are booked in absolute time, so a reboot, update, clock or time-zone change re-books them.
        if (intent.action in listOf(
                Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
                Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED
            )
        ) {
            Reminders.scheduleAll(ctx)
            return
        }
        val minutes = intent.getIntExtra("minutes", -1)
        if (minutes !in Reminders.times(ctx)) return
        Reminders.notify(ctx)
        // Also open the screen directly: works while Elderfriend (the home screen) is in front,
        // and covers phones where notifications are blocked.
        runCatching { ctx.startActivity(Intent(ctx, ReminderActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        Reminders.schedule(ctx, minutes)
    }
}
