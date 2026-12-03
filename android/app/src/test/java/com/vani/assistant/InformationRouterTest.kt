package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class InformationRouterTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-03T10:00:00Z"), ZoneId.of("Asia/Kolkata"))
    private val router = InformationRouter(clock = clock, locale = Locale.US)

    @Test
    fun toolAnswersTakePriorityOverGeneration() {
        assertEquals(InformationRequest.Direct("133.2"), router.route("18 percent of 740"))
        assertEquals(InformationRequest.Direct("Cannot divide by zero."), router.route("6 / 0"))
        assertEquals(InformationRequest.Direct("3:30 PM"), router.route("What time is it?"))
        assertEquals(InformationRequest.Direct("December 3, 2026"), router.route("What's today's date?"))
    }

    @Test
    fun separatesGeneralQuestionsFromExplicitLiveRequests() {
        assertEquals(InformationRequest.Explain("How do solar panels work?"), router.route("How do solar panels work?"))
        assertEquals(InformationRequest.Live("Delhi metro hours"), router.route("Look up Delhi metro hours"))
        assertTrue(router.route("Show me the weather forecast") is InformationRequest.Live)
    }

    @Test
    fun followUpContextIsScopedToTwoBoundedTurns() {
        val turns = (1..4).map { AnswerTurn("Q$it" + "a".repeat(500), "R$it" + "b".repeat(800)) }
        val context = recentAnswerContext(turns)
        assertEquals(2, context.size)
        assertTrue(context.first().question.startsWith("Q3"))
        assertEquals(350, context.first().question.length)
        assertEquals(500, context.first().answer.length)
    }
}
