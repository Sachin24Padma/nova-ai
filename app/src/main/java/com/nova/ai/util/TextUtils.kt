package com.nova.ai.util

object HtmlText {
    private val scriptStyle = Regex("(?is)<(script|style|noscript|svg|head)[^>]*>.*?</\\1>")
    private val comments = Regex("(?s)<!--.*?-->")
    private val blockTags = Regex("(?i)</?(p|div|br|li|h[1-6]|tr|section|article|header|footer)[^>]*>")
    private val tags = Regex("<[^>]+>")
    private val spaces = Regex("[ \\t\\x0B\\f\\r]+")
    private val blankLines = Regex("\\n\\s*\\n+")
    private val titleRegex = Regex("(?is)<title[^>]*>(.*?)</title>")

    fun title(html: String): String? = titleRegex.find(html)?.groupValues?.get(1)?.let { decode(it).trim() }?.takeIf { it.isNotBlank() }

    fun toText(html: String): String {
        var s = comments.replace(html, " ")
        s = scriptStyle.replace(s, " ")
        s = blockTags.replace(s, "\n")
        s = tags.replace(s, " ")
        s = decode(s)
        s = spaces.replace(s, " ")
        s = blankLines.replace(s, "\n\n")
        return s.lines().joinToString("\n") { it.trim() }.trim()
    }

    fun decode(s: String): String = s
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

object LanguageDetector {
    /** True when most letters are Devanagari (Hindi, Marathi…). Latin Hinglish returns false. */
    fun isDevanagari(text: String): Boolean {
        var deva = 0
        var letters = 0
        for (c in text) {
            if (c in 'ऀ'..'ॿ') {
                deva++
                letters++
            } else if (c.isLetter()) {
                letters++
            }
        }
        return letters > 0 && deva * 100 / letters >= 30
    }

    fun languageTag(text: String): String = if (isDevanagari(text)) "hi-IN" else "en-IN"
}

object SpeechText {
    private val codeBlocks = Regex("(?s)```.*?```")
    private val links = Regex("\\[([^\\]]+)]\\([^)]+\\)")
    private val urls = Regex("https?://\\S+")
    private val markdown = Regex("[*_#>`~|]")

    /** Removes markdown, code and URLs so text-to-speech reads naturally. */
    fun clean(text: String): String {
        var s = codeBlocks.replace(text, " (code omitted) ")
        s = links.replace(s, "$1")
        s = urls.replace(s, " link ")
        s = markdown.replace(s, "")
        return s.replace(Regex("\\s+"), " ").trim()
    }
}
