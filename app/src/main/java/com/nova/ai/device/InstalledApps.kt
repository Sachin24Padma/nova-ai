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

    /** Exact → prefix → contains → small edit distance. Pure function (unit tested). */
    fun bestMatch(apps: List<AppInfo>, query: String): AppInfo? {
        val q = query.trim().lowercase().removeSuffix(" app")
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
