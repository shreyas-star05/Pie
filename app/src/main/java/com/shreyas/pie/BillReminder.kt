package com.shreyas.pie

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.shreyas.pie.core.Bills
import com.shreyas.pie.core.PieData
import com.shreyas.pie.core.ReminderTime
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Card bill nudges: a check every morning at 10:00. A card nudges on its statement day, 3 days before
 * the due date, on the due date and the day after, only while its bill isn't ticked as paid.
 */
object BillReminder {
    private const val CHANNEL = "bills"
    const val ACTION_FIRE = "com.shreyas.pie.BILLS"
    const val OPEN_CARDS = "com.shreyas.pie.CARDS"
    const val MINUTE = 10 * 60

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 3,
        Intent(ctx, ReminderReceiver::class.java).setAction(ACTION_FIRE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(ctx: Context, d: PieData) {
        val am = ctx.getSystemService(AlarmManager::class.java) ?: return
        val pi = pending(ctx)
        am.cancel(pi)
        if (!d.cardReminders || !d.loggedIn || d.cards.isEmpty()) return
        val next = ReminderTime.next(ZonedDateTime.now(), MINUTE).toInstant().toEpochMilli()
        am.setWindow(AlarmManager.RTC_WAKEUP, next, 10 * 60_000L, pi)
    }

    /** The lines to show this morning, or none. */
    fun linesFor(d: PieData, today: LocalDate = LocalDate.now()): List<String> =
        if (!d.loggedIn || !d.cardReminders) emptyList()
        else Bills.statuses(d.cards, d.billsPaid, today).filter { Bills.nudgeToday(it, today) }.map { Bills.line(it) }

    fun notify(ctx: Context, lines: List<String>) {
        if (lines.isEmpty() || !Reminder.canNotify(ctx)) return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Card bill reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 4,
            Intent(ctx, MainActivity::class.java).setAction(OPEN_CARDS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val title = if (lines.size == 1) "Card bill to pay" else "${lines.size} card bills to pay"
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pie)
            .setContentTitle(title)
            .setContentText(lines.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n") + "\nTick it in Pie once it's paid."))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(8, n)
        } catch (e: SecurityException) {
            // notifications were switched off for Pie: nothing to do
        }
    }
}
