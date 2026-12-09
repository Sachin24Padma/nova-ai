package com.nova.ai.tools

import android.accessibilityservice.AccessibilityService
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import android.view.KeyEvent
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolArgException
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.bool
import com.nova.ai.agent.int
import com.nova.ai.agent.reqInt
import com.nova.ai.agent.reqStr
import com.nova.ai.agent.str
import com.nova.ai.device.InstalledApps
import com.nova.ai.device.IntentLauncher
import com.nova.ai.device.NovaAccessibilityService
import com.nova.ai.device.NovaNotificationListener
import com.nova.ai.util.DateParsing
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.JsonObject
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

class LaunchAppTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val launcher: IntentLauncher,
) : NovaTool {
    override val name = "launch_app"
    override val title = "Launch app"
    override val description = "Open an installed app by its name (e.g. YouTube, Calculator, WhatsApp)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("app_name", "string", "App name as shown on the home screen"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val query = args.reqStr("app_name")
        val match = InstalledApps.bestMatch(InstalledApps.list(context), query)
            ?: return ToolResult.fail("No installed app matches \"$query\".")
        val intent = context.packageManager.getLaunchIntentForPackage(match.packageName)
            ?: return ToolResult.fail("${match.label} can't be opened directly.")
        return launcher.launch(intent, "open ${match.label}", ctx)
    }
}

class ListAppsTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "list_apps"
    override val title = "List installed apps"
    override val description = "List launchable apps installed on the phone, optionally filtered by text."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("filter", "string", "Text to filter app names", required = false))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val filter = args.str("filter")
        val apps = InstalledApps.list(context).filter { filter == null || it.label.contains(filter, ignoreCase = true) }
        if (apps.isEmpty()) return ToolResult.ok("No matching apps.")
        return ToolResult.ok("${apps.size} app(s): " + apps.take(120).joinToString { it.label })
    }
}

class OpenSettingsTool @Inject constructor(private val launcher: IntentLauncher) : NovaTool {
    override val name = "open_settings"
    override val title = "Open settings screen"
    override val description = "Open a system settings screen. Android doesn't let apps toggle Wi-Fi, Bluetooth, mobile data or airplane mode directly — open the screen instead."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("screen", "string", "One of: main, wifi, bluetooth, mobile_data, airplane, display, sound, battery, location, apps, notifications, accessibility, storage, date_time, security, nfc, developer"),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val screen = args.reqStr("screen").lowercase().replace(' ', '_').replace('-', '_')
        val action = when (screen) {
            "wifi", "wi_fi" -> Settings.ACTION_WIFI_SETTINGS
            "bluetooth" -> Settings.ACTION_BLUETOOTH_SETTINGS
            "mobile_data", "data", "network" -> Settings.ACTION_DATA_ROAMING_SETTINGS
            "airplane", "airplane_mode", "flight_mode" -> Settings.ACTION_AIRPLANE_MODE_SETTINGS
            "display", "brightness" -> Settings.ACTION_DISPLAY_SETTINGS
            "sound", "volume" -> Settings.ACTION_SOUND_SETTINGS
            "battery", "battery_saver" -> Settings.ACTION_BATTERY_SAVER_SETTINGS
            "location", "gps" -> Settings.ACTION_LOCATION_SOURCE_SETTINGS
            "apps", "applications" -> Settings.ACTION_APPLICATION_SETTINGS
            "notifications" -> Settings.ACTION_APP_NOTIFICATION_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "storage" -> Settings.ACTION_INTERNAL_STORAGE_SETTINGS
            "date_time", "date", "time" -> Settings.ACTION_DATE_SETTINGS
            "security", "lock_screen" -> Settings.ACTION_SECURITY_SETTINGS
            "nfc" -> Settings.ACTION_NFC_SETTINGS
            "developer", "developer_options" -> Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
            "main", "settings" -> Settings.ACTION_SETTINGS
            else -> throw ToolArgException("unknown settings screen '$screen'")
        }
        val intent = Intent(action)
        if (action == Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, launcher.packageName())
        }
        return launcher.launch(intent, "open ${screen.replace('_', ' ')} settings", ctx)
    }
}

