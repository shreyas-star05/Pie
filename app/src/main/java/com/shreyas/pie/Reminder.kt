package com.shreyas.pie

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.shreyas.pie.core.PieData
import com.shreyas.pie.core.ReminderTime
import com.shreyas.pie.core.Stats
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** The evening nudge: rings once a day at the chosen time, only if nothing was logged that day. */
object Reminder {
    private const val CHANNEL = "daily"
    const val ACTION_FIRE = "com.shreyas.pie.REMINDER"

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 1,
        Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** Sets (or clears) the next nudge. A 10-minute window needs no special alarm permission. */
    fun schedule(ctx: Context, d: PieData) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        am.cancel(pi)
        if (!d.reminderOn || !d.loggedIn) return
        val next = ReminderTime.next(ZonedDateTime.now(), d.reminderMinute).toInstant().toEpochMilli()
        am.setWindow(AlarmManager.RTC_WAKEUP, next, 10 * 60_000L, pi)
    }

    fun canNotify(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    fun notify(ctx: Context) {
        if (!canNotify(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 2,
            Intent(ctx, MainActivity::class.java).setAction(Shortcuts.ADD_EXPENSE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pie)
            .setContentTitle("Logged today's spends?")
            .setContentText("Nothing in Pie for today yet. Tap to add, it takes a few seconds.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(7, n)
        } catch (e: SecurityException) {
            // notifications were switched off for Pie: nothing to do
        }
    }
}

/** Rings the nudge, and sets it again after a restart, an app update or a clock change. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ctx = context.applicationContext
        val done = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val d = Repo.get(ctx).data.value
                if (intent.action == Reminder.ACTION_FIRE && d.loggedIn && d.reminderOn &&
                    !Stats.loggedOn(d.entries, LocalDate.now(), ZoneId.systemDefault())
                ) {
                    Reminder.notify(ctx)
                }
                if (intent.action == BillReminder.ACTION_FIRE) BillReminder.notify(ctx, BillReminder.linesFor(d))
                Reminder.schedule(ctx, d)
                BillReminder.schedule(ctx, d)
            } finally {
                done.finish()
            }
        }
    }
}
