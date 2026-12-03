package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineIntentRouterTest {
    private val router = InformationRouter()

    @Test
    fun paraphrasesBypassGemmaAndStillNeedConfirmation() {
        val fixtures = listOf(
            Triple("Give me twelve minutes", DeviceCapability.SET_TIMER, mapOf("seconds" to "720")),
            Triple("Start a countdown for twenty-five seconds", DeviceCapability.SET_TIMER, mapOf("seconds" to "25")),
            Triple("Put on a timer for 4 minutes", DeviceCapability.SET_TIMER, mapOf("seconds" to "240")),
            Triple("Could you take me to Pune Junction?", DeviceCapability.DIRECTIONS, mapOf("destination" to "Pune Junction")),
            Triple("How do I get to the Science Museum?", DeviceCapability.DIRECTIONS, mapOf("destination" to "the Science Museum")),
            Triple("Check my schedule for today", DeviceCapability.CALENDAR_TODAY, emptyMap()),
            Triple("Bring up the contacts, please.", DeviceCapability.PICK_CONTACT, emptyMap()),
        )
        for ((input, tool, args) in fixtures) {
            assertNull(input, explicitAndroidCall(input))
            val expected = ModelToolCall(tool.wireName, args)
            assertEquals(input, InformationRequest.UseAndroid(expected), router.route(input))
            val coordinator = AndroidToolCoordinator()
            val offer = requireNotNull(coordinator.propose(listOf(expected)))
            assertNull(input, coordinator.confirm(offer, unlocked = false))
            assertNull(input, coordinator.confirm(offer, unlocked = true))
        }
    }

    @Test
    fun recognizesMissingOrAmbiguousArgumentsWithoutOfferingAnAction() {
        listOf("Run a timer", "Set the timer for a while", "How do I get to?", "Take me to Pune or Mumbai")
            .forEach { input -> assertTrue(input, router.route(input) is InformationRequest.Direct) }
    }

    @Test
    fun leavesOpenQuestionsNegationAndCompoundCommandsToExistingHandling() {
        val fixtures = listOf(
            "What is a timer?", "Give me ten minutes to think", "Don't give me ten minutes",
            "Take me to Pune and then call Priya", "Take me to Pune and call Priya", "How do I add a contact?",
            "Show my schedule for tomorrow", "Is Pune Junction open today?",
            "How do solar panels work?", "पाँच मिनट का टाइमर लगाओ",
        )
        fixtures.forEach { input -> assertEquals(input, InformationRequest.Explain(input), router.route(input)) }
        assertEquals(InformationRequest.Live("weather forecast for Pune"), router.route("weather forecast for Pune"))
    }
}
