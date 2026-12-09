package com.nova.ai.util

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object DateParsing {
    private val patterns = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE_TIME,
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
    )

    /** Parses an ISO-like local date-time (or date only → 09:00) into epoch millis. */
    fun parseLocal(text: String, zone: ZoneId = ZoneId.systemDefault()): Long? = parseLocalDateTime(text)?.atZone(zone)?.toInstant()?.toEpochMilli()

    fun parseLocalDateTime(text: String): LocalDateTime? {
        val t = text.trim().removeSuffix("Z").let { s -> if (s.length > 19 && (s[19] == '+' || s[19] == '-')) s.substring(0, 19) else s }
        for (p in patterns) {
            runCatching { return LocalDateTime.parse(t, p) }
        }
        runCatching { return LocalDate.parse(t).atTime(9, 0) }
        return null
    }

    fun parseTime(text: String): LocalTime? = runCatching { LocalTime.parse(text.trim(), DateTimeFormatter.ofPattern("H:mm")) }.getOrNull()

    fun format(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), zone).format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm"))
}
