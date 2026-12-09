package com.nova.ai

import com.nova.ai.device.AppInfo
import com.nova.ai.device.InstalledApps
import com.nova.ai.voice.VoiceInfo
import com.nova.ai.voice.VoicePicker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePickerAndAppsTest {
    private val voices = listOf(
        VoiceInfo("hi-in-x-hid-local", "hi-IN"),
        VoiceInfo("hi-in-x-hia-local", "hi-IN"),
        VoiceInfo("en-in-x-end-local", "en-IN"),
        VoiceInfo("en-in-x-ena-local", "en-IN"),
        VoiceInfo("en-us-x-tpf-local", "en-US"),
        VoiceInfo("hi-in-x-hic-network", "hi-IN", needsDownload = true),
    )

    @Test fun picksFemaleHindi() = assertEquals("hi-in-x-hia-local", VoicePicker.pick(voices, "hi-IN", ""))
    @Test fun picksFemaleEnglishIndia() = assertEquals("en-in-x-ena-local", VoicePicker.pick(voices, "en-IN", ""))
    @Test fun honoursInstalledPreference() = assertEquals("hi-in-x-hid-local", VoicePicker.pick(voices, "hi-IN", "hi-in-x-hid-local"))
    @Test fun ignoresMissingPreference() = assertEquals("hi-in-x-hia-local", VoicePicker.pick(voices, "hi-IN", "gone"))
    @Test fun genderHeuristic() {
        assertTrue(VoicePicker.isLikelyFemale(VoiceInfo("hi-in-x-hia-local", "hi-IN")))
        assertFalse(VoicePicker.isLikelyFemale(VoiceInfo("hi-in-x-hid-local", "hi-IN")))
    }

    private val apps = listOf(
        AppInfo("WhatsApp", "com.whatsapp"), AppInfo("YouTube", "com.google.android.youtube"),
        AppInfo("Settings", "com.android.settings"), AppInfo("Camera", "com.android.camera"),
        AppInfo("Google Pay", "com.google.android.apps.nbu.paisa.user"),
    )

    @Test fun hindiAndFillerNames() {
        assertEquals("com.whatsapp", InstalledApps.bestMatch(apps, "व्हाट्सएप खोलो")?.packageName)
        assertEquals("com.whatsapp", InstalledApps.bestMatch(apps, "open whatsapp please")?.packageName)
        assertEquals("com.google.android.youtube", InstalledApps.bestMatch(apps, "यूट्यूब चालू करो")?.packageName)
        assertEquals("com.android.settings", InstalledApps.bestMatch(apps, "settings kholo")?.packageName)
        assertEquals("com.android.camera", InstalledApps.bestMatch(apps, "कैमरा")?.packageName)
        assertEquals("com.google.android.apps.nbu.paisa.user", InstalledApps.bestMatch(apps, "gpay")?.packageName)
    }
}
