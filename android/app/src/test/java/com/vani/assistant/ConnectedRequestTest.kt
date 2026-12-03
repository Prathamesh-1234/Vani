package com.vani.assistant

import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectedRequestTest {
    private val router = InformationRouter()

    @Test
    fun weatherRequiresACityAndRecognizesUnsupportedPeriods() {
        assertEquals(InformationRequest.Weather("Pune"), router.route("What's the weather in Pune today?"))
        assertTrue(router.route("Weather forecast") is InformationRequest.Direct)
        assertTrue(router.route("Weather in Pune tomorrow") is InformationRequest.Live)
        assertTrue(router.route("How do weather forecasts work?") is InformationRequest.Explain)
    }

    @Test
    fun fixedAppCapabilitiesExtractSearchTerms() {
        assertEquals(
            InformationRequest.OpenApp(AppHandoff(ConnectedApp.Maps, "pharmacies near Kothrud")),
            router.route("Find pharmacies near Kothrud"),
        )
        assertEquals(
            InformationRequest.OpenApp(AppHandoff(ConnectedApp.YouTube, "a bike puncture")),
            router.route("Find a video about a bike puncture"),
        )
        assertEquals(
            InformationRequest.OpenApp(AppHandoff(ConnectedApp.PlayStore, "offline maps")),
            router.route("Search Play Store for offline maps"),
        )
        assertTrue(router.route("Don't search YouTube for cats") is InformationRequest.Explain)
    }

    @Test
    fun userTextCannotChangeTheDestinationOrAddParameters() {
        val input = "café & query=bad#fragment"
        for (app in ConnectedApp.entries) {
            val uri = URI(handoffUrl(AppHandoff(app, input)))
            assertEquals("https", uri.scheme)
            assertEquals(null, uri.fragment)
            assertEquals(null, uri.userInfo)
            assertTrue(uri.rawQuery.contains("caf%C3%A9+%26+query%3Dbad%23fragment"))
        }
    }
}
