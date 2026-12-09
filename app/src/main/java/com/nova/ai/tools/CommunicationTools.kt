package com.nova.ai.tools

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.nova.ai.agent.ExecContext
import com.nova.ai.agent.NovaTool
import com.nova.ai.agent.RiskLevel
import com.nova.ai.agent.ToolArgException
import com.nova.ai.agent.ToolCategory
import com.nova.ai.agent.ToolParam
import com.nova.ai.agent.ToolResult
import com.nova.ai.agent.reqStr
import com.nova.ai.agent.str
import com.nova.ai.device.IntentLauncher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject
import javax.inject.Singleton

data class ResolvedNumber(val number: String?, val label: String?, val error: String?)

/** Looks up phone numbers in the user's contacts. Needs READ_CONTACTS (optional, user-granted). */
@Singleton
class ContactResolver @Inject constructor(@ApplicationContext private val context: Context) {

    fun hasPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun find(query: String, limit: Int = 8): List<Pair<String, String>> {
        if (!hasPermission()) return emptyList()
        val out = LinkedHashMap<String, Pair<String, String>>()
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
            arrayOf("%$query%"),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
        )?.use { c ->
            while (c.moveToNext() && out.size < limit) {
                val name = c.getString(0).orEmpty()
                val number = c.getString(1).orEmpty()
                out.putIfAbsent(number.filter { it.isDigit() }, name to number)
            }
        }
        return out.values.toList()
    }

    /** A literal phone number is used as is; otherwise the name is looked up in contacts. */
    fun resolve(to: String): ResolvedNumber {
        val t = to.trim()
        if (Regex("^\\+?[0-9][0-9 ()-]{4,}$").matches(t)) return ResolvedNumber(t.filter { it.isDigit() || it == '+' }, t, null)
        if (!hasPermission()) return ResolvedNumber(null, null, "To use a contact name I need Contacts permission (NOVA → Permissions), or tell me the phone number.")
        val matches = find(t)
        return when {
            matches.isEmpty() -> ResolvedNumber(null, null, "No contact matches \"$t\".")
            matches.map { it.first }.distinct().size > 1 -> ResolvedNumber(null, null, "Several contacts match \"$t\": ${matches.joinToString { it.first }}. Which one?")
            else -> ResolvedNumber(matches.first().second.filter { it.isDigit() || it == '+' }, matches.first().first, null)
        }
    }
}

private fun has(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

class FindContactTool @Inject constructor(private val contacts: ContactResolver) : NovaTool {
    override val name = "find_contact"
    override val title = "Find contact"
    override val description = "Look up a contact's phone number by name (needs Contacts permission)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(ToolParam("name", "string", "Contact name or part of it"))
    override val permissions = listOf(Manifest.permission.READ_CONTACTS)

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val found = contacts.find(args.reqStr("name"))
        if (found.isEmpty()) return ToolResult.ok("No contacts match \"${args.reqStr("name")}\".")
        return ToolResult.ok(found.joinToString("\n") { "${it.first}: ${it.second}" })
    }
}

class CallTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val launcher: IntentLauncher,
    private val contacts: ContactResolver,
) : NovaTool {
    override val name = "make_call"
    override val title = "Make a phone call"
    override val description = "Call a contact name or phone number. Places the call directly if Phone permission is granted, otherwise opens the dialer with the number filled in."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.HIGH
    override val params = listOf(ToolParam("to", "string", "Contact name or phone number"))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val r = contacts.resolve(args.reqStr("to"))
        if (r.number == null) return ToolResult.fail(r.error.orEmpty())
        val direct = has(context, Manifest.permission.CALL_PHONE)
        val intent = Intent(if (direct) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.fromParts("tel", r.number, null))
        val who = r.label ?: r.number
        return launcher.launch(
            intent,
            "call $who",
            ctx,
            if (direct) "Calling $who now." else "Dialer opened for $who — press the call button (Phone permission isn't granted, so NOVA can't dial by itself).",
        )
    }
}

