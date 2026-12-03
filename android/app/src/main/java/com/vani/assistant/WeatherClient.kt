package com.vani.assistant

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.roundToInt

internal data class WeatherPlace(val label: String, val latitude: Double, val longitude: Double)

internal data class CityWeather(
    val place: WeatherPlace,
    val localTime: String,
    val zone: String,
    val temperature: Int,
    val low: Int,
    val high: Int,
    val precipitation: Int?,
) {
    val summary: String
        get() = "${place.label}: ${temperature}°C now, with a low of $low and a high of $high today." +
            (precipitation?.let { " Highest precipitation probability today is $it%." } ?: "")
}

internal class WeatherClient(private val fetch: (String) -> JSONObject = ::httpsJson) {
    suspend fun places(city: String): List<WeatherPlace> = withContext(Dispatchers.IO) {
        val nameQuery = city.substringBefore(',').trim()
        val qualifier = city.substringAfter(',', "").trim()
        val response = fetch("https://geocoding-api.open-meteo.com/v1/search?count=5&language=en&name=${webParameter(nameQuery)}")
        ensureActive()
        val matches = response.optJSONArray("results") ?: return@withContext emptyList()
        (0 until minOf(5, matches.length())).mapNotNull { index ->
            val item = matches.optJSONObject(index) ?: return@mapNotNull null
            val latitude = item.optDouble("latitude")
            val longitude = item.optDouble("longitude")
            val name = item.optString("name").trim().take(80)
            if (name.isEmpty() || latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return@mapNotNull null
            val label = listOf(name, item.optString("admin1").take(80), item.optString("country").take(80))
                .filter(String::isNotBlank).distinct().joinToString(", ")
            WeatherPlace(label, latitude, longitude)
        }.distinct().filter { qualifier.isEmpty() || it.label.substringAfter(',', "").contains(qualifier, ignoreCase = true) }
    }

    suspend fun forecast(place: WeatherPlace): CityWeather = withContext(Dispatchers.IO) {
        require(place.latitude in -90.0..90.0 && place.longitude in -180.0..180.0)
        val response = fetch(
            "https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}" +
                "&current=temperature_2m&daily=temperature_2m_min,temperature_2m_max,precipitation_probability_max" +
                "&temperature_unit=celsius&forecast_days=1&timezone=auto",
        )
        ensureActive()
        val current = response.getJSONObject("current")
        val daily = response.getJSONObject("daily")
        val time = current.getString("time")
        val date = daily.getJSONArray("time").getString(0)
        val zone = response.getString("timezone").take(80)
        if (!time.matches(Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}""")) ||
            time.substringBefore('T') != date || zone.isBlank()) throw IOException("Weather timestamp unavailable.")
        val probability = daily.optJSONArray("precipitation_probability_max")?.optDouble(0)
        CityWeather(
            place, time.replace('T', ' '), zone,
            celsius(current.getDouble("temperature_2m")),
            celsius(daily.getJSONArray("temperature_2m_min").getDouble(0)),
            celsius(daily.getJSONArray("temperature_2m_max").getDouble(0)),
            probability?.takeIf { it in 0.0..100.0 }?.roundToInt(),
        )
    }

    private fun celsius(value: Double): Int {
        if (value !in -100.0..80.0) throw IOException("Weather field unavailable.")
        return value.roundToInt()
    }
}

private fun httpsJson(url: String): JSONObject {
    val request = URI.create(url).toURL().openConnection() as HttpsURLConnection
    try {
        request.connectTimeout = 5_000
        request.readTimeout = 5_000
        request.instanceFollowRedirects = false
        request.useCaches = false
        request.setRequestProperty("Accept", "application/json")
        if (request.responseCode != 200) throw IOException("Weather provider unavailable.")
        val output = ByteArrayOutputStream()
        request.inputStream.use { input ->
            val buffer = ByteArray(4_096)
            while (true) {
                val count = input.read(buffer)
                if (count == -1) break
                if (output.size() + count > 65_536) throw IOException("Unexpected weather response size.")
                output.write(buffer, 0, count)
            }
        }
        return JSONObject(output.toString(Charsets.UTF_8.name()))
    } finally {
        request.disconnect()
    }
}
