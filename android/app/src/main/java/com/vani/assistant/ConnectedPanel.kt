package com.vani.assistant

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class ConnectedSession(
    private val activity: ComponentActivity,
    private val client: WeatherClient = WeatherClient(),
) {
    private val app get() = activity.application as VaniApplication
    private val review = ViewModelProvider(activity)[ConnectedReview::class.java]
    private var task: Job? = null
    private var deadline: Job? = null
    private var attempt = 0L
    var loading by mutableStateOf(false)
        private set

    val request get() = review.request
    val choices get() = review.choices
    val result get() = review.result
    val error get() = review.error

    internal class ConnectedReview : ViewModel() {
        var request by mutableStateOf<InformationRequest?>(null)
        var choices by mutableStateOf<List<WeatherPlace>>(emptyList())
        var result by mutableStateOf<CityWeather?>(null)
        var error by mutableStateOf<String?>(null)
    }

    fun show(request: InformationRequest) {
        clear()
        if (app.power.enabled) review.request = request
    }

    fun clear() {
        cancelLookup()
        review.request = null
        review.choices = emptyList()
        review.result = null
        review.error = null
    }

    fun stopForBackground() {
        if (loading) {
            cancelLookup()
            review.error = "Weather lookup stopped. You can try again."
        }
    }

    private fun cancelLookup() {
        attempt++
        deadline?.cancel()
        task?.cancel()
        deadline = null
        task = null
        loading = false
    }

    fun openSearch(action: AppHandoff) {
        review.error = activity.openApprovedSearch(action)
    }

    fun openBrowserResults(action: AppHandoff) {
        review.error = activity.openApprovedBrowserSearch(action)
    }

    fun search(city: String) = load {
        val found = client.places(city)
        val exact = found.singleOrNull()?.takeIf {
            it.label.substringBefore(',').equals(city.substringBefore(',').trim(), ignoreCase = true)
        }
        when {
            found.isEmpty() -> review.error = "No city matched. Check the spelling or add a region."
            exact != null -> review.result = client.forecast(exact)
            else -> review.choices = found
        }
    }

    fun select(place: WeatherPlace) = load { review.result = client.forecast(place) }

    fun open(app: ConnectedApp, url: String) {
        review.error = activity.openApprovedApp(app, url)
    }

    private fun load(action: suspend () -> Unit) {
        if (!app.power.enabled || !BuildConfig.DEBUG || loading || request == null) return
        val id = ++attempt
        loading = true
        review.error = null
        deadline = activity.lifecycleScope.launch {
            delay(15_000)
            if (id == attempt) {
                cancelLookup()
                review.error = "Weather lookup timed out. You can try again."
            }
        }
        task = activity.lifecycleScope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (id == attempt) review.error = "Weather is unavailable. You can try again."
            } finally {
                if (id == attempt) {
                    deadline?.cancel()
                    loading = false
                }
            }
        }
    }
}

@Composable
internal fun ConnectedPanel(
    session: ConnectedSession,
    apps: ConnectedApps,
    speak: (String) -> Unit,
    openSettings: () -> Unit,
) {
    val request = session.request ?: return
    VaniSection {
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
                        TextButton(onClick = { speak(result.summary) }) { VaniActionLabel(R.drawable.ic_symbol_volume_up, "Read forecast aloud") }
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
                        Button(onClick = { session.search(request.city) }) { VaniActionLabel(R.drawable.ic_symbol_cloud, "Get forecast online") }
                    }
                }
                if (session.loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Checking online weather…")
                    TextButton(onClick = session::clear) { Text("Cancel weather lookup") }
                } else if (result == null) {
                    BrowserSearchAction(apps, openSettings) {
                        session.open(ConnectedApp.Browser, handoffUrl(AppHandoff(ConnectedApp.Browser, "weather in ${request.city}")))
                    }
                }
            }
            is InformationRequest.OpenApp -> {
                val action = request.handoff
                Text("Search ${action.app.title}", style = MaterialTheme.typography.titleLarge)
                Text(action.query)
                if (apps.isAllowed(action.app)) {
                    Button(onClick = { session.openSearch(action) }) {
                        VaniActionLabel(
                            if (action.app == ConnectedApp.Maps) R.drawable.ic_symbol_map else R.drawable.ic_symbol_open_in_new,
                            if (action.app == ConnectedApp.Maps) "Show Maps results" else "Open ${action.app.title}",
                        )
                    }
                    if (apps.isAllowed(ConnectedApp.Browser)) {
                        TextButton(onClick = { session.openBrowserResults(action) }) { Text("Search in browser") }
                    }
                } else {
                    Text("Allow ${action.app.title} in Settings to open this search.")
                    TextButton(onClick = openSettings) { Text("Open connected app settings") }
                }
            }
            is InformationRequest.Live -> {
                Text("This question needs current sources.")
                BrowserSearchAction(apps, openSettings) {
                    session.open(ConnectedApp.Browser, handoffUrl(AppHandoff(ConnectedApp.Browser, request.query)))
                }
            }
            else -> Unit
        }
        session.error?.let { VaniNotice(it) }
    }
}

@Composable
internal fun BrowserSearchAction(apps: ConnectedApps, openSettings: () -> Unit, search: () -> Unit) {
    if (apps.isAllowed(ConnectedApp.Browser)) {
        TextButton(onClick = search) { VaniActionLabel(R.drawable.ic_symbol_language, "Search in browser") }
    } else {
        TextButton(onClick = openSettings) { VaniActionLabel(R.drawable.ic_symbol_settings, "Manage browser access") }
    }
}

@Composable
internal fun ConnectedAppSettings(apps: ConnectedApps, enabled: Boolean) {
    VaniSectionTitle("Connected apps")
    Text("Vani asks you to review a search before opening another app.")
    VaniListGroup {
        ConnectedApp.entries.forEachIndexed { index, app ->
            if (index > 0) HorizontalDivider(Modifier.padding(start = 14.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(app.title, style = MaterialTheme.typography.titleSmall)
                    Text(
                        when (app) {
                            ConnectedApp.Browser -> "Web searches and source links"
                            ConnectedApp.Maps -> "Places and directions"
                            ConnectedApp.YouTube -> "Video searches"
                            ConnectedApp.PlayStore -> "App searches"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = apps.isAllowed(app),
                    enabled = enabled,
                    onCheckedChange = { apps.setAllowed(app, it) },
                    modifier = Modifier.padding(start = 12.dp).semantics { contentDescription = "Allow ${app.title}" },
                )
            }
        }
    }
}
