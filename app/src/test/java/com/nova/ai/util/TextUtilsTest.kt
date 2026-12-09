package com.nova.ai.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextUtilsTest {
    @Test fun htmlToTextStripsScriptsAndTags() {
        val html = "<html><head><title>Hello &amp; welcome</title><style>p{}</style></head><body><script>alert(1)</script><p>First&nbsp;para</p><div>Second <b>bold</b></div><!-- hidden --></body></html>"
        val text = HtmlText.toText(html)
        assertFalse(text.contains("alert"))
        assertFalse(text.contains("hidden"))
        assertTrue(text.contains("First para"))
        assertTrue(text.contains("Second bold"))
        assertEquals("Hello & welcome", HtmlText.title(html))
        assertNull(HtmlText.title("<p>no title</p>"))
    }

    @Test fun languageDetection() {
        assertTrue(LanguageDetector.isDevanagari("मुझे कल सुबह याद दिलाना"))
        assertFalse(LanguageDetector.isDevanagari("mujhe kal yaad dilana"))
        assertFalse(LanguageDetector.isDevanagari("1234 !!"))
        assertEquals("hi-IN", LanguageDetector.languageTag("नमस्ते NOVA"))
        assertEquals("en-IN", LanguageDetector.languageTag("Hello"))
    }

    @Test fun speechTextRemovesMarkdownCodeAndUrls() {
        val cleaned = SpeechText.clean("**Done!** See [the docs](https://x.y) or https://example.com\n```kotlin\nval a = 1\n```")
        assertEquals("Done! See the docs or link (code omitted)", cleaned)
    }
}
