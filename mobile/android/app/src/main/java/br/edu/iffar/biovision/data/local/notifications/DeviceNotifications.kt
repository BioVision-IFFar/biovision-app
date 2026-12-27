package br.edu.iffar.biovision.data.local.notifications

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import br.edu.iffar.biovision.MainActivity
import br.edu.iffar.biovision.R

object DeviceNotifications {
    const val EXTRA_ID = "notification_id"
    private const val EVENTS = "biovision_events"
    private const val TASKS = "biovision_tasks"
    private const val AIR_EVENTS = "biovision_air_events"
    private const val AIR_TASKS = "biovision_air_tasks"

    private fun channels(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(EVENTS, "Descobertas e resultados", NotificationManager.IMPORTANCE_DEFAULT))
            manager.createNotificationChannel(NotificationChannel(TASKS, "Tarefas em andamento", NotificationManager.IMPORTANCE_LOW))
            manager.createNotificationChannel(NotificationChannel(AIR_EVENTS, "BioVision AIR · Resultados", NotificationManager.IMPORTANCE_DEFAULT))
            manager.createNotificationChannel(NotificationChannel(AIR_TASKS, "BioVision AIR · Em andamento", NotificationManager.IMPORTANCE_LOW))
        }
    }

    fun build(context: Context, item: LocalNotification, ongoing: Boolean = false): Notification {
        channels(context)
        val intent = Intent(context, MainActivity::class.java)
            .setData(Uri.parse("biovision://notification/${item.id}"))
            .putExtra(EXTRA_ID, item.id)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val channel = if (item.kind == "air") { if (ongoing) AIR_TASKS else AIR_EVENTS }
            else { if (ongoing) TASKS else EVENTS }
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(item.title).setContentText(item.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(item.message))
            .setContentIntent(pending).setAutoCancel(!ongoing).setOngoing(ongoing)
            .setOnlyAlertOnce(ongoing)
            .apply { if (ongoing) setProgress(100, item.progress.coerceAtLeast(0), item.progress < 0) }
            .build()
    }

    fun show(context: Context, item: LocalNotification) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
                Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        runCatching {
            context.getSystemService(NotificationManager::class.java).notify(item.id, 0, build(context, item))
        }
    }

    fun cancel(context: Context, id: String) {
        context.getSystemService(NotificationManager::class.java).cancel(id, 0)
    }
}
