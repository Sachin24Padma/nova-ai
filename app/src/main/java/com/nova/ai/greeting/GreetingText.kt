package com.nova.ai.greeting

import java.util.Calendar

/** Pure helpers for the daily greeting (unit tested). */
object GreetingText {
    private val jokes = listOf(
        "Ek joke suno: phone ne doctor se kaha, mujhe bahut thakaan hai. Doctor bola, charge kar lo!",
        "Alarm ne mujhse kaha, uth jao. Maine kaha, five more minutes. Usne kaha, main bhi yahi sunta hoon roz!",
        "Chai aur main ek jaise hain, dono subah subah garam ho jaate hain.",
        "Aaj ka motivation: Wi-Fi bhi kabhi kabhi disconnect hota hai, fir bhi wapas aa jata hai. Tum bhi aa jaoge!",
        "Monday ne kaha main aa raha hoon, maine kaha, tum aate raho, main chai pee raha hoon.",
        "Ek joke: battery 1 percent par bhi phone chalta hai, aur hum 8 ghante soke bhi thake rehte hain!",
    )

    fun joke(dayOfYear: Int): String = jokes[Math.floorMod(dayOfYear, jokes.size)]

    fun compose(name: String, weather: String?, joke: String?): String = buildString {
        val who = name.trim()
        append(if (who.isEmpty()) "Good morning!" else "Good morning $who!")
        append(" Main Nova hoon. ")
        if (weather.isNullOrBlank()) {
            append("Aaj ka mausam abhi nahi la paya, shayad internet band hai. ")
        } else {
            append(weather.trim().trimEnd('.')).append(". ")
        }
        if (!joke.isNullOrBlank()) append(joke).append(" ")
        append("Aapka din bahut accha jaaye!")
    }

    /** Next occurrence of HH:mm strictly after [nowMillis]. Bad input falls back to 07:00. */
    fun nextTrigger(nowMillis: Long, hhmm: String): Long {
        val parts = hhmm.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..23 } ?: 7
        val m = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..59 } ?: 0
        val c = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= nowMillis) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }
}
