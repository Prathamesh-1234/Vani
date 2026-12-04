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
    fun coordinatesClockCalculatorAndConfirmedSave() {
        val query = "What time is it and calculate 18 percent of 740"
        val result = (router.route(query) as InformationRequest.Direct).text
        assertTrue(result.contains("3:30 PM") && result.contains("133.2"))
        val proposal = router.route("$query then save the result") as InformationRequest.UseAndroid
        assertEquals(ModelToolCall(DeviceCapability.SAVE_NOTE.wireName, mapOf("text" to result.replace("\n", ". "))), proposal.call)
        val chain = router.route("Remember: buy milk then set a timer for 2 minutes") as InformationRequest.Workflow
        val coordinator = AndroidToolCoordinator()
        val first = requireNotNull(coordinator.propose(chain.calls))
        assertEquals(AndroidAction.Note("buy milk"), coordinator.confirm(first, true))
        val next = requireNotNull(coordinator.nextAfterSave())
        assertEquals(DeviceAgent.Device, next.agent)
        assertEquals(AndroidAction.Timer(120), coordinator.confirm(next, true))
        assertEquals(InformationRequest.Direct("202"), router.route("two hundred and one plus one"))
    }

    @Test
    fun separatesGeneralQuestionsFromExplicitLiveRequests() {
        assertEquals(InformationRequest.Explain("How do solar panels work?"), router.route("How do solar panels work?"))
        assertEquals(InformationRequest.Live("Delhi metro hours"), router.route("Look up Delhi metro hours"))
        assertTrue(router.route("Latest news for Pune") is InformationRequest.Live)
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
