package com.day0.survival.core

import com.day0.survival.data.Day0Db
import com.day0.survival.data.Supplies
import com.day0.survival.data.WeatherService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

data class Alert(val key: String, val level: Int, val title: String, val text: String)

/** Reglas de alerta proactivas, evaluadas localmente. Nivel: 0 info, 1 aviso, 2 crítico. */
class AlertEngine(private val db: Day0Db) {
    val alerts = MutableStateFlow<List<Alert>>(emptyList())
    private val notified = HashMap<String, Long>()

    data class Input(
        val s: Settings,
        val lat: Double, val lon: Double, val posAcc: Float,
        val gpsAgeMs: Long,
        val battPct: Int, val charging: Boolean,
        val stationaryMin: Long,
        val sosActive: Boolean
    )

    suspend fun evaluate(i: Input, now: Long = System.currentTimeMillis()): List<Alert> {
        val out = ArrayList<Alert>()
        val s = i.s
        val hasPos = !i.lat.isNaN()

        // Batería
        if (i.battPct in 0..9 && !i.charging) out.add(Alert("batt10", 2, "Batería crítica ${i.battPct}%", "Activa el modo Crisis/Largo plazo y apaga lo que no necesites."))
        else if (i.battPct in 10..19 && !i.charging) out.add(Alert("batt20", 1, "Batería baja ${i.battPct}%", "Reduce el brillo, cierra la IA y la cámara."))

        // Anochecer lejos del origen
        if (hasPos && (s.mode == Mode.SENDERISMO || s.mode == Mode.NORMAL)) {
            val m = Astro.minutesToSunset(i.lat, i.lon, now)
            if (m != null && m in 0..90 && !s.startLat.isNaN()) {
                val d = Geo.distanceM(i.lat, i.lon, s.startLat, s.startLon)
                if (d > 1500) out.add(Alert("dusk", 1, "Anochece en $m min",
                    "Estás a ${Geo.fmtDist(d)} de tu punto de inicio. Valora volver o preparar refugio y luz."))
            }
            if (m != null && m < 0 && m > -240 && !s.startLat.isNaN()) {
                val d = Geo.distanceM(i.lat, i.lon, s.startLat, s.startLon)
                if (d > 1500) out.add(Alert("night", 2, "Ya es de noche",
                    "A ${Geo.fmtDist(d)} del inicio. Evita terreno técnico; considera vivaquear."))
            }
        }

        // GPS perdido en ruta
        if (s.mode == Mode.SENDERISMO && i.gpsAgeMs > 10 * 60_000L)
            out.add(Alert("nogps", 1, "Sin fix GPS fiable", "Llevas más de 10 min sin posición precisa. Navegación inercial activa."))

        // Inactividad
        if (s.mode == Mode.SENDERISMO && i.stationaryMin >= s.inactivityMin / 2 && i.stationaryMin < s.inactivityMin)
            out.add(Alert("still", 0, "Inmóvil ${i.stationaryMin} min", "Si no te mueves, Day0 te preguntará a los ${s.inactivityMin} min."))

        // Suministros y caducidades
        val rep = Supplies.compute(db.inventory().allNow(), s, now)
        val longTerm = s.mode == Mode.CRISIS || s.mode == Mode.LARGO_PLAZO
        if (rep.expired.isNotEmpty()) out.add(Alert("expired", 1, "${rep.expired.size} suministros caducados", rep.expired.take(4).joinToString { it.name }))
        if (rep.expiringSoon.isNotEmpty()) out.add(Alert("expsoon", 0, "${rep.expiringSoon.size} caducan en 30 días", rep.expiringSoon.take(4).joinToString { it.name }))
        if (rep.lowStock.isNotEmpty()) out.add(Alert("low", 1, "Stock bajo", rep.lowStock.take(5).joinToString { it.name }))
        if (rep.waterLiters > 0 || longTerm) {
            if (rep.waterDays < 3) out.add(Alert("water3", if (longTerm) 2 else 1, "Agua: ${String.format(java.util.Locale.US, "%.1f", rep.waterDays)} días", "Menos de 3 días para ${s.people} persona(s). Busca/purifica agua."))
            if (rep.foodDays < 7 && (longTerm || rep.foodKcal > 0))
                out.add(Alert("food7", if (longTerm) 2 else 0, "Comida: ${String.format(java.util.Locale.US, "%.1f", rep.foodDays)} días", "Menos de 7 días de comida. Racionar y planificar."))
        }

        // Meteo (datos descargados la última vez que hubo red)
        val api = db.weather().lastApi()
        if (api != null && now - api.ts < 12 * 3_600_000L && api.raw.isNotEmpty()) {
            WeatherService.summarize(api.raw)?.let { w ->
                if (w.trend3h <= -3) out.add(Alert("wxdrop", 1, "Presión cayendo ${String.format(java.util.Locale.US, "%.1f", w.trend3h)} hPa/3h", "Empeoramiento probable. " + w.text))
                if (w.maxGust24h >= 60) out.add(Alert("wxgust", 2, "Rachas fuertes previstas", "Hasta ${w.maxGust24h.toInt()} km/h en 24 h."))
                else if (w.maxPop24h >= 80) out.add(Alert("wxrain", 0, "Lluvia probable", "${w.maxPop24h}% de probabilidad en 24 h."))
            }
        }
        if (api == null || now - api.ts > 24 * 3_600_000L) {
            // sin datos recientes: no alertar, solo informar en Meteo
        }

        if (i.sosActive) out.add(0, Alert("sos", 2, "SOS ACTIVO", "Difundiendo tu posición por todas las vías disponibles."))

        alerts.value = out
        return out.filter { abs(it.level) >= 1 }
    }

    /** Devuelve las alertas que aún no se han notificado en las últimas [cooldownMs]. */
    fun fresh(list: List<Alert>, now: Long = System.currentTimeMillis(), cooldownMs: Long = 6 * 3_600_000L): List<Alert> {
        val res = list.filter { a -> (notified[a.key] ?: 0L) + (if (a.level >= 2) cooldownMs / 3 else cooldownMs) < now }
        res.forEach { notified[it.key] = now }
        return res
    }
}
