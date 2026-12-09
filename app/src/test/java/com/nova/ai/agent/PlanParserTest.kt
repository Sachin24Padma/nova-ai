package com.nova.ai.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlanParserTest {
    @Test fun parsesFencedJsonWithChatter() {
        val text = """
            Sure! Here's the plan:
            ```json
            {"summary":"Add a task and remind","steps":[
              {"agent":"tasks","tool":"create_task","args":{"title":"Buy milk"},"reason":"store it"},
              {"agent":"productivity","tool":"set_reminder","args":{"text":"Buy milk","time":"2026-01-01T09:00"},"reason":"remind","unknownField":1}
            ]}
            ```
        """.trimIndent()
        val plan = PlanParser.parse(text)
        assertNotNull(plan)
        assertEquals(2, plan!!.steps.size)
        assertEquals(1, plan.steps[0].id)
        assertEquals("set_reminder", plan.steps[1].tool)
        assertEquals(StepStatus.PENDING, plan.steps[1].status)
    }

    @Test fun dropsBlankToolsAndCapsSteps() {
        val steps = (1..20).joinToString(",") { """{"tool":"calculator","args":{"expression":"$it+1"}}""" }
        val plan = PlanParser.parse("""{"summary":"x","steps":[{"tool":""},$steps]}""")!!
        assertEquals(PlanParser.MAX_STEPS, plan.steps.size)
        assertEquals(1, plan.steps.first().id)
    }

    @Test fun emptyStepsMeansDirectAnswer() {
        assertEquals(0, PlanParser.parse("""{"summary":"Just chat","steps":[]}""")!!.steps.size)
    }

    @Test fun invalidInputReturnsNull() {
        assertNull(PlanParser.parse("no json here"))
        assertNull(PlanParser.parse("{ broken"))
    }

    @Test fun planStateRoundTrips() {
        val state = PlanState("s", listOf(PlanStep(id = 1, tool = "notify", status = StepStatus.SUCCESS, output = "sent")), PlanStatus.COMPLETED, false)
        assertEquals(state, PlanState.decode(state.encode()))
        assertNull(PlanState.decode("garbage"))
    }
}
