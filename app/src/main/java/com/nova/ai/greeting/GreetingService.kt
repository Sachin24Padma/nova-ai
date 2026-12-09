package com.nova.ai.greeting

import android.app.Notification
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.nova.ai.R
import com.nova.ai.data.ActivityLogRepository
import com.nova.ai.data.LogCategory
import com.nova.ai.data.settings.SettingsRepository
import com.nova.ai.device.NotificationHelper
import com.nova.ai.tools.WeatherService
import com.nova.ai.voice.TtsController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar
import javax.inject.Inject

/** Short-lived service: fetches today's weather, speaks the greeting aloud, then stops. Never records audio. */
@AndroidEntryPoint
class GreetingService : Service() {
    @Inject lateinit var tts: TtsController
    @Inject lateinit var weather: WeatherService
    @Inject lateinit var settingsRepo: SettingsRepository
    @Inject lateinit var logs: ActivityLogRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n: Notification = NotificationCompat.Builder(this, NotificationHelper.CH_LISTENING)
            .setSmallIcon(R.drawable.ic_stat_nova)
            .setContentTitle("NOVA — good morning")
            .setContentText("Reading today's greeting and weather")
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(4102, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(4102, n)
        }
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nova:greeting").apply { acquire(3 * 60 * 1000L) }
        scope.launch {
            try {
                val s = settingsRepo.current()
                val report = runCatching { withTimeoutOrNull(15_000) { weather.forCity(null) } }.getOrNull()
                val text = GreetingText.compose(
                    s.userName,
                    report?.sentence(),
                    if (s.friendMode) GreetingText.joke(Calendar.getInstance().get(Calendar.DAY_OF_YEAR)) else null,
                )
                tts.speakAndWait(text)
                logs.log(LogCategory.AGENT, "Morning greeting spoken", if (report != null) "Weather included" else "Weather unavailable", report != null)
            } finally {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        scope.cancel()
        super.onDestroy()
    }
}
