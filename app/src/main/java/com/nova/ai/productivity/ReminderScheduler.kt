package com.nova.ai.productivity

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nova.ai.data.db.ReminderDao
import com.nova.ai.data.db.ReminderEntity
import com.nova.ai.device.NotificationHelper
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reminders use AlarmManager so they fire on time even in Doze. Exact alarms are used when
 * the user allows them (Settings → Alarms & reminders); otherwise Android may delay a few minutes.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: ReminderDao,
) {
    private val alarmManager get() = context.getSystemService(AlarmManager::class.java)

    fun exactAlarmsAllowed(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    suspend fun create(text: String, triggerAt: Long): ReminderEntity {
        val entity = ReminderEntity(text = text, triggerAt = triggerAt, createdAt = System.currentTimeMillis())
        val saved = entity.copy(id = dao.insert(entity))
        schedule(saved)
        return saved
    }

    private fun pendingIntent(id: Long): PendingIntent = PendingIntent.getBroadcast(
        context,
        id.toInt(),
        Intent(context, ReminderReceiver::class.java).putExtra(ReminderReceiver.EXTRA_ID, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun schedule(reminder: ReminderEntity) {
        val pi = pendingIntent(reminder.id)
        if (exactAlarmsAllowed()) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAt, pi)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, reminder.triggerAt, pi)
        }
    }

    suspend fun cancel(id: Long) {
        alarmManager.cancel(pendingIntent(id))
        dao.delete(id)
    }

    /** After reboot: re-arm future reminders, deliver ones missed while the phone was off. */
    suspend fun rescheduleAll(notifications: NotificationHelper) {
        val now = System.currentTimeMillis()
        dao.pending().forEach { r ->
            if (r.triggerAt > now) {
                schedule(r)
            } else {
                notifications.post(NotificationHelper.CH_REMINDERS, "Missed reminder", r.text, route = "tasks", id = r.id.toInt())
                dao.markFired(r.id)
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReceiverEntryPoint {
    fun reminderDao(): ReminderDao
    fun reminderScheduler(): ReminderScheduler
    fun notifications(): NotificationHelper
    fun greetingScheduler(): com.nova.ai.greeting.GreetingScheduler
}

private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L)
        if (id < 0) return
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, ReceiverEntryPoint::class.java)
        val pending = goAsync()
        receiverScope.launch {
            try {
                val reminder = ep.reminderDao().get(id)
                if (reminder != null && !reminder.fired) {
                    ep.notifications().post(NotificationHelper.CH_REMINDERS, "Reminder", reminder.text, route = "tasks", id = id.toInt())
                    ep.reminderDao().markFired(id)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_ID = "reminder_id"
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, ReceiverEntryPoint::class.java)
        val pending = goAsync()
        receiverScope.launch {
            try {
                ep.reminderScheduler().rescheduleAll(ep.notifications())
                ep.greetingScheduler().apply()
            } finally {
                pending.finish()
            }
        }
    }
}
