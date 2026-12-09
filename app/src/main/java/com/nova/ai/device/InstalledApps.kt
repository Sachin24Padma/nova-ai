package com.nova.ai.device

import android.content.Context
import android.content.Intent

data class AppInfo(val label: String, val packageName: String)

object InstalledApps {

    fun list(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        @Suppress("DEPRECATION")
        val activities = pm.queryIntentActivities(intent, 0)
        return activities
            .map { AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    private val aliases = mapOf(
        "व्हाट्सएप" to "whatsapp", "वाट्सएप" to "whatsapp", "व्हाट्सऐप" to "whatsapp", "वॉट्सऐप" to "whatsapp", "whats app" to "whatsapp", "watsapp" to "whatsapp",
        "यूट्यूब" to "youtube", "यूट्यूब" to "youtube", "you tube" to "youtube", "इंस्टाग्राम" to "instagram", "insta" to "instagram",
        "फेसबुक" to "facebook", "कैमरा" to "camera", "गैलरी" to "gallery", "फोटो" to "photos", "सेटिंग्स" to "settings", "सेटिंग" to "settings", "setting" to "settings",
        "क्रोम" to "chrome", "कैलकुलेटर" to "calculator", "गूगल मैप्स" to "maps", "मैप्स" to "maps", "मैप" to "maps", "घड़ी" to "clock", "अलार्म" to "clock",
        "जीमेल" to "gmail", "टेलीग्राम" to "telegram", "स्नैपचैट" to "snapchat", "स्पॉटिफाई" to "spotify", "नेटफ्लिक्स" to "netflix",
        "अमेज़न" to "amazon", "अमेजन" to "amazon", "फ्लिपकार्ट" to "flipkart", "पेटीएम" to "paytm", "फोनपे" to "phonepe", "फोन पे" to "phonepe",
        "गूगल पे" to "google pay", "जी पे" to "google pay", "gpay" to "google pay", "प्ले स्टोर" to "play store", "playstore" to "play store",
        "फोन" to "phone", "डायलर" to "phone", "मैसेज" to "messages", "संदेश" to "messages", "कॉन्टैक्ट्स" to "contacts", "कैलेंडर" to "calendar", "नोट्स" to "notes",
        "गूगल" to "google", "ट्विटर" to "x", "लिंक्डइन" to "linkedin", "जूम" to "zoom", "मीट" to "meet",
    )
    private val fillers = Regex("(?i)\\b(please|kholo|kholdo|khol do|khol|open|launch|start|chalu karo|chalu|chala do|ka|ko|app|application|the|my)\\b|खोलो|खोल दो|खोल|चालू करो|चालू|चलाओ|ऐप|एप|को|का|की")

    /** Turns spoken text like "व्हाट्सएप खोलो" or "open whatsapp please" into a plain app name. */
    fun normalizeQuery(raw: String): String {
        var q = raw.trim().lowercase()
        if ('.' in q && ' ' !in q) return q // package name
        aliases.entries.sortedByDescending { it.key.length }.forEach { (k, v) -> if (q.contains(k)) q = q.replace(k, " $v ") }
        q = fillers.replace(q, " ").replace(Regex("\\s+"), " ").trim()
        return q.ifEmpty { raw.trim().lowercase() }
    }

    /** Exact → prefix → contains → small edit distance. Pure function (unit tested). */
    fun bestMatch(apps: List<AppInfo>, query: String): AppInfo? {
        val q = normalizeQuery(query).removeSuffix(" app")
        if (q.isEmpty()) return null
        apps.firstOrNull { it.label.lowercase() == q }?.let { return it }
        apps.firstOrNull { it.packageName.lowercase() == q }?.let { return it }
        apps.filter { it.label.lowercase().startsWith(q) }.minByOrNull { it.label.length }?.let { return it }
        apps.filter { it.label.lowercase().contains(q) }.minByOrNull { it.label.length }?.let { return it }
        apps.firstOrNull { it.packageName.lowercase().contains(q.replace(" ", "")) }?.let { return it }
        val scored = apps.map { it to levenshtein(it.label.lowercase(), q) }.minByOrNull { it.second }
        return scored?.takeIf { it.second <= maxOf(1, q.length / 4) }?.first
    }

    fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = temp
            }
        }
        return dp[b.length]
    }
}
