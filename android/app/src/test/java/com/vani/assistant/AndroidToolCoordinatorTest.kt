package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZoneOffset

class AndroidToolCoordinatorTest {
    private val tools = AndroidToolCoordinator(ZoneOffset.UTC)

    @Test
    fun routesClearCommandsWithoutAModelAndRequiresOneUseConfirmation() {
        val request = InformationRouter().route("Set a timer for 5 minutes") as InformationRequest.UseAndroid
        val offer = requireNotNull(tools.propose(listOf(request.call)))
        assertEquals(DeviceAgent.Device, offer.agent)
        assertEquals(AndroidAction.Timer(300), tools.confirm(offer, unlocked = true))
        assertNull(tools.confirm(offer, unlocked = true))
    }

    @Test
    fun rejectsUnknownMultiActionAndMalformedArguments() {
        val timer = ModelToolCall("set_timer", mapOf("seconds" to "60"))
        assertNull(tools.propose(listOf(timer, ModelToolCall("camera", emptyMap()))))
        assertNull(tools.propose(listOf(timer.copy(name = "shell"))))
        assertNull(tools.propose(listOf(timer.copy(arguments = mapOf("seconds" to "90000")))))
        assertNull(tools.propose(listOf(timer.copy(arguments = mapOf("seconds" to "60", "skip_ui" to true)))))
        assertNull(tools.propose(listOf(ModelToolCall("dial", mapOf("number" to "*#06#")))))
    }

    @Test
    fun staleOrLockedConfirmationCannotAuthorizeAnotherAction() {
        val first = requireNotNull(tools.propose(listOf(ModelToolCall("save_note", mapOf("text" to "first")))))
        val second = requireNotNull(tools.propose(listOf(ModelToolCall("save_note", mapOf("text" to "second")))))
        assertNull(tools.confirm(first, unlocked = true))
        assertNull(tools.confirm(second, unlocked = false))
        assertNull(tools.confirm(second, unlocked = true))
    }

    @Test
    fun calendarAndNavigationPlansHaveDifferentOwnersAndBoundArguments() {
        val event = ModelToolCall("calendar_draft", mapOf("title" to "Lunch", "date" to "2027-01-08", "time" to "13:00"))
        val draft = requireNotNull(tools.propose(listOf(event)))
        assertEquals(DeviceAgent.Organizer, draft.agent)
        assertEquals("Lunch", (draft.action as AndroidAction.DraftEvent).event.title)
        val route = requireNotNull(tools.propose(listOf(ModelToolCall("directions", mapOf("destination" to "Delhi Station")))))
        assertEquals(DeviceAgent.Navigation, route.agent)
        assertEquals(AndroidAction.Directions("Delhi Station"), tools.confirm(route, unlocked = true))
        assertNull(tools.confirm(draft, unlocked = true))
    }
}
