package com.example.workoutlog_androidstudio

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/**
 * The optional weekly "time to weigh in" reminder (Profile -> Weight). Off
 * until switched on. Saved on the phone only: a day of the week and a time.
 */
object WeightReminderStore {
    private const val PREFS = "weight_reminder"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DAY = "day"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_LAST_WEIGHED = "last_weighed"

    private var prefs: SharedPreferences? = null

    var enabled by mutableStateOf(false)
        private set
    var day by mutableStateOf(DayOfWeek.SUNDAY)
        private set
    var hour by mutableStateOf(8)
        private set
    var minute by mutableStateOf(0)
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        enabled = p.getBoolean(KEY_ENABLED, false)
        day = runCatching { DayOfWeek.of(p.getInt(KEY_DAY, DayOfWeek.SUNDAY.value)) }.getOrDefault(DayOfWeek.SUNDAY)
        hour = p.getInt(KEY_HOUR, 8).coerceIn(0, 23)
        minute = p.getInt(KEY_MINUTE, 0).coerceIn(0, 59)
    }

    /** Changes any of the settings and re-arms (or cancels) the alarm. */
    fun update(context: Context, enabled: Boolean? = null, day: DayOfWeek? = null, hour: Int? = null, minute: Int? = null) {
        init(context)
        enabled?.let { this.enabled = it }
        day?.let { this.day = it }
        hour?.let { this.hour = it }
        minute?.let { this.minute = it }
        prefs?.edit()
            ?.putBoolean(KEY_ENABLED, this.enabled)
            ?.putInt(KEY_DAY, this.day.value)
            ?.putInt(KEY_HOUR, this.hour)
            ?.putInt(KEY_MINUTE, this.minute)
            ?.apply()
        WeightReminderScheduler.reschedule(context)
    }

    /** The date (ISO) of the newest weigh-in, remembered so the reminder can say how long ago it was. */
    fun setLastWeighed(context: Context, iso: String?) {
        init(context)
        prefs?.edit()?.putString(KEY_LAST_WEIGHED, iso)?.apply()
    }

    fun lastWeighed(context: Context): String? {
        init(context)
        return prefs?.getString(KEY_LAST_WEIGHED, null)
    }
}

/**
 * Schedules exactly one alarm - the next reminder. When it fires,
 * [GymReminderReceiver] (which already handles reboots and time changes for
 * the gym reminder) shows the notification and schedules the one after.
 * Inexact, so it may be a few minutes late; needs no special permission.
 */
object WeightReminderScheduler {
    const val ACTION_FIRE = "com.example.workoutlog_androidstudio.WEIGHT_REMINDER_FIRE"
    private const val REQUEST_CODE = 4200

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, GymReminderReceiver::class.java).setAction(ACTION_FIRE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    fun cancel(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.cancel(pendingIntent(context))
    }

    fun reschedule(context: Context) {
        cancel(context)
        WeightReminderStore.init(context)
        if (!WeightReminderStore.enabled) return

        val now = LocalDateTime.now()
        var next = now.toLocalDate()
            .with(TemporalAdjusters.nextOrSame(WeightReminderStore.day))
            .atTime(WeightReminderStore.hour, WeightReminderStore.minute)
        if (!next.isAfter(now)) next = next.plusWeeks(1)

        val triggerAt = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pendingIntent(context))
        Log.d("WeightReminder", "Next reminder at $next")
    }
}

/** Shows the weigh-in reminder notification (called from [GymReminderReceiver]). */
object WeightReminderNotifier {
    private const val CHANNEL_ID = "weight_reminders"
    private const val NOTIFICATION_ID = 4201

    fun showIfDue(context: Context) {
        WeightReminderStore.init(context)
        if (!WeightReminderStore.enabled) return
        val last = WeightReminderStore.lastWeighed(context)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val daysAgo = last?.let { ChronoUnit.DAYS.between(it, LocalDate.now()) }
        // Already weighed in today: nothing to remind about.
        if (daysAgo != null && daysAgo <= 0L) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Weigh-in reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A weekly nudge to log your weight"
            }
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        val body = when {
            daysAgo == null -> "Log your weight to see your progress. Takes 3 seconds."
            daysAgo == 1L -> "Last weighed yesterday. Takes 3 seconds."
            else -> "Last weighed $daysAgo days ago. Takes 3 seconds."
        }
        val openApp = PendingIntent.getActivity(
            context, 4202,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_workout)
            .setColor(AppAccent.toArgb())
            .setContentTitle("Time to weigh in")
            .setContentText(body)
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w("WeightReminder", "Notification permission missing", e)
        }
    }
}
