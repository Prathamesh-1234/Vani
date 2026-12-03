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
    fun mapsUsesNativeSearchAndPreservesTheFullQueryInBothRoutes() {
        val action = AppHandoff(ConnectedApp.Maps, "pharmacies near Kothrud")
        val native = URI(nativeSearchUrl(action))
        assertEquals("geo", native.scheme)
        assertEquals("0,0?q=pharmacies near Kothrud", native.schemeSpecificPart)
        val web = URI(handoffUrl(action))
        assertEquals("https", web.scheme)
        assertEquals("/maps/search/", web.path)
        assertEquals("api=1&query=pharmacies+near+Kothrud", web.rawQuery)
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
            val native = URI(nativeSearchUrl(AppHandoff(app, input)))
            assertEquals(null, native.fragment)
            if (app == ConnectedApp.Maps) {
                assertEquals("0,0?q=caf%C3%A9%20%26%20query%3Dbad%23fragment", native.rawSchemeSpecificPart)
            } else {
                assertEquals(uri, native)
            }
        }
    }
}
