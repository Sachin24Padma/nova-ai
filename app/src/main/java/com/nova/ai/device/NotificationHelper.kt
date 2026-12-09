package com.nova.ai.device

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.nova.ai.MainActivity
import com.nova.ai.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationHelper @Inject constructor(@ApplicationContext private val context: Context) {

    private val ids = AtomicInteger((System.currentTimeMillis() % 100_000).toInt())

    fun createChannels() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CH_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Reminders you asked NOVA to set"
                },
                NotificationChannel(CH_AUTOMATIONS, "Automations", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Automation results and failures"
                },
                NotificationChannel(CH_ACTIONS, "Action requests", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Actions an automation needs you to tap to complete"
                },
                NotificationChannel(CH_LISTENING, "Hands-free voice", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown the whole time NOVA's microphone is listening for \"Nova\", and while the morning greeting plays"
                },
            ),
        )
    }

    fun canPost(): Boolean {
        val permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun appIntent(route: String? = null): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (route != null) putExtra(MainActivity.EXTRA_ROUTE, route)
        }
        return PendingIntent.getActivity(
            context,
            route.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** Returns false if notifications are not permitted, so callers can report honestly. */
    fun post(channel: String, title: String, text: String, route: String? = null, id: Int = ids.incrementAndGet()): Boolean {
        if (!canPost()) return false
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(appIntent(route))
            .setPriority(if (channel == CH_AUTOMATIONS) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(id, notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    /** Background code may not start activities, so it posts a tap-to-run notification instead. */
    fun actionRequest(label: String, target: Intent): Boolean {
        if (!canPost()) return false
        val pending = PendingIntent.getActivity(
            context,
            ids.incrementAndGet(),
            target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CH_ACTIONS)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle("NOVA automation")
            .setContentText("Tap to $label")
            .setAutoCancel(true)
            .setContentIntent(pending)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return try {
            NotificationManagerCompat.from(context).notify(ids.incrementAndGet(), notification)
            true
        } catch (e: SecurityException) {
            false
        }
    }

    companion object {
        const val CH_REMINDERS = "nova_reminders"
        const val CH_AUTOMATIONS = "nova_automations"
        const val CH_ACTIONS = "nova_actions"
        const val CH_LISTENING = "nova_listening"
    }
}
