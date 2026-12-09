package com.nova.ai.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InstalledAppsTest {
    private val apps = listOf(
        AppInfo("YouTube", "com.google.android.youtube"),
        AppInfo("YouTube Music", "com.google.android.apps.youtube.music"),
        AppInfo("WhatsApp", "com.whatsapp"),
        AppInfo("Google Maps", "com.google.android.apps.maps"),
        AppInfo("Settings", "com.android.settings"),
    )

    @Test fun exactPrefixContainsAndTypos() {
        assertEquals("YouTube", InstalledApps.bestMatch(apps, "youtube")?.label)
        assertEquals("YouTube Music", InstalledApps.bestMatch(apps, "youtube mu")?.label)
        assertEquals("Google Maps", InstalledApps.bestMatch(apps, "maps")?.label)
        assertEquals("WhatsApp", InstalledApps.bestMatch(apps, "whatsapp app")?.label)
        assertEquals("WhatsApp", InstalledApps.bestMatch(apps, "whatsap")?.label)
        assertEquals("Settings", InstalledApps.bestMatch(apps, "com.android.settings")?.label)
    }

    @Test fun noMatch() {
        assertNull(InstalledApps.bestMatch(apps, "telegram"))
        assertNull(InstalledApps.bestMatch(apps, "  "))
    }

    @Test fun levenshtein() {
        assertEquals(3, InstalledApps.levenshtein("kitten", "sitting"))
        assertEquals(0, InstalledApps.levenshtein("", ""))
    }
}
