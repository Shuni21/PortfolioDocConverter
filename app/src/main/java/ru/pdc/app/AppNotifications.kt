package ru.pdc.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat

/**
 * Канал и уведомления о длительной обработке (требование ТЗ):
 * прогресс во время конвертации и сообщение «всё готово» после неё.
 */
object AppNotifications {

    const val CHANNEL_ID = "portfolio_conversion"
    const val NOTIFICATION_ID = 1001

    /** Отдельный канал для сообщения о готовности — со звуком. */
    const val DONE_CHANNEL_ID = "portfolio_conversion_done"
    const val DONE_NOTIFICATION_ID = 1002

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.convert_notification_channel),
                    NotificationManager.IMPORTANCE_LOW
                )
                channel.setShowBadge(false)
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun ensureDoneChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (manager.getNotificationChannel(DONE_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    DONE_CHANNEL_ID,
                    context.getString(R.string.convert_notification_done_channel),
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                channel.setShowBadge(true)
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun progress(context: Context, percent: Int, text: String): Notification {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .setContentTitle(context.getString(R.string.convert_notification_title))
            .setContentText(text)
            .setProgress(100, percent, percent <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .build()
    }

    /** Уведомление «всё готово» — приходит, когда обработка завершилась. */
    fun completed(context: Context, text: String, contentIntent: PendingIntent? = null): Notification {
        ensureDoneChannel(context)
        val builder = NotificationCompat.Builder(context, DONE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .setContentTitle(context.getString(R.string.convert_notification_done_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        if (contentIntent != null) builder.setContentIntent(contentIntent)
        return builder.build()
    }

    fun notify(context: Context, notification: Notification) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, notification)
    }

    fun notifyCompleted(context: Context, notification: Notification) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(DONE_NOTIFICATION_ID, notification)
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(NOTIFICATION_ID)
    }

    fun cancelCompleted(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(DONE_NOTIFICATION_ID)
    }
}
