package com.nova.ai.greeting

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.nova.ai.device.NotificationHelper
import com.nova.ai.productivity.ReceiverEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private val greetingScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

class GreetingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ep = EntryPointAccessors.fromApplication(context.applicationContext, ReceiverEntryPoint::class.java)
        val pending = goAsync()
        greetingScope.launch {
            try {
                // Re-arm tomorrow first so a failure today never stops the routine.
                ep.greetingScheduler().apply()
                try {
                    ContextCompat.startForegroundService(context, Intent(context, GreetingService::class.java))
                } catch (e: Exception) {
                    // Android refused to start the service (restricted background). Fall back to a notification.
                    ep.notifications().post(NotificationHelper.CH_REMINDERS, "Good morning!", "Open NOVA and ask for today's weather.", route = "home")
                }
            } finally {
                pending.finish()
            }
        }
    }
}
