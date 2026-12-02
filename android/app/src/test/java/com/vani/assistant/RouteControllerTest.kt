package com.vani.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class RouteControllerTest {
    private val headset = CommunicationRoute(4, "Test headset", true)
    private val speaker = CommunicationRoute(7, "Phone", false)

    @Test
    fun selectsOnlyAnUnambiguousHeadsetInput() {
        val left = HeadsetInput(8, "A")
        val right = HeadsetInput(9, "B")
        assertEquals(9, selectHeadsetInput("B", listOf(left, right)))
        assertEquals(null, selectHeadsetInput("B", listOf(left)))
        assertEquals(null, selectHeadsetInput("", listOf(left, right)))
        assertEquals(10, selectHeadsetInput("A", listOf(HeadsetInput(10, ""))))
    }

    @Test
    fun losingRouteWhileSelectingClearsRequestAndRejectsLateConfirmation() {
        val ports = FakeRoutes(headset)
        val controller = RouteController(ports) {}
        controller.selectHeadset(headset.id)
        controller.routeLost()
        controller.routeChanged(headset.id)
        assertEquals(RouteState.PhoneFallbackRequired, controller.state)
        assertEquals(1, ports.clearCount)
    }

    @Test
    fun asksForExplicitFallbackAfterConfirmedHeadsetDisconnect() {
        val ports = FakeRoutes(headset, speaker)
        val controller = RouteController(ports) {}
        controller.selectHeadset(headset.id)
        assertEquals(RouteState.Selecting(headset), controller.state)
        controller.routeChanged(speaker.id)
        assertEquals(RouteState.Selecting(headset), controller.state)
        controller.routeChanged(headset.id)
        assertEquals(RouteState.Active(headset), controller.state)

        ports.devices = listOf(speaker)
        controller.routeChanged(speaker.id)
        assertEquals(RouteState.PhoneFallbackRequired, controller.state)
        assertEquals(1, ports.clearCount)
        controller.stop()
        assertEquals(RouteState.Idle, controller.state)
        assertEquals(1, ports.clearCount)
    }

    @Test
    fun pendingRouteTimesOutAndOutputOnlyDeviceIsNotSelected() {
        val ports = FakeRoutes(headset, speaker)
        val controller = RouteController(ports) {}
        controller.selectHeadset(headset.id)
        controller.selectionTimedOut()
        controller.selectHeadset(speaker.id)
        assertEquals(RouteState.PhoneFallbackRequired, controller.state)
        assertEquals(listOf(headset.id), ports.selected)
        assertEquals(1, ports.clearCount)
    }

    private class FakeRoutes(vararg initial: CommunicationRoute) : CommunicationRoutes {
        var devices = initial.toList()
        var clearCount = 0
        val selected = mutableListOf<Int>()
        override fun available() = devices
        override fun select(id: Int): Boolean {
            selected.add(id)
            return true
        }
        override fun clear() { clearCount++ }
    }
}
