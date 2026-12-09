package com.nova.ai.greeting

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.nova.ai.data.settings.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Arms (or cancels) the single daily greeting alarm according to Settings. */
@Singleton
class GreetingScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsRepository,
) {
    private val alarmManager get() = context.getSystemService(AlarmManager::class.java)

    private fun pending(): PendingIntent = PendingIntent.getBroadcast(
        context, 7001, Intent(context, GreetingReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun exactAllowed() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()

    suspend fun apply() {
        val s = settings.current()
        if (!s.greetingEnabled) {
            alarmManager.cancel(pending())
            return
        }
        val at = GreetingText.nextTrigger(System.currentTimeMillis(), s.greetingTime)
        if (exactAllowed()) alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending())
        else alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending())
    }
}
