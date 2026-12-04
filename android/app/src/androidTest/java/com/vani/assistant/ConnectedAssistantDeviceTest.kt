package com.vani.assistant

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectedAssistantDeviceTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    private val vani get() = app.activity.application as VaniApplication
    private var originalPower = true

    @Before
    fun enable() = app.runOnIdle {
        originalPower = vani.power.enabled
        vani.power.setEnabled(true)
    }

    @After
    fun restore() = app.runOnIdle { vani.power.setEnabled(originalPower) }

    private fun ask(text: String) {
        app.onNode(hasSetTextAction()).performTextReplacement(text)
        app.onNode(hasText("Ask") and hasClickAction()).performClick()
    }

    @Test
    fun weatherShowsConsentBeforeLookup() {
        ask("Weather in Pune")
        app.onNodeWithText("Get forecast online").assertExists()
        app.onNodeWithText("Checking online weather…").assertDoesNotExist()
        app.onNodeWithText("Source: Open-Meteo").assertDoesNotExist()
    }

    @Test
    fun disabledAppCannotBeOpenedFromAProposal() {
        val access = (app.activity.application as VaniApplication).connectedApps
        val previous = app.runOnIdle { access.isAllowed(ConnectedApp.YouTube) }
        try {
            app.runOnIdle { access.setAllowed(ConnectedApp.YouTube, false) }
            ask("Search YouTube for keyboard shortcuts")
            app.onNodeWithText("keyboard shortcuts").assertExists()
            app.onNodeWithText("Open YouTube").assertDoesNotExist()
            app.onNodeWithText("Allow YouTube in Setup & tools to open this search.").assertExists()
        } finally {
            app.runOnIdle { access.setAllowed(ConnectedApp.YouTube, previous) }
        }
    }

    @Test
    fun mapsReviewKeepsBrowserResultsAvailableWhenReturningFromAnotherApp() {
        val access = (app.activity.application as VaniApplication).connectedApps
        val previous = app.runOnIdle {
            val flags = access.isAllowed(ConnectedApp.Maps) to access.isAllowed(ConnectedApp.Browser)
            access.setAllowed(ConnectedApp.Maps, true)
            access.setAllowed(ConnectedApp.Browser, true)
            flags
        }
        try {
            ask("Find pharmacies near Kothrud")
            app.onNodeWithText("pharmacies near Kothrud").assertExists()
            app.onNodeWithText("Show Maps results").assertExists()
            app.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            app.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            app.activityRule.scenario.recreate()
            app.onNodeWithText("pharmacies near Kothrud").assertExists()
            app.onNodeWithText("Search in browser").assertExists()
        } finally {
            app.runOnIdle {
                access.setAllowed(ConnectedApp.Maps, previous.first)
                access.setAllowed(ConnectedApp.Browser, previous.second)
            }
        }
    }

    @Test
    fun weatherReadsBoundedSchemaAndKeepsAmbiguousCities() = runBlocking {
        val received = mutableListOf<String>()
        val client = WeatherClient { url ->
            received.add(url)
            JSONObject(if (url.contains("geocoding-api")) {
                """{"results":[{"name":"Springfield","admin1":"Illinois","country":"United States","latitude":39.8,"longitude":-89.6},{"name":"Springfield","admin1":"Missouri","country":"United States","latitude":37.2,"longitude":-93.3}]}"""
            } else {
                """{"timezone":"America/Chicago","current":{"time":"2026-12-03T11:15","temperature_2m":5.2},"daily":{"time":["2026-12-03"],"temperature_2m_min":[-2],"temperature_2m_max":[7],"precipitation_probability_max":[25]}}"""
            })
        }
        val cities = client.places("Springfield")
        assertEquals(2, cities.size)
        assertEquals(1, received.size)
        val result = client.forecast(cities[1])
        assertEquals(25, result.precipitation)
        assertTrue(result.summary.contains("Missouri"))
        assertEquals("2026-12-03 11:15", result.localTime)
        assertTrue(received.last().contains("latitude=37.2&longitude=-93.3"))
    }
}