class SendSmsTool @Inject constructor(
    @ApplicationContext private val context: Context,
    private val launcher: IntentLauncher,
    private val contacts: ContactResolver,
) : NovaTool {
    override val name = "send_sms"
    override val title = "Send SMS"
    override val description = "Send a text message to a contact name or number. Sends directly if SMS permission is granted, otherwise opens the messaging app with the text filled in."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.HIGH
    override val params = listOf(
        ToolParam("to", "string", "Contact name or phone number"),
        ToolParam("message", "string", "Message text"),
    )

    @Suppress("DEPRECATION")
    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val r = contacts.resolve(args.reqStr("to"))
        if (r.number == null) return ToolResult.fail(r.error.orEmpty())
        val text = args.reqStr("message")
        val who = r.label ?: r.number
        if (has(context, Manifest.permission.SEND_SMS)) {
            val sms = context.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
            sms.sendMultipartTextMessage(r.number, null, sms.divideMessage(text), null, null)
            return ToolResult.ok("SMS to $who was handed to the phone's messaging system. (Android doesn't report delivery back to NOVA.)")
        }
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${r.number}")).putExtra("sms_body", text)
        return launcher.launch(intent, "send an SMS to $who", ctx, "Messaging app opened with your text for $who — tap send. (SMS permission isn't granted, so NOVA can't send by itself.)")
    }
}

class SendEmailTool @Inject constructor(private val launcher: IntentLauncher) : NovaTool {
    override val name = "send_email"
    override val title = "Compose email"
    override val description = "Open the email app with recipient, subject and body filled in. The user taps Send (apps can't send mail silently)."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(
        ToolParam("to", "string", "Recipient email address"),
        ToolParam("subject", "string", "Subject", required = false),
        ToolParam("body", "string", "Email body", required = false),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val to = args.reqStr("to")
        if (!Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(to)) throw ToolArgException("'to' must be an email address")
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$to"))
            .putExtra(Intent.EXTRA_SUBJECT, args.str("subject").orEmpty())
            .putExtra(Intent.EXTRA_TEXT, args.str("body").orEmpty())
        return launcher.launch(intent, "send an email to $to", ctx, "Email draft to $to is open — tap Send to deliver it.")
    }
}

class WhatsAppTool @Inject constructor(private val launcher: IntentLauncher, private val contacts: ContactResolver) : NovaTool {
    override val name = "send_whatsapp"
    override val title = "WhatsApp message"
    override val description = "Open a WhatsApp chat with the text pre-filled; the user taps send. Number needs a country code or is assumed to be Indian (+91) if 10 digits."
    override val category = ToolCategory.DEVICE
    override val risk = RiskLevel.MEDIUM
    override val params = listOf(
        ToolParam("to", "string", "Contact name or phone number"),
        ToolParam("message", "string", "Message text"),
    )

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult {
        val r = contacts.resolve(args.reqStr("to"))
        if (r.number == null) return ToolResult.fail(r.error.orEmpty())
        var digits = r.number.filter { it.isDigit() }
        if (digits.length == 10) digits = "91$digits"
        val uri = Uri.parse("https://wa.me/$digits").buildUpon().appendQueryParameter("text", args.reqStr("message")).build()
        return launcher.launch(Intent(Intent.ACTION_VIEW, uri), "message ${r.label ?: r.number} on WhatsApp", ctx, "WhatsApp opened with your message for ${r.label ?: r.number} — tap send.")
    }
}

class WeatherTool @Inject constructor(private val weather: WeatherService) : NovaTool {
    override val name = "get_weather"
    override val title = "Weather"
    override val description = "Current weather and today's forecast for a city (default: the user's saved city)."
    override val category = ToolCategory.WEB
    override val risk = RiskLevel.LOW
    override val retryable = true
    override val params = listOf(ToolParam("city", "string", "City name; omit for the saved city", required = false))

    override suspend fun execute(args: JsonObject, ctx: ExecContext): ToolResult =
        ToolResult.ok(weather.forCity(args.str("city")).sentence())
}
