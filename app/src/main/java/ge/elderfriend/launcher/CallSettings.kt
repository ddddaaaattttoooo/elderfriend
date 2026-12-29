package ge.elderfriend.launcher

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.LinearLayout

/** The call and contact choices, used in setup and in caregiver mode. */
object CallSettings {
    const val REQUEST = 40
    private var askedAt = 0L
    private var asked = RoleManager.ROLE_DIALER

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("elder", Context.MODE_PRIVATE)

    fun loud(ctx: Context) = prefs(ctx).getBoolean("loud_calls", false)

    /** True while Elderfriend is the phone app, so calls open in its own call screen. */
    fun isPhoneApp(ctx: Context): Boolean =
        ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_DIALER) == true

    private fun canBe(ctx: Context, role: String): Boolean =
        ctx.getSystemService(RoleManager::class.java)?.isRoleAvailable(role) == true

    private fun canBePhoneApp(ctx: Context) = canBe(ctx, RoleManager.ROLE_DIALER)

    fun askForSms(activity: Activity) = ask(activity, RoleManager.ROLE_SMS)

    fun rows(activity: Activity, redraw: () -> Unit): LinearLayout {
        val phoneApp = isPhoneApp(activity)
        val rows = mutableListOf<LinearLayout>()
        if (canBePhoneApp(activity)) rows += Ui.tickRow(activity, activity.getString(R.string.call_screen), phoneApp,
            activity.getString(R.string.call_screen_note)) { on ->
            if (on) ask(activity) else openDefaults(activity)  // only Android's own page can pick another phone app
            redraw()
        }
        if (canBe(activity, RoleManager.ROLE_SMS)) rows += Ui.tickRow(activity, activity.getString(R.string.messages_app), Sms.isApp(activity),
            activity.getString(R.string.messages_app_note)) { on ->
            if (on) askForSms(activity) else openDefaults(activity)
            redraw()
        }
        rows += Ui.tickRow(activity, activity.getString(R.string.loud_calls), loud(activity),
            activity.getString(R.string.loud_calls_note)) { prefs(activity).edit().putBoolean("loud_calls", it).apply() }
        if (canBePhoneApp(activity)) rows += Ui.tickRow(activity, activity.getString(R.string.contacts_only),
            phoneApp && People.contactsOnly(activity),
            activity.getString(R.string.contacts_only_note, activity.getString(R.string.tile_calls))) { on ->
            People.setContactsOnly(activity, on)
            if (on && !phoneApp) ask(activity)  // only the phone app may silence calls
            redraw()
        }
        // tapping goes to the next choice, like the text size
        val places = listOf(SimContacts.BOTH to R.string.sim_and_phone, SimContacts.SIM to R.string.sim_only, SimContacts.PHONE to R.string.phone_only)
        val now = places.indexOfFirst { it.first == SimContacts.place(activity) }.coerceAtLeast(0)
        rows += Ui.row(activity, activity.getString(R.string.save_contacts_on), activity.getString(places[now].second),
            sub = if (places[now].first == SimContacts.SIM) activity.getString(R.string.sim_only_note) else null) {
            SimContacts.setPlace(activity, places[(now + 1) % places.size].first)
            redraw()
        }
        return Ui.group(activity, rows)
    }

    private fun ask(activity: Activity, wanted: String = RoleManager.ROLE_DIALER) {
        asked = wanted
        askedAt = SystemClock.elapsedRealtime()
        try {
            val role = activity.getSystemService(RoleManager::class.java)
            @Suppress("DEPRECATION")
            activity.startActivityForResult(role.createRequestRoleIntent(wanted), REQUEST)
        } catch (e: Exception) {
            openDefaults(activity)
        }
    }

    /** After two refusals Android answers "no" by itself without asking: open its settings page instead. */
    fun onResult(activity: Activity, requestCode: Int) {
        if (requestCode == REQUEST && activity.getSystemService(RoleManager::class.java)?.isRoleHeld(asked) != true && SystemClock.elapsedRealtime() - askedAt < 700) openDefaults(activity)
    }

    private fun openDefaults(activity: Activity) {
        try {
            activity.startActivity(Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (e: Exception) {
            Ui.info(activity, activity.getString(R.string.unknown))
        }
    }
}
