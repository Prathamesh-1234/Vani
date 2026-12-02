package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsTest {
    @Test
    fun spokenNumbersAreParsedWithoutAcceptingMalformedOperands() {
        val router = CalculatorRouter()
        assertEquals(ToolResult.Answer("133.2"), router.answer("WHAT IS EIGHTEEN PER CENT OF SEVEN HUNDRED AND FORTY"))
        assertEquals(ToolResult.Answer("42"), router.answer("twenty-one times two"))
        assertEquals(ToolResult.Answer("200"), router.answer("calculate two hundred plus zero"))
        assertEquals(null, router.tryAnswer("two hundred and plus four"))
        assertEquals(null, router.tryAnswer("three and one plus four"))
        assertEquals(null, router.tryAnswer("twenty-one"))
    }

    @Test
    fun calculatorRoutesSupportedRequestsAndRejectsAmbiguity() {
        val router = CalculatorRouter()
        assertEquals(ToolResult.Answer("133.2"), router.answer("What's 18 percent of 740?"))
        assertEquals(ToolResult.Answer("0.3"), router.answer("0.1 + 0.2"))
        assertEquals(ToolResult.Answer("12"), router.answer("What's 7 PLUS 5?"))
        assertEquals(ToolResult.Answer("4"), router.answer("12 divided by 3"))
        assertEquals(ToolResult.Answer("-2"), router.answer("-6 / 3"))
        assertEquals(ToolResult.Rejected("Cannot divide by zero."), router.answer("6 / 0"))
        assertTrue(router.answer("5 or 10 percent") is ToolResult.Rejected)
    }

    @Test
    fun calendarRequiresAccessAndExactConfirmationAndExecutesOnce() {
        var writes = 0
        val result = ToolResult.Answer("Saved.")
        val executor = ToolExecutor { _, _ ->
            writes++
            result
        }
        val request = ToolRequest.SaveCalendar("Meet Ravi", 1000)
        val access = Access(unlocked = true, canWriteCalendar = true)
        val confirmed = ConfirmedAction("event-1", request)
        assertEquals(setOf("calculator"), executor.capabilities(Access()))
        assertEquals(setOf("calculator", "calendar.write"), executor.capabilities(access))
        assertTrue(executor.execute(request, Access(), "event-1", confirmed) is ToolResult.Rejected)
        assertEquals(ToolResult.ConfirmationRequired, executor.execute(request, access, "event-1"))
        assertEquals(
            ToolResult.ConfirmationRequired,
            executor.execute(request.copy(eventTitle = "Different"), access, "event-1", confirmed),
        )
        assertEquals(result, executor.execute(request, access, "event-1", confirmed))
        assertEquals(result, executor.execute(request, access, "event-1", confirmed))
        assertEquals(1, writes)
    }
}
