package com.nova.ai.automation

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.nova.ai.data.db.WorkflowDao
import com.nova.ai.data.db.WorkflowEntity
import com.nova.ai.device.NotificationSnapshot
import com.nova.ai.tools.BatteryReader
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDateTime
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Battery-conscious scheduling through WorkManager: no permanent background service,
 * no wake-locks of our own. Android may defer work slightly in Doze.
 */
@Singleton
class WorkflowScheduler @Inject constructor(@ApplicationContext private val context: Context) {

    private val wm get() = WorkManager.getInstance(context)

    fun schedule(wf: WorkflowEntity, hasBatteryWorkflows: Boolean) {
        wm.cancelUniqueWork(name(wf.id))
        if (wf.enabled) {
            val t = WorkflowCodec.trigger(wf.triggerJson)
            val data = workDataOf(WorkflowWorker.KEY_ID to wf.id, WorkflowWorker.KEY_TRIGGER to t.type)
            when (t.type) {
                TriggerType.DAILY -> {
                    val delay = TriggerMath.delayUntilNext(t.time ?: "08:00", t.days, LocalDateTime.now())
                    val request = PeriodicWorkRequestBuilder<WorkflowWorker>(1, TimeUnit.DAYS)
                        .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                        .setInputData(data)
                        .addTag(TAG)
                        .build()
                    wm.enqueueUniquePeriodicWork(name(wf.id), ExistingPeriodicWorkPolicy.UPDATE, request)
                }
                TriggerType.INTERVAL -> {
                    val minutes = (t.intervalMinutes ?: 60).coerceAtLeast(15).toLong()
                    val request = PeriodicWorkRequestBuilder<WorkflowWorker>(minutes, TimeUnit.MINUTES)
                        .setInitialDelay(minutes, TimeUnit.MINUTES)
                        .setInputData(data)
                        .addTag(TAG)
                        .build()
                    wm.enqueueUniquePeriodicWork(name(wf.id), ExistingPeriodicWorkPolicy.UPDATE, request)
                }
                else -> Unit
            }
        }
        updateBatteryMonitor(hasBatteryWorkflows)
    }

    fun cancel(id: Long) = wm.cancelUniqueWork(name(id))

    fun enqueueNow(id: Long, trigger: String) {
        val request = OneTimeWorkRequestBuilder<WorkflowWorker>()
            .setInputData(workDataOf(WorkflowWorker.KEY_ID to id, WorkflowWorker.KEY_TRIGGER to trigger))
            .addTag(TAG)
            .build()
        wm.enqueueUniqueWork("wf_now_$id", ExistingWorkPolicy.KEEP, request)
    }

    fun updateBatteryMonitor(enabled: Boolean) {
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<BatteryMonitorWorker>(15, TimeUnit.MINUTES).addTag(TAG).build()
            wm.enqueueUniquePeriodicWork(BATTERY_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
        } else {
            wm.cancelUniqueWork(BATTERY_WORK)
        }
    }

    private fun name(id: Long) = "wf_$id"

    private companion object {
        const val TAG = "nova_workflow"
        const val BATTERY_WORK = "nova_battery_monitor"
    }
}

@HiltWorker
class WorkflowWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val engine: WorkflowEngine,
    private val dao: WorkflowDao,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_ID, -1)
        val trigger = inputData.getString(KEY_TRIGGER) ?: "scheduled"
        val wf = dao.get(id) ?: return Result.success()
        if (!wf.enabled) return Result.success()
        if (trigger == TriggerType.DAILY) {
            val t = WorkflowCodec.trigger(wf.triggerJson)
            if (!TriggerMath.isAllowedDay(t.days, LocalDateTime.now().dayOfWeek)) return Result.success()
        }
        engine.run(id, trigger, background = true)
        return Result.success()
    }

    companion object {
        const val KEY_ID = "workflow_id"
        const val KEY_TRIGGER = "trigger"
    }
}

/** Checks battery every ~15 min; fires each battery_low workflow once per discharge cycle. */
@HiltWorker
class BatteryMonitorWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val engine: WorkflowEngine,
    private val dao: WorkflowDao,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val battery = BatteryReader.read(applicationContext) ?: return Result.success()
        val prefs = applicationContext.getSharedPreferences("nova_battery_triggers", Context.MODE_PRIVATE)
        dao.enabledByTrigger(TriggerType.BATTERY_LOW).forEach { wf ->
            val threshold = WorkflowCodec.trigger(wf.triggerJson).batteryBelow ?: 20
            val key = "fired_${wf.id}"
            val fired = prefs.getBoolean(key, false)
            if (!fired && !battery.charging && battery.percent < threshold) {
                prefs.edit().putBoolean(key, true).apply()
                engine.run(wf.id, "battery ${battery.percent}%", background = true)
            } else if (fired && (battery.charging || battery.percent >= threshold + 5)) {
                prefs.edit().putBoolean(key, false).apply()
            }
        }
        return Result.success()
    }
}

/** Matches incoming notifications (from the optional listener) against notification-triggered workflows. */
@Singleton
class NotificationTriggerHandler @Inject constructor(
    private val dao: WorkflowDao,
    private val scheduler: WorkflowScheduler,
) {
    private val lastFired = ConcurrentHashMap<Long, Long>()

    suspend fun onNotification(n: NotificationSnapshot) {
        val now = System.currentTimeMillis()
        dao.enabledByTrigger(TriggerType.NOTIFICATION).forEach { wf ->
            val t = WorkflowCodec.trigger(wf.triggerJson)
            val appOk = t.notificationApp.isNullOrBlank() ||
                n.appLabel.contains(t.notificationApp, true) || n.packageName.contains(t.notificationApp, true)
            val keywordOk = t.notificationKeyword.isNullOrBlank() ||
                n.title.contains(t.notificationKeyword, true) || n.text.contains(t.notificationKeyword, true)
            val rateOk = now - (lastFired[wf.id] ?: 0L) > 60_000L
            if (appOk && keywordOk && rateOk && !(t.notificationApp.isNullOrBlank() && t.notificationKeyword.isNullOrBlank())) {
                lastFired[wf.id] = now
                scheduler.enqueueNow(wf.id, "notification from ${n.appLabel}")
            }
        }
    }
}
