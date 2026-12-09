package com.nova.ai

import com.nova.ai.greeting.GreetingText
import com.nova.ai.voice.VoicePhrases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class VoiceAndGreetingTest {
    @Test fun wakeWordDetected() {
        assertTrue(VoicePhrases.containsWake("hey Nova open settings"))
        assertFalse(VoicePhrases.containsWake("what is the weather"))
    }

    @Test fun stripWakeLeavesCommand() {
        assertEquals("call mom", VoicePhrases.stripWake("hey nova call mom"))
        assertEquals("", VoicePhrases.stripWake("Nova"))
    }

    @Test fun sleepAndOff() {
        assertTrue(VoicePhrases.isSleep("sleep"))
        assertTrue(VoicePhrases.isSleep("Nova sleep"))
        assertFalse(VoicePhrases.isSleep("I can't sleep well, tell me a tip"))
        assertTrue(VoicePhrases.isOff("stop listening"))
        assertFalse(VoicePhrases.isOff("what time is it"))
    }

    @Test fun confirmationOnlyShortReplies() {
        assertEquals(true, VoicePhrases.confirmation("haan kar do"))
        assertEquals(false, VoicePhrases.confirmation("nahi"))
        assertNull(VoicePhrases.confirmation("yes please send the message to everyone in my contacts"))
        assertNull(VoicePhrases.confirmation("hmm"))
    }

    @Test fun greetingComposes() {
        val t = GreetingText.compose("Sachin", "Aaj 28 degree", null)
        assertTrue(t.startsWith("Good morning Sachin!"))
        assertTrue(t.contains("Aaj 28 degree"))
        assertTrue(GreetingText.compose("", null, null).contains("nahi la paya"))
    }

    @Test fun nextTriggerIsFutureAndBadInputFallsBack() {
        val now = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 9, 8, 0, 0) }.timeInMillis
        val t = GreetingText.nextTrigger(now, "07:00")
        assertTrue(t > now && t - now <= 24 * 3600_000L)
        assertEquals(GreetingText.nextTrigger(now, "07:00"), GreetingText.nextTrigger(now, "garbage"))
    }
}
