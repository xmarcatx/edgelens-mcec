package it.uniroma1.edgelens.data

import it.uniroma1.edgelens.data.remote.WeatherApi
import it.uniroma1.edgelens.domain.GeoPoint
import it.uniroma1.edgelens.domain.Weather

/** External REST service (Open-Meteo): current weather at the observation point. */
class WeatherRepository(private val api: () -> WeatherApi) {
    suspend fun current(point: GeoPoint): Weather? = runCatching {
        api().current(point.latitude, point.longitude).current
            ?.let { Weather(it.temperature, it.windSpeed, it.weatherCode) }
    }.getOrNull()
}
