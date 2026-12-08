package com.day0.survival.data

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class WeatherSummary(
    val pressureNow: Double,
    val trend3h: Double,
    val maxGust24h: Double,
    val maxPop24h: Int,
    val tempNow: Double,
    val text: String
)

object WeatherService {
    /** Descarga una vez con red y deja datos para usar offline. Devuelve (observación, resumen) o null. */
    fun fetch(lat: Double, lon: Double): Pair<WeatherObs, WeatherSummary>? {
        return try {
            val u = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                    "&current=temperature_2m,relative_humidity_2m,pressure_msl,wind_speed_10m,wind_gusts_10m,precipitation,cloud_cover" +
                    "&hourly=pressure_msl,precipitation_probability,wind_gusts_10m,temperature_2m" +
                    "&past_days=1&forecast_days=2&timezone=auto&wind_speed_unit=kmh", lat, lon
            )
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            if (c.responseCode !in 200..299) { c.disconnect(); return null }
            val raw = c.inputStream.bufferedReader().use { it.readText() }
            c.disconnect()
            val sum = summarize(raw) ?: return null
            val cur = JSONObject(raw).getJSONObject("current")
            val obs = WeatherObs(
                source = "API",
                pressureHpa = cur.optDouble("pressure_msl", Double.NaN),
                tempC = cur.optDouble("temperature_2m", Double.NaN),
                humidity = cur.optDouble("relative_humidity_2m", Double.NaN),
                windKmh = cur.optDouble("wind_speed_10m", Double.NaN),
                gustKmh = cur.optDouble("wind_gusts_10m", Double.NaN),
                clouds = cur.optInt("cloud_cover", -1),
                precipMm = cur.optDouble("precipitation", Double.NaN),
                note = sum.text,
                raw = raw
            )
            Pair(obs, sum)
        } catch (_: Exception) { null }
    }

    fun summarize(raw: String): WeatherSummary? = try {
        val j = JSONObject(raw)
        val cur = j.getJSONObject("current")
        val h = j.getJSONObject("hourly")
        val times = h.getJSONArray("time")
        val press = h.getJSONArray("pressure_msl")
        val pop = h.getJSONArray("precipitation_probability")
        val gust = h.getJSONArray("wind_gusts_10m")
        val curT = cur.getString("time")
        var idx = 0
        for (i in 0 until times.length()) { if (times.getString(i) <= curT) idx = i else break }
        val pNow = cur.optDouble("pressure_msl", press.optDouble(idx))
        val p3 = if (idx >= 3) press.optDouble(idx - 3, Double.NaN) else Double.NaN
        val trend = if (p3.isNaN()) 0.0 else pNow - p3
        var maxG = 0.0; var maxP = 0
        for (i in idx until minOf(times.length(), idx + 24)) {
            maxG = maxOf(maxG, gust.optDouble(i, 0.0)); maxP = maxOf(maxP, pop.optInt(i, 0))
        }
        val parts = ArrayList<String>()
        parts.add(com.day0.survival.core.WeatherMath.pressureTrendText(trend))
        if (maxG >= 60) parts.add("Rachas de hasta ${maxG.toInt()} km/h previstas (peligrosas).")
        else if (maxG >= 40) parts.add("Rachas de hasta ${maxG.toInt()} km/h previstas.")
        if (maxP >= 70) parts.add("Probabilidad de precipitación alta (${maxP}%).")
        WeatherSummary(pNow, trend, maxG, maxP, cur.optDouble("temperature_2m", Double.NaN), parts.joinToString(" "))
    } catch (_: Exception) { null }
}