class OpenUrlTool @Inject constructor(private val launcher: IntentLauncher) : NovaTool {
    override val name = "open_url"
    override val title = "Open website"
    override val description = "Open a web page in the user's browser."
    override val category = ToolCategory.WEB
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("url", "string", "Full http(s) URL"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        var url = args.reqStr("url").trim()
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        val uri = Uri.parse(url)
        if (uri.host.isNullOrBlank()) throw ToolArgException("'$url' is not a valid web address")
        return launcher.launch(Intent(Intent.ACTION_VIEW, uri), "open $url", ctx)
    }
}

class SetAlarmTool @Inject constructor(private val launcher: IntentLauncher) : NovaTool {
    override val name = "set_alarm"
    override val title = "Set alarm"
    override val description = "Ask the phone's Clock app to set an alarm."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(
        ToolParam("hour", "integer", "Hour 0-23"),
        ToolParam("minute", "integer", "Minute 0-59"),
        ToolParam("label", "string", "Alarm label", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val hour = args.reqInt("hour")
        val minute = args.int("minute") ?: 0
        if (hour !in 0..23 || minute !in 0..59) throw ToolArgException("time must be between 00:00 and 23:59")
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        args.str("label")?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        val time = "%02d:%02d".format(hour, minute)
        return launcher.launch(intent, "set an alarm for $time", ctx, "Alarm for $time sent to your Clock app.")
    }
}

class SetTimerTool @Inject constructor(private val launcher: IntentLauncher) : NovaTool {
    override val name = "set_timer"
    override val title = "Set timer"
    override val description = "Start a countdown timer in the Clock app."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("seconds", "integer", "Timer length in seconds (1-86400)"),
        ToolParam("label", "string", "Timer label", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val seconds = args.reqInt("seconds")
        if (seconds !in 1..86_400) throw ToolArgException("seconds must be 1-86400")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        args.str("label")?.let { intent.putExtra(AlarmClock.EXTRA_MESSAGE, it) }
        return launcher.launch(intent, "start a ${seconds}s timer", ctx, "Timer for ${seconds}s sent to your Clock app.")
    }
}

class CalendarEventTool @Inject constructor(private val launcher: IntentLauncher) : NovaTool {
    override val name = "create_calendar_event"
    override val title = "Create calendar event"
    override val description = "Open the calendar app with a new event pre-filled; the user taps Save to confirm."
    override val category = ToolCategory.PRODUCTIVITY
    override val risk = RiskLevel.LOW
    override val params = listOf(
        ToolParam("title", "string", "Event title"),
        ToolParam("start", "string", "Start, ISO local YYYY-MM-DDTHH:MM"),
        ToolParam("end", "string", "End, ISO local YYYY-MM-DDTHH:MM (default +1h)", required = false),
        ToolParam("location", "string", "Location", required = false),
        ToolParam("description", "string", "Notes", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val start = DateParsing.parseLocal(args.reqStr("start")) ?: throw ToolArgException("start must be YYYY-MM-DDTHH:MM")
        val end = args.str("end")?.let { DateParsing.parseLocal(it) } ?: (start + 3_600_000L)
        val intent = Intent(Intent.ACTION_INSERT)
            .setData(CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, args.reqStr("title"))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)
        args.str("location")?.let { intent.putExtra(CalendarContract.Events.EVENT_LOCATION, it) }
        args.str("description")?.let { intent.putExtra(CalendarContract.Events.DESCRIPTION, it) }
        val whenText = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(start))
        return launcher.launch(intent, "add the event to your calendar", ctx, "Calendar opened with the event pre-filled for $whenText — tap Save to confirm.")
    }
}

class MediaControlTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "media_control"
    override val title = "Media control"
    override val description = "Control whatever app is currently playing media."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("action", "string", "play, pause, toggle, next, previous, stop"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val action = args.reqStr("action").lowercase()
        val code = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "toggle", "play_pause" -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            else -> throw ToolArgException("unknown media action '$action'")
        }
        val audio = context.getSystemService(AudioManager::class.java)
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        val playing = audio.isMusicActive
        return ToolResult.ok("Sent '$action' to the active media app. Music is currently ${if (playing) "playing" else "not playing"}.")
    }
}

class VolumeTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "set_volume"
    override val title = "Set volume"
    override val description = "Set media, ring, alarm or notification volume as a percentage."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(
        ToolParam("stream", "string", "music, ring, alarm or notification"),
        ToolParam("percent", "integer", "0-100"),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val stream = when (args.reqStr("stream").lowercase()) {
            "music", "media" -> AudioManager.STREAM_MUSIC
            "ring", "ringer", "ringtone" -> AudioManager.STREAM_RING
            "alarm" -> AudioManager.STREAM_ALARM
            "notification", "notifications" -> AudioManager.STREAM_NOTIFICATION
            else -> throw ToolArgException("stream must be music, ring, alarm or notification")
        }
        val percent = args.reqInt("percent").coerceIn(0, 100)
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(stream)
        val index = Math.round(max * percent / 100f)
        audio.setStreamVolume(stream, index, AudioManager.FLAG_SHOW_UI)
        val actual = audio.getStreamVolume(stream)
        return if (actual == index) {
            ToolResult.ok("Volume set to $percent% ($actual/$max).")
        } else {
            ToolResult.fail("Android kept the volume at $actual/$max (Do Not Disturb or a system policy may block changes).")
        }
    }
}

class FlashlightTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "flashlight"
    override val title = "Flashlight"
    override val description = "Turn the camera flashlight on or off."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("on", "boolean", "true to turn on, false to turn off"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val on = args.bool("on") ?: throw ToolArgException("'on' must be true or false")
        val camera = context.getSystemService(CameraManager::class.java)
        val id = camera.cameraIdList.firstOrNull { cid ->
            camera.getCameraCharacteristics(cid).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return ToolResult.fail("This phone has no flashlight available.")
        camera.setTorchMode(id, on)
        return ToolResult.ok("Flashlight turned ${if (on) "on" else "off"}.")
    }
}

class BatteryTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "battery_status"
    override val title = "Battery status"
    override val description = "Read battery level, charging state, temperature and health."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = emptyList<ToolParam>()

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val s = BatteryReader.read(context) ?: return ToolResult.fail("Battery information is unavailable.")
        return ToolResult.ok(
            "Battery ${s.percent}%, ${if (s.charging) "charging (${s.plugged})" else "not charging"}, " +
                "temperature ${"%.1f".format(s.temperatureC)}°C, health ${s.health}.",
        )
    }
}

data class BatterySnapshot(val percent: Int, val charging: Boolean, val plugged: String, val temperatureC: Float, val health: String)

object BatteryReader {
    fun read(context: Context): BatterySnapshot? {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return null
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "wireless"
            else -> "unplugged"
        }
        val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "overheating"
            BatteryManager.BATTERY_HEALTH_DEAD -> "dead"
            BatteryManager.BATTERY_HEALTH_COLD -> "cold"
            else -> "unknown"
        }
        return BatterySnapshot(
            percent = level * 100 / scale,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            plugged = plugged,
            temperatureC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f,
            health = health,
        )
    }
}

class DeviceInfoTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "device_info"
    override val title = "Device information"
    override val description = "Read phone model, Android version, memory and storage."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = emptyList<ToolParam>()

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val am = context.getSystemService(ActivityManager::class.java)
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val stat = StatFs(context.filesDir.absolutePath)
        val gb = 1024.0 * 1024 * 1024
        val metrics = context.resources.displayMetrics
        return ToolResult.ok(
            buildString {
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("RAM: %.1f GB free of %.1f GB".format(mem.availMem / gb, mem.totalMem / gb))
                appendLine("Storage: %.1f GB free of %.1f GB".format(stat.availableBytes / gb, stat.totalBytes / gb))
                append("Screen: ${metrics.widthPixels}×${metrics.heightPixels} px")
            },
        )
    }
}

class ClipboardCopyTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "clipboard_copy"
    override val title = "Copy to clipboard"
    override val description = "Copy text to the clipboard (the user is shown a confirmation)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(ToolParam("text", "string", "Text to copy"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val text = args.reqStr("text")
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText("NOVA", text))
        return ToolResult.ok("Copied ${text.length} characters to the clipboard.")
    }
}

