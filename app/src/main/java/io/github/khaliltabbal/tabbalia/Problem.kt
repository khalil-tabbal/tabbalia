package io.github.khaliltabbal.tabbalia

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import androidx.core.net.toUri

/** Phone setting that stops a reminder from ringing or showing, from most to least serious. */
enum class Problem(val message: Int) {
    NOTIFICATIONS(R.string.problem_notifications),
    EXACT_ALARMS(R.string.problem_exact_alarms),
    FULL_SCREEN(R.string.problem_full_screen),
    SILENT_ALARMS(R.string.problem_silent_alarms),
    ;

    private fun exists(context: Context): Boolean {
        val notifications = context.getSystemService(NotificationManager::class.java)
        return when (this) {
            NOTIFICATIONS -> {
                val channel = notifications.getNotificationChannel(AlarmNotification.CHANNEL)
                !notifications.areNotificationsEnabled() ||
                    channel != null && channel.importance < NotificationManager.IMPORTANCE_HIGH
            }

            EXACT_ALARMS -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                !context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

            FULL_SCREEN -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
                !notifications.canUseFullScreenIntent()

            SILENT_ALARMS ->
                context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0
        }
    }

    /** Opens the right setting directly. */
    @SuppressLint("InlinedApi") // A problem only exists on versions that have its setting.
    fun fix(context: Context): Intent {
        val app = "package:${context.packageName}".toUri()
        return when (this) {
            NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

            EXACT_ALARMS -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)
            FULL_SCREEN -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app)
            SILENT_ALARMS -> Intent(Settings.ACTION_SOUND_SETTINGS)
        }
    }

    companion object {
        /** A phone without reminders only needs its notifications, on time. */
        fun first(context: Context, use: Use = Use.MEDICINE): Problem? =
            entries.filter { use == Use.MEDICINE || it == NOTIFICATIONS || it == EXACT_ALARMS }.firstOrNull { it.exists(context) }
    }
}
