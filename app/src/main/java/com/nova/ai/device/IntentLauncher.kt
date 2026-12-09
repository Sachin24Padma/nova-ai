package com.nova.ai.device

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.ToolResult
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Starts activities on behalf of tools. Android blocks background activity starts,
 * so unattended automations get a tap-to-open notification instead — and the result
 * says exactly that rather than pretending the screen opened.
 */
@Singleton
class IntentLauncher @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifications: NotificationHelper,
) {
    fun packageName(): String = context.packageName

    fun launch(intent: Intent, label: String, ctx: ExecContext, successMessage: String = "Opened: $label"): ToolResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val overlayAllowed = Settings.canDrawOverlays(context)
        if (ctx.background && !overlayAllowed) {
            return if (notifications.actionRequest(label, intent)) {
                ToolResult.ok("Android doesn't let apps open screens from the background, so NOVA posted a notification — tap it to $label.")
            } else {
                ToolResult.fail("Couldn't $label from the background and notifications are disabled for NOVA.")
            }
        }
        return try {
            context.startActivity(intent)
            ToolResult.ok(successMessage)
        } catch (e: ActivityNotFoundException) {
            ToolResult.fail("No app on this phone can handle this ($label).")
        } catch (e: SecurityException) {
            ToolResult.fail("Android blocked this ($label): ${e.message}")
        }
    }
}
