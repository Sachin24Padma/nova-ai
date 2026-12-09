package com.nova.ai

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.device.NotificationHelper
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class NovaApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory
    @Inject lateinit var notifications: NotificationHelper
    @Inject lateinit var logs: ActivityLogRepository
    @Inject lateinit var settings: SettingsRepository
    @Inject lateinit var diagnostics: com.nova.ai.diagnostics.Diagnostics
    @Inject lateinit var greeting: com.nova.ai.greeting.GreetingScheduler

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        diagnostics.installCrashLogger()
        notifications.createChannels()
        appScope.launch {
            runCatching { logs.prune(settings.current().logRetentionDays) }
            runCatching { greeting.apply() }
        }
    }
}
