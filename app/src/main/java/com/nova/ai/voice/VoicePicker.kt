package com.nova.ai.voice

/** Minimal description of an installed TTS voice, so the choice logic is testable without Android. */
data class VoiceInfo(val name: String, val localeTag: String, val needsDownload: Boolean = false, val quality: Int = 0)

/**
 * Chooses a female-sounding voice. Android doesn't expose gender, so this uses the voice names
 * of Google's speech engine, where the "-x-<code>" part identifies the speaker
 * (e.g. hia/hic for Hindi, ena/enc for English-India are female voices).
 */
object VoicePicker {
    private val femaleCodes = mapOf(
        "hi" to listOf("hia", "hic", "hif"),
        "en" to listOf("ena", "enc", "eni", "enf", "tpf", "iolf"),
    )

    fun isLikelyFemale(v: VoiceInfo): Boolean {
        val n = v.name.lowercase()
        if ("female" in n) return true
        if ("male" in n) return false
        val lang = v.localeTag.lowercase().substringBefore('-').substringBefore('_')
        return femaleCodes[lang].orEmpty().any { "-x-$it" in n }
    }

    /** Returns the name of the best voice for [localeTag] ("hi-IN", "en-IN"), honouring [preferred] when installed. */
    fun pick(voices: List<VoiceInfo>, localeTag: String, preferred: String): String? {
        if (preferred.isNotBlank() && voices.any { it.name == preferred }) return preferred
        val lang = localeTag.lowercase().replace('_', '-').substringBefore('-')
        val region = localeTag.lowercase().replace('_', '-').substringAfter('-', "")
        val sameLang = voices.filter { it.localeTag.lowercase().replace('_', '-').substringBefore('-') == lang && !it.needsDownload }
        val ranked = sameLang.sortedWith(
            compareByDescending<VoiceInfo> { isLikelyFemale(it) }
                .thenByDescending { it.localeTag.lowercase().replace('_', '-').endsWith(region) && region.isNotEmpty() }
                .thenByDescending { it.quality },
        )
        return ranked.firstOrNull()?.name
    }
}
