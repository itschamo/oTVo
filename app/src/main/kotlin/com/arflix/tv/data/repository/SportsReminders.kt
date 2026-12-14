package com.arflix.tv.data.repository

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.arflix.tv.MainActivity
import com.arflix.tv.R
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * A reminder for one upcoming match or guide programme: fires [offsetMin] minutes before [startMs]
 * and opens [channelId] ([channelName] is shown). [source] is [SportsReminders.SOURCE_SPORTS] or [SportsReminders.SOURCE_EPG].
 */
data class SportsReminder(
    val id: String, val title: String, val startMs: Long, val offsetMin: Int, val channelId: String?,
    val channelName: String? = null, val source: String = SportsReminders.SOURCE_SPORTS,
) {
    val fireAtMs: Long get() = startMs - offsetMin * 60_000L
}

/**
 * Reminders (Sports matches and any upcoming TV guide programme): only the active ones, a few
 * bytes each in SharedPreferences (kept across app kills and reboots), one AlarmManager alarm
 * each and [SportsReminderReceiver] on time. No background service. Alarms are re-armed at app
 * start and by [SportsReminderBootReceiver] after a reboot or an app update.
 * A reminder whose programme has started is purged on every read.
 */
object SportsReminders {
    private const val V2 = "v2\t" // format marker: start, offset, channel id, channel name, source, title
    const val SOURCE_SPORTS = "sports"
    const val SOURCE_EPG = "epg"
    private const val PREFS = "otvo_sports_reminders"
    private const val NOTIFICATION_CHANNEL = "otvo_sports_reminders"
    const val EXTRA_ID = "otvo_reminder_id"
    const val EXTRA_CHANNEL = "otvo_reminder_channel"
    val OFFSETS_MIN = listOf(0, 5, 15, 30, 60, 120)

    /** Active reminders by event id (cards and the Sports Hero show a bell). */
    val active = MutableStateFlow<Map<String, SportsReminder>>(emptyMap())
    /** A reminder that fired while oTVo was on screen: shown as the in-app OSD. */
    val due = MutableStateFlow<SportsReminder?>(null)
    /** Channel to open in Live TV (OSD "Watch" or the notification). */
    val playRequest = MutableStateFlow<String?>(null)
    /** Set by MainActivity onStart/onStop. */
    @Volatile var appVisible = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Reminder id of the guide programme starting at [startMs] on [channelId]. */
    fun epgId(channelId: String, startMs: Long) = "epg:$channelId|$startMs"

    private fun encode(r: SportsReminder) = V2 + listOf(r.startMs, r.offsetMin, r.channelId.orEmpty(),
        r.channelName.orEmpty().replace('\t', ' '), r.source.replace('\t', ' '), r.title).joinToString("\t")

    private fun decode(id: String, raw: String?): SportsReminder? {
        if (raw != null && raw.startsWith(V2)) {
            val p = raw.substring(V2.length).split('\t', limit = 6)
            if (p.size < 6) return null
            return SportsReminder(id, p[5], p[0].toLongOrNull() ?: return null, p[1].toIntOrNull() ?: return null,
                p[2].ifBlank { null }, p[3].ifBlank { null }, p[4].ifBlank { SOURCE_SPORTS })
        }
        // Format of the first Sports reminders, still read.
        val parts = raw?.split('\t', limit = 4) ?: return null
        if (parts.size < 4) return null
        return SportsReminder(id, parts[3], parts[0].toLongOrNull() ?: return null, parts[1].toIntOrNull() ?: return null, parts[2].ifBlank { null })
    }

    /** Reads the active reminders and drops those whose match has started. Call off the main thread. */
    fun load(context: Context, now: Long = System.currentTimeMillis()): Map<String, SportsReminder> {
        val prefs = prefs(context)
        val all = prefs.all.mapNotNull { (id, raw) -> decode(id, raw as? String) }
        val stale = all.filter { it.startMs <= now }
        if (stale.isNotEmpty()) prefs.edit().apply { stale.forEach { remove(it.id) } }.apply()
        return (all - stale.toSet()).associateBy { it.id }.also { active.value = it }
    }

    /** App start: purge, then re-arm every alarm (alarms do not survive a reboot or a force stop). */
    fun rescheduleAll(context: Context) {
        load(context).values.forEach { schedule(context, it) }
    }

    fun set(context: Context, reminder: SportsReminder) {
        prefs(context).edit().putString(reminder.id, encode(reminder)).apply()
        active.value = active.value + (reminder.id to reminder)
        schedule(context, reminder)
    }

    fun cancel(context: Context, id: String) {
        prefs(context).edit().remove(id).apply()
        active.value = active.value - id
        alarmManager(context)?.cancel(pending(context, id))
    }

    /** The fired reminder, removed from storage (one-shot). */
    internal fun take(context: Context, id: String): SportsReminder? {
        val reminder = decode(id, prefs(context).getString(id, null)) ?: return null
        prefs(context).edit().remove(id).apply()
        active.value = active.value - id
        return reminder
    }

    private fun alarmManager(context: Context) = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager

    private fun pending(context: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        // The data URI makes each reminder's PendingIntent distinct (request codes could collide).
        Intent(context, SportsReminderReceiver::class.java).setData(Uri.parse("otvo-reminder:" + Uri.encode(id))).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun schedule(context: Context, reminder: SportsReminder) {
        val manager = alarmManager(context) ?: return
        val intent = pending(context, reminder.id)
        val at = reminder.fireAtMs.coerceAtLeast(System.currentTimeMillis() + 1_000L)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        try {
            if (exact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } catch (_: SecurityException) {
            // SCHEDULE_EXACT_ALARM revoked between the check and the call: inexact is still fine.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    /** oTVo in the background: a system notification that opens the match's channel. */
    internal fun notify(context: Context, reminder: SportsReminder) {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(NOTIFICATION_CHANNEL, context.getString(R.string.sports_reminder_channel_name), NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).setData(Uri.parse("otvo-reminder:" + Uri.encode(reminder.id)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .apply { reminder.channelId?.let { putExtra(EXTRA_CHANNEL, it) } },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(reminder.startMs))
        val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(reminder.title)
            .setContentText(listOfNotNull(reminder.channelName, context.getString(R.string.sports_reminder_starts_at, time)).joinToString(" · "))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .apply { if (reminder.channelId != null) addAction(0, context.getString(R.string.sports_reminder_watch), open) }
            .build()
        try {
            manager.notify(reminder.id.hashCode(), notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS refused (Android 13+): nothing else to do.
        }
    }
}

/** Fires one reminder: the OSD when oTVo is on screen, otherwise a notification. */
class SportsReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(SportsReminders.EXTRA_ID) ?: return
        // A tiny preferences file: reading it here is cheaper than a goAsync hop.
        val reminder = SportsReminders.take(context, id) ?: return
        if (SportsReminders.appVisible) SportsReminders.due.value = reminder
        else SportsReminders.notify(context, reminder)
    }
}

/** Alarms do not survive a reboot nor an app update: re-arm every stored reminder (expired ones are purged). */
class SportsReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        SportsReminders.rescheduleAll(context)
    }
}
