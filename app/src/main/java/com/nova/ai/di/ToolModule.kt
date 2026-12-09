package com.nova.ai.di

import com.nova.ai.agent.NovaTool
import com.nova.ai.tools.AskAiTool
import com.nova.ai.tools.FindContactTool
import com.nova.ai.tools.CallTool
import com.nova.ai.tools.SendSmsTool
import com.nova.ai.tools.SendEmailTool
import com.nova.ai.tools.WhatsAppTool
import com.nova.ai.tools.WeatherTool
import com.nova.ai.tools.BatteryTool
import com.nova.ai.tools.CalculatorTool
import com.nova.ai.tools.CalendarEventTool
import com.nova.ai.tools.ClearNotificationsTool
import com.nova.ai.tools.ClipboardCopyTool
import com.nova.ai.tools.ClipboardReadTool
import com.nova.ai.tools.CompleteTaskTool
import com.nova.ai.tools.CreateNoteTool
import com.nova.ai.tools.CreateTaskTool
import com.nova.ai.tools.CreateWorkflowTool
import com.nova.ai.tools.CurrentTimeTool
import com.nova.ai.tools.DeviceInfoTool
import com.nova.ai.tools.FetchWebpageTool
import com.nova.ai.tools.FlashlightTool
import com.nova.ai.tools.GlobalActionTool
import com.nova.ai.tools.HttpRequestTool
import com.nova.ai.tools.JsonAnalyzeTool
import com.nova.ai.tools.LaunchAppTool
import com.nova.ai.tools.ListAppsTool
import com.nova.ai.tools.ListDocumentsTool
import com.nova.ai.tools.ListRemindersTool
import com.nova.ai.tools.ListTasksTool
import com.nova.ai.tools.ListWorkflowsTool
import com.nova.ai.tools.MediaControlTool
import com.nova.ai.tools.NotifyTool
import com.nova.ai.tools.OpenSettingsTool
import com.nova.ai.tools.OpenUrlTool
import com.nova.ai.tools.ReadDocumentTool
import com.nova.ai.tools.ReadNotificationsTool
import com.nova.ai.tools.RunWorkflowTool
import com.nova.ai.tools.SaveMemoryTool
import com.nova.ai.tools.SearchKnowledgeTool
import com.nova.ai.tools.SearchNotesTool
import com.nova.ai.tools.SetAlarmTool
import com.nova.ai.tools.SetReminderTool
import com.nova.ai.tools.SetTimerTool
import com.nova.ai.tools.ShareTextTool
import com.nova.ai.tools.TranslateTool
import com.nova.ai.tools.UnitConvertTool
import com.nova.ai.tools.VolumeTool
import com.nova.ai.tools.WebSearchTool
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

/** Register a new built-in tool by adding one @Binds @IntoSet line here. */
@Module
@InstallIn(SingletonComponent::class)
abstract class ToolModule {
    // Device
    @Binds @IntoSet abstract fun launchApp(t: LaunchAppTool): NovaTool
    @Binds @IntoSet abstract fun listApps(t: ListAppsTool): NovaTool
    @Binds @IntoSet abstract fun openSettings(t: OpenSettingsTool): NovaTool
    @Binds @IntoSet abstract fun setAlarm(t: SetAlarmTool): NovaTool
    @Binds @IntoSet abstract fun setTimer(t: SetTimerTool): NovaTool
    @Binds @IntoSet abstract fun media(t: MediaControlTool): NovaTool
    @Binds @IntoSet abstract fun volume(t: VolumeTool): NovaTool
    @Binds @IntoSet abstract fun flashlight(t: FlashlightTool): NovaTool
    @Binds @IntoSet abstract fun battery(t: BatteryTool): NovaTool
    @Binds @IntoSet abstract fun deviceInfo(t: DeviceInfoTool): NovaTool
    @Binds @IntoSet abstract fun clipboardCopy(t: ClipboardCopyTool): NovaTool
    @Binds @IntoSet abstract fun clipboardRead(t: ClipboardReadTool): NovaTool
    @Binds @IntoSet abstract fun share(t: ShareTextTool): NovaTool
    @Binds @IntoSet abstract fun globalAction(t: GlobalActionTool): NovaTool
    @Binds @IntoSet abstract fun readNotifications(t: ReadNotificationsTool): NovaTool
    @Binds @IntoSet abstract fun clearNotifications(t: ClearNotificationsTool): NovaTool

    // Productivity
    @Binds @IntoSet abstract fun calendar(t: CalendarEventTool): NovaTool
    @Binds @IntoSet abstract fun createNote(t: CreateNoteTool): NovaTool
    @Binds @IntoSet abstract fun searchNotes(t: SearchNotesTool): NovaTool
    @Binds @IntoSet abstract fun createTask(t: CreateTaskTool): NovaTool
    @Binds @IntoSet abstract fun listTasks(t: ListTasksTool): NovaTool
    @Binds @IntoSet abstract fun completeTask(t: CompleteTaskTool): NovaTool
    @Binds @IntoSet abstract fun setReminder(t: SetReminderTool): NovaTool
    @Binds @IntoSet abstract fun listReminders(t: ListRemindersTool): NovaTool
    @Binds @IntoSet abstract fun notify(t: NotifyTool): NovaTool

    // Knowledge
    @Binds @IntoSet abstract fun saveMemory(t: SaveMemoryTool): NovaTool
    @Binds @IntoSet abstract fun searchKnowledge(t: SearchKnowledgeTool): NovaTool
    @Binds @IntoSet abstract fun listDocuments(t: ListDocumentsTool): NovaTool
    @Binds @IntoSet abstract fun readDocument(t: ReadDocumentTool): NovaTool

    // Web
    @Binds @IntoSet abstract fun webSearch(t: WebSearchTool): NovaTool
    @Binds @IntoSet abstract fun fetchPage(t: FetchWebpageTool): NovaTool
    @Binds @IntoSet abstract fun openUrl(t: OpenUrlTool): NovaTool
    @Binds @IntoSet abstract fun http(t: HttpRequestTool): NovaTool

    // Utilities
    @Binds @IntoSet abstract fun calculator(t: CalculatorTool): NovaTool
    @Binds @IntoSet abstract fun units(t: UnitConvertTool): NovaTool
    @Binds @IntoSet abstract fun json(t: JsonAnalyzeTool): NovaTool
    @Binds @IntoSet abstract fun translate(t: TranslateTool): NovaTool
    @Binds @IntoSet abstract fun askAi(t: AskAiTool): NovaTool
    @Binds @IntoSet abstract fun time(t: CurrentTimeTool): NovaTool

    // Automation
    @Binds @IntoSet abstract fun createWorkflow(t: CreateWorkflowTool): NovaTool
    @Binds @IntoSet abstract fun runWorkflow(t: RunWorkflowTool): NovaTool
    @Binds @IntoSet abstract fun listWorkflows(t: ListWorkflowsTool): NovaTool

    // Communication & weather
    @Binds @IntoSet abstract fun findContact(t: FindContactTool): NovaTool
    @Binds @IntoSet abstract fun makeCall(t: CallTool): NovaTool
    @Binds @IntoSet abstract fun sendSms(t: SendSmsTool): NovaTool
    @Binds @IntoSet abstract fun sendEmail(t: SendEmailTool): NovaTool
    @Binds @IntoSet abstract fun sendWhatsApp(t: WhatsAppTool): NovaTool
    @Binds @IntoSet abstract fun weather(t: WeatherTool): NovaTool
}
