package com.nova.ai.voice

/** Pure phrase matching for hands-free mode (unit tested). */
object VoicePhrases {
    private val wake = Regex("(nova|nova|नोवा|नोव्हा|नोवाह)", RegexOption.IGNORE_CASE)
    private val sleepWords = listOf("sleep", "go to sleep", "so jao", "so ja", "सो जाओ", "सो जा", "सो जाइए")
    private val offWords = listOf("stop listening", "turn off nova", "nova off", "mic off", "listening off", "sunna band", "सुनना बंद", "बंद हो जाओ nova")
    private val yes = listOf("yes", "yeah", "yep", "ok", "okay", "sure", "do it", "go ahead", "confirm", "haan", "han", "ha", "kar do", "karo", "theek hai", "thik hai", "हाँ", "हां", "कर दो", "करो", "ठीक है")
    private val no = listOf("no", "nope", "cancel", "stop", "don't", "dont", "nahi", "nahin", "mat karo", "rehne do", "नहीं", "मत करो", "रहने दो", "रुको")

    private fun norm(t: String) = t.lowercase().trim().trim('.', '!', '?', ',', '।')

    fun containsWake(t: String) = wake.containsMatchIn(t)

    /** Removes the wake word and greetings ("hey nova", "wake up nova", "ok nova") from the start of a phrase. */
    fun stripWake(t: String): String =
        t.replace(Regex("(?i)\\b(hey|hi|hello|ok|okay|wake up|uth ja|उठ जा|हे)\\b"), " ")
            .replace(wake, " ")
            .replace(Regex("\\s+"), " ").trim().trim(',', '.', '!')

    fun isSleep(t: String): Boolean {
        val n = norm(t)
        return sleepWords.any { n == it || n.endsWith(" $it") || n.startsWith("$it ") || n.contains("nova $it") }
    }

    fun isOff(t: String): Boolean {
        val n = norm(t)
        return offWords.any { n.contains(it) }
    }

    /** true = yes, false = no, null = unclear. Only short replies count so a long command is never mistaken for consent. */
    fun confirmation(t: String): Boolean? {
        val n = norm(t)
        if (n.split(' ').size > 4) return null
        val words = n.split(' ')
        val saysNo = no.any { n == it || words.contains(it) }
        val saysYes = yes.any { n == it || words.contains(it) }
        return when {
            saysNo -> false
            saysYes -> true
            else -> null
        }
    }
}