class ClipboardReadTool @Inject constructor(@ApplicationContext private val context: Context) : NovaTool {
    override val name = "clipboard_read"
    override val title = "Read clipboard"
    override val description = "Read the current clipboard text (Android only allows this while NOVA is on screen)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.MEDIUM
    override val params = emptyList<ToolParam>()

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        if (ctx.background) return ToolResult.fail("Android blocks clipboard reading in the background.")
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        return if (text.isNullOrBlank()) ToolResult.fail("The clipboard is empty or not readable right now.") else ToolResult.ok(text.take(8000))
    }
}

class ShareTextTool @Inject constructor(private val launcher: IntentLauncher) : NovaTool {
    override val name = "share_text"
    override val title = "Share text"
    override val description = "Open the Android share sheet to send text to another app (user picks the app)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.LOW
    override val params = listOf(ToolParam("text", "string", "Text to share"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, args.reqStr("text"))
        return launcher.launch(Intent.createChooser(send, "Share via"), "share the text", ctx, "Share sheet opened — pick an app to send it.")
    }
}

class GlobalActionTool @Inject constructor() : NovaTool {
    override val name = "system_navigation"
    override val title = "System navigation"
    override val description = "Perform a system action via NOVA's optional accessibility service: back, home, recents, notifications, quick_settings, lock_screen, screenshot."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.HIGH
    override val params = listOf(ToolParam("action", "string", "back, home, recents, notifications, quick_settings, lock_screen, screenshot"))

    override fun unavailableReason(context: Context): String? =
        if (NovaAccessibilityService.instance == null) {
            "System navigation needs NOVA's accessibility service. Enable it in NOVA → Permissions → Accessibility."
        } else {
            null
        }

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val service = NovaAccessibilityService.instance ?: return ToolResult.fail("Accessibility service is not running.")
        val action = args.reqStr("action").lowercase()
        val code = when (action) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents", "recent_apps" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            "lock_screen", "lock" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN else return ToolResult.fail("Lock screen action needs Android 9+.")
            "screenshot" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT else return ToolResult.fail("Screenshot action needs Android 9+.")
            else -> throw ToolArgException("unknown action '$action'")
        }
        return if (service.performGlobalAction(code)) ToolResult.ok("Performed '$action'.") else ToolResult.fail("Android refused the '$action' action.")
    }
}

class ReadNotificationsTool @Inject constructor() : NovaTool {
    override val name = "read_notifications"
    override val title = "Read notifications"
    override val description = "Read the user's current notifications (requires notification access)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.HIGH
    override val params = listOf(ToolParam("app", "string", "Only from this app", required = false))

    override fun unavailableReason(context: Context): String? =
        if (NovaNotificationListener.instance == null) "Reading notifications needs Notification access. Grant it in NOVA → Permissions." else null

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val listener = NovaNotificationListener.instance ?: return ToolResult.fail("Notification access is not active.")
        val app = args.str("app")
        val items = listener.current().filter { app == null || it.appLabel.contains(app, true) || it.packageName.contains(app, true) }
        if (items.isEmpty()) return ToolResult.ok("No notifications${app?.let { " from $it" } ?: ""}.")
        return ToolResult.ok(items.take(25).joinToString("\n") { "• ${it.appLabel}: ${it.title} — ${it.text.take(200)}" })
    }
}

class ClearNotificationsTool @Inject constructor() : NovaTool {
    override val name = "clear_notifications"
    override val title = "Clear notifications"
    override val description = "Dismiss clearable notifications, optionally only from one app (requires notification access)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.HIGH
    override val params = listOf(ToolParam("app", "string", "Only from this app", required = false))

    override fun unavailableReason(context: Context): String? =
        if (NovaNotificationListener.instance == null) "Clearing notifications needs Notification access. Grant it in NOVA → Permissions." else null

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val listener = NovaNotificationListener.instance ?: return ToolResult.fail("Notification access is not active.")
        val count = listener.dismiss(args.str("app"))
        return ToolResult.ok("Dismissed $count notification(s).")
    }
}
