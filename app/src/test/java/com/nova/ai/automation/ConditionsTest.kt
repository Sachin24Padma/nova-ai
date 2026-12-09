package com.nova.ai.automation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime

class ConditionsTest {
    // 2026-03-04 is a Wednesday
    private val wed1030 = LocalDateTime.of(2026, 3, 4, 10, 30)
    private val env = ConditionEnv(batteryPercent = 15, charging = false, now = wed1030)
    private fun eval(type: String, value: String = "", out: String? = "Battery is LOW", ok: Boolean? = true) =
        ConditionEvaluator.evaluate(StepCondition(type, value), out, ok, env)

    @Test fun previousStepConditions() {
        assertTrue(eval("prev_success"))
        assertFalse(eval("prev_failed"))
        assertTrue(eval("prev_failed", ok = false))
        assertTrue(eval("prev_contains", "low"))
        assertFalse(eval("prev_contains", ""))
        assertTrue(eval("prev_not_contains", "high"))
        assertFalse(eval("prev_success", ok = null))
    }

    @Test fun batteryAndCharging() {
        assertTrue(eval("battery_below", "20"))
        assertFalse(eval("battery_above", "20"))
        assertFalse(eval("battery_below", "abc"))
        assertTrue(eval("not_charging"))
        assertFalse(eval("charging"))
        assertFalse(ConditionEvaluator.evaluate(StepCondition("battery_below", "50"), null, null, env.copy(batteryPercent = null)))
    }

    @Test fun timeAndWeekday() {
        assertTrue(eval("time_after", "9:00"))
        assertFalse(eval("time_before", "10:00"))
        assertTrue(eval("time_before", "23:59"))
        assertTrue(eval("weekday", "1,2,3"))
        assertFalse(eval("weekday", "6,7"))
    }

    @Test fun unknownConditionFailsSafe() {
        assertFalse(eval("delete_everything"))
    }

    @Test fun delayUntilNextTime() {
        val hour = 3_600_000L
        assertEquals(hour / 2, TriggerMath.delayUntilNext("11:00", null, wed1030))
        // already past today → tomorrow
        assertEquals(23 * hour + hour / 2, TriggerMath.delayUntilNext("10:00", null, wed1030))
        // weekends only → Saturday 08:00
        assertEquals((2 * 24 + 21) * hour + hour / 2, TriggerMath.delayUntilNext("08:00", listOf(6, 7), wed1030))
        assertTrue(TriggerMath.isAllowedDay(emptyList(), DayOfWeek.MONDAY))
        assertFalse(TriggerMath.isAllowedDay(listOf(6, 7), DayOfWeek.MONDAY))
    }
}
