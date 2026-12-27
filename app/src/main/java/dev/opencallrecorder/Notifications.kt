package dev.opencallrecorder

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.opencallrecorder.sync.CloudProblem
import dev.opencallrecorder.ui.MainActivity
import dev.opencallrecorder.ui.text

object Notifications {
    const val CALL_ID = 1
    private const val PROBLEM_ID = 2
    private const val SYNC_ID = 3
    private const val UPDATE_ID = 4
    private const val CALL_CHANNEL = "call"
    private const val PROBLEM_CHANNEL = "problem"
    private const val UPDATE_CHANNEL = "update"

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CALL_CHANNEL, context.getString(R.string.channel_call), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(PROBLEM_CHANNEL, context.getString(R.string.channel_problem), NotificationManager.IMPORTANCE_DEFAULT),
        )
        manager.createNotificationChannel(
            NotificationChannel(UPDATE_CHANNEL, context.getString(R.string.channel_update), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    fun recording(context: Context, startedAt: Long): Notification = call(context)
        .setContentTitle(context.getString(R.string.notification_recording))
        .setWhen(startedAt)
        .setUsesChronometer(true)
        .addAction(0, context.getString(R.string.stop), action(context, CallService.ACTION_STOP))
        .build()

    fun notRecording(context: Context): Notification = call(context)
        .setContentTitle(context.getString(R.string.notification_not_recording))
        .addAction(0, context.getString(R.string.record), action(context, CallService.ACTION_RECORD))
        .build()

    fun update(context: Context, version: String) = show(
        context,
        UPDATE_ID,
        NotificationCompat.Builder(context, UPDATE_CHANNEL)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle(context.getString(R.string.update_available, version))
            .setContentText(context.getString(R.string.update_tap))
            .setContentIntent(openApp(context, MainActivity.UPDATE))
            .setAutoCancel(true)
            .build(),
    )

    fun syncProblem(context: Context, problem: CloudProblem) =
        problem(context, R.string.sync_failed, problem.text, SYNC_ID, MainActivity.SYNC)

    fun problem(context: Context, title: Int, text: Int, id: Int = PROBLEM_ID, screen: String? = null) = show(
        context,
        id,
        NotificationCompat.Builder(context, PROBLEM_CHANNEL)
            .setSmallIcon(R.drawable.ic_record)
            .setContentTitle(context.getString(title))
            .setContentText(context.getString(text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(text)))
            .setContentIntent(openApp(context, screen))
            .setAutoCancel(true)
            .build(),
    )

    @SuppressLint("MissingPermission") // Without the permission Android drops it, which is fine.
    fun show(context: Context, id: Int, notification: Notification) =
        NotificationManagerCompat.from(context).notify(id, notification)

    fun cancelCall(context: Context) = NotificationManagerCompat.from(context).cancel(CALL_ID)

    private fun call(context: Context) = NotificationCompat.Builder(context, CALL_CHANNEL)
        .setSmallIcon(R.drawable.ic_record)
        .setOngoing(true)
        .setContentIntent(openApp(context))
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)

    private fun openApp(context: Context, screen: String? = null) = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).setAction(screen), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(context: Context, name: String) = PendingIntent.getBroadcast(
        context, 0, Intent(name).setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE,
    )
}
