package com.nova.ai.tools

import com.nova.ai.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class WeatherReport(
    val place: String,
    val temperatureC: Double,
    val feelsLikeC: Double?,
    val description: String,
    val maxC: Double?,
    val minC: Double?,
    val rainChancePercent: Int?,
) {
    fun sentence(): String = buildString {
        append("$place: ${"%.0f".format(temperatureC)}°C, $description")
        if (feelsLikeC != null) append(" (feels like ${"%.0f".format(feelsLikeC)}°C)")
        if (maxC != null && minC != null) append(". Today ${"%.0f".format(minC)}–${"%.0f".format(maxC)}°C")
        if (rainChancePercent != null) append(", rain chance $rainChancePercent%")
        append(".")
    }
}

/** Free weather via Open-Meteo (no API key). Only the city name you configured is sent. */
@Singleton
class WeatherService @Inject constructor(
    private val client: OkHttpClient,
    private val json: Json,
    private val settings: SettingsRepository,
) {
    suspend fun forCity(cityArg: String?): WeatherReport = withContext(Dispatchers.IO) {
        val city = cityArg?.takeIf { it.isNotBlank() } ?: settings.current().city
        if (city.isBlank()) throw IOException("No city set. Add your city in Settings → Voice & daily greeting, or tell me the city.")
        val geo = get("https://geocoding-api.open-meteo.com/v1/search".toHttpUrl().newBuilder()
            .addQueryParameter("name", city).addQueryParameter("count", "1").build().toString())
        val hit = ((geo["results"] as? JsonArray)?.firstOrNull() as? JsonObject)
            ?: throw IOException("Couldn't find a place called \"$city\".")
        val lat = (hit["latitude"] as? JsonPrimitive)?.doubleOrNull ?: throw IOException("Bad location data.")
        val lon = (hit["longitude"] as? JsonPrimitive)?.doubleOrNull ?: throw IOException("Bad location data.")
        val place = (hit["name"] as? JsonPrimitive)?.contentOrNull ?: city
        val forecast = get("https://api.open-meteo.com/v1/forecast".toHttpUrl().newBuilder()
            .addQueryParameter("latitude", lat.toString())
            .addQueryParameter("longitude", lon.toString())
            .addQueryParameter("current", "temperature_2m,apparent_temperature,weather_code")
            .addQueryParameter("daily", "temperature_2m_max,temperature_2m_min,precipitation_probability_max")
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("forecast_days", "1")
            .build().toString())
        val current = forecast["current"] as? JsonObject ?: throw IOException("No current weather in the response.")
        fun num(o: JsonObject?, k: String) = (o?.get(k) as? JsonPrimitive)?.doubleOrNull
        fun first(k: String) = (((forecast["daily"] as? JsonObject)?.get(k) as? JsonArray)?.firstOrNull() as? JsonPrimitive)
        WeatherReport(
            place = place,
            temperatureC = num(current, "temperature_2m") ?: throw IOException("No temperature in the response."),
            feelsLikeC = num(current, "apparent_temperature"),
            description = describe((current["weather_code"] as? JsonPrimitive)?.intOrNull),
            maxC = first("temperature_2m_max")?.doubleOrNull,
            minC = first("temperature_2m_min")?.doubleOrNull,
            rainChancePercent = first("precipitation_probability_max")?.intOrNull,
        )
    }

    private fun get(url: String): JsonObject {
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Weather service returned HTTP ${r.code}.")
            return json.parseToJsonElement(r.body?.string().orEmpty()) as? JsonObject ?: throw IOException("Unreadable weather response.")
        }
    }

    private fun describe(code: Int?): String = when (code) {
        0 -> "clear sky"
        1, 2 -> "mostly clear"
        3 -> "cloudy"
        45, 48 -> "foggy"
        51, 53, 55, 56, 57 -> "drizzle"
        61, 63, 65, 66, 67 -> "rain"
        71, 73, 75, 77 -> "snow"
        80, 81, 82 -> "rain showers"
        85, 86 -> "snow showers"
        95, 96, 99 -> "thunderstorm"
        else -> "unsettled weather"
    }
}
