package com.nova.ai.device

import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import com.nova.ai.automation.NotificationTriggerHandler
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

data class NotificationSnapshot(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postTime: Long,
)

/**
 * Active only after the user grants Notification access. Used to (a) read/clear
 * notifications when the user asks and (b) fire notification-triggered automations.
 * Nothing is uploaded; notification content stays on the device unless the user
 * asks NOVA to summarise it with a cloud model.
 */
class NovaNotificationListener : NotificationListenerService() {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface ListenerEntryPoint {
        fun triggers(): NotificationTriggerHandler
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        instance = null
    }

    override fun onDestroy() {
        instance = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName || sbn.isOngoing) return
        val snapshot = snapshotOf(this, sbn)
        val handler = EntryPointAccessors.fromApplication(applicationContext, ListenerEntryPoint::class.java).triggers()
        scope.launch { runCatching { handler.onNotification(snapshot) } }
    }

    fun current(): List<NotificationSnapshot> =
        (activeNotifications ?: emptyArray())
            .filter { it.packageName != packageName }
            .map { snapshotOf(this, it) }
            .sortedByDescending { it.postTime }

    fun dismiss(appQuery: String?): Int {
        val targets = (activeNotifications ?: emptyArray()).filter { sbn ->
            sbn.packageName != packageName && sbn.isClearable && (
                appQuery.isNullOrBlank() ||
                    snapshotOf(this, sbn).appLabel.contains(appQuery, ignoreCase = true) ||
                    sbn.packageName.contains(appQuery, ignoreCase = true)
                )
        }
        targets.forEach { cancelNotification(it.key) }
        return targets.size
    }

    companion object {
        @Volatile
        var instance: NovaNotificationListener? = null
            private set

        fun isEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun snapshotOf(context: Context, sbn: StatusBarNotification): NotificationSnapshot {
            val extras = sbn.notification.extras
            val label = runCatching {
                val pm = context.packageManager
                pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, PackageManager.GET_META_DATA)).toString()
            }.getOrDefault(sbn.packageName)
            return NotificationSnapshot(
                key = sbn.key,
                packageName = sbn.packageName,
                appLabel = label,
                title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty(),
                text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty(),
                postTime = sbn.postTime,
            )
        }
    }
}
