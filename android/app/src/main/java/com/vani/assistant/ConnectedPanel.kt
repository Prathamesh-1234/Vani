package com.vani.assistant

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class ConnectedSession(
    private val activity: ComponentActivity,
    private val client: WeatherClient = WeatherClient(),
) {
    private val app get() = activity.application as VaniApplication
    private var task: Job? = null
    var request by mutableStateOf<InformationRequest?>(null)
        private set
    var choices by mutableStateOf<List<WeatherPlace>>(emptyList())
        private set
    var result by mutableStateOf<CityWeather?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var loading by mutableStateOf(false)
        private set

    fun show(request: InformationRequest) {
        clear()
        if (app.power.enabled) this.request = request
    }

    fun clear() {
        val running = task
        task = null
        running?.cancel()
        request = null
        choices = emptyList()
        result = null
        error = null
        loading = false
    }

    fun stopForBackground() {
        if (request !is InformationRequest.OpenApp) clear()
    }

    fun openSearch(action: AppHandoff) {
        error = activity.openApprovedSearch(action)
    }

    fun openBrowserResults(action: AppHandoff) {
        error = activity.openApprovedBrowserSearch(action)
    }

    fun search(city: String) = load {
        val found = client.places(city)
        val exact = found.singleOrNull()?.takeIf {
            it.label.substringBefore(',').equals(city.substringBefore(',').trim(), ignoreCase = true)
        }
        when {
            found.isEmpty() -> error = "No city matched. Try a city name or use browser search."
            exact != null -> result = client.forecast(exact)
            else -> choices = found
        }
    }

    fun select(place: WeatherPlace) = load { result = client.forecast(place) }

    fun open(app: ConnectedApp, url: String) {
        error = activity.openApprovedApp(app, url)
    }

    private fun load(action: suspend () -> Unit) {
        if (!app.power.enabled || !BuildConfig.DEBUG || loading) return
        val current = request ?: return
        loading = true
        error = null
        task = activity.lifecycleScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = "Weather is unavailable. Try again or search in the browser."
            } finally {
                if (request === current) loading = false
            }
        }
    }
}

@Composable
internal fun ConnectedPanel(session: ConnectedSession, apps: ConnectedApps, speak: (String) -> Unit) {
    val request = session.request ?: return
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (request) {
                is InformationRequest.Weather -> {
                    Text("Weather in ${request.city}", style = MaterialTheme.typography.titleLarge)
                    val result = session.result
                    when {
                        result != null -> {
                            Text(result.summary)
                            Text("Model time ${result.localTime} (${result.zone})",
                                style = MaterialTheme.typography.bodySmall)
                            Text("Source: Open-Meteo", style = MaterialTheme.typography.labelMedium)
                            TextButton(onClick = { speak(result.summary) }) { Text("Read forecast aloud") }
                            if (apps.isAllowed(ConnectedApp.Browser)) {
                                TextButton(onClick = {
                                    session.open(ConnectedApp.Browser, "https://open-meteo.com/")
                                }) { Text("Open weather source") }
                            }
                        }
                        session.choices.isNotEmpty() && !session.loading -> {
                            Text("Choose the matching city")
                            session.choices.forEach { place ->
                                TextButton(onClick = { session.select(place) }) { Text(place.label) }
                            }
                        }
                        !session.loading && BuildConfig.DEBUG -> {
                            Text("Share the city with Open-Meteo. The forecast uses the matching city's coordinates.")
                            Button(onClick = { session.search(request.city) }) { Text("Get forecast online") }
                        }
                    }
                    if (session.loading) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Checking online weather…")
                        TextButton(onClick = session::clear) { Text("Cancel weather lookup") }
                    } else if (apps.isAllowed(ConnectedApp.Browser)) {
                        TextButton(onClick = {
                            session.open(ConnectedApp.Browser, handoffUrl(AppHandoff(ConnectedApp.Browser, "weather in ${request.city}")))
                        }) { Text("Search in browser") }
                    }
                }
                is InformationRequest.OpenApp -> {
                    val action = request.handoff
                    Text("Search ${action.app.title}", style = MaterialTheme.typography.titleLarge)
                    Text(action.query)
                    if (apps.isAllowed(action.app)) {
                        Button(onClick = { session.openSearch(action) }) {
                            Text(if (action.app == ConnectedApp.Maps) "Show Maps results" else "Open ${action.app.title}")
                        }
                        if (apps.isAllowed(ConnectedApp.Browser)) {
                            TextButton(onClick = { session.openBrowserResults(action) }) { Text("Search in browser") }
                        }
                    } else {
                        Text("Allow ${action.app.title} in Setup & tools to open this search.")
                    }
                }
                else -> Unit
            }
            session.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}

@Composable
internal fun ConnectedAppSettings(apps: ConnectedApps, enabled: Boolean) {
    Text("Connected apps", style = MaterialTheme.typography.headlineSmall)
    Text("Choose where Vani can open a request you review.")
    ConnectedApp.entries.forEach { app ->
        androidx.compose.foundation.layout.Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
            Text(app.title)
            Switch(
                checked = apps.isAllowed(app),
                enabled = enabled,
                onCheckedChange = { apps.setAllowed(app, it) },
                modifier = Modifier.padding(start = 12.dp).semantics { contentDescription = "Allow ${app.title}" },
            )
        }
    }
}
