package com.nova.ai.automation

import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

data class ConditionEnv(val batteryPercent: Int?, val charging: Boolean?, val now: LocalDateTime)

/** Pure If/Then evaluation (unit tested). Unknown conditions evaluate to false (fail safe). */
object ConditionEvaluator {
    fun evaluate(c: StepCondition, prevOutput: String?, prevSuccess: Boolean?, env: ConditionEnv): Boolean {
        val v = c.value.trim()
        return when (c.type) {
            "prev_success" -> prevSuccess == true
            "prev_failed" -> prevSuccess == false
            "prev_contains" -> v.isNotEmpty() && prevOutput?.contains(v, ignoreCase = true) == true
            "prev_not_contains" -> v.isNotEmpty() && prevOutput?.contains(v, ignoreCase = true) != true
            "battery_below" -> env.batteryPercent != null && v.toIntOrNull()?.let { env.batteryPercent < it } == true
            "battery_above" -> env.batteryPercent != null && v.toIntOrNull()?.let { env.batteryPercent > it } == true
            "charging" -> env.charging == true
            "not_charging" -> env.charging == false
            "time_after" -> parse(v)?.let { !env.now.toLocalTime().isBefore(it) } == true
            "time_before" -> parse(v)?.let { env.now.toLocalTime().isBefore(it) } == true
            "weekday" -> v.split(',').mapNotNull { it.trim().toIntOrNull() }.contains(env.now.dayOfWeek.value)
            else -> false
        }
    }

    private fun parse(s: String): LocalTime? = runCatching { LocalTime.parse(if (s.length == 4) "0$s" else s) }.getOrNull()
}

object TriggerMath {
    /** Milliseconds until the next HH:mm on an allowed day (1=Mon…7=Sun; null/empty = every day). */
    fun delayUntilNext(time: String, days: List<Int>?, now: LocalDateTime): Long {
        val t = runCatching { LocalTime.parse(if (time.length == 4) "0$time" else time) }.getOrDefault(LocalTime.of(8, 0))
        val allowed = days?.filter { it in 1..7 }?.takeIf { it.isNotEmpty() }?.toSet()
        var candidate = now.toLocalDate().atTime(t)
        if (!candidate.isAfter(now)) candidate = candidate.plusDays(1)
        var guard = 0
        while (allowed != null && candidate.dayOfWeek.value !in allowed && guard++ < 7) candidate = candidate.plusDays(1)
        return ChronoUnit.MILLIS.between(now, candidate)
    }

    fun isAllowedDay(days: List<Int>?, day: DayOfWeek): Boolean =
        days.isNullOrEmpty() || day.value in days
}
