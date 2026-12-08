package com.day0.survival.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Fmt
import com.day0.survival.core.WeatherMath
import com.day0.survival.data.WeatherObs
import com.day0.survival.data.WeatherService
import com.day0.survival.sensors.SensorProfile
import com.day0.survival.vm.MainViewModel
import kotlin.math.abs

@Composable
fun AltWxScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val s by vm.settings.collectAsStateWithLifecycle()
    val alt by app.altitude.state.collectAsStateWithLifecycle()
    val pos by app.navigator.pos.collectAsStateWithLifecycle()
    val press by app.sensors.pressureHpa.collectAsStateWithLifecycle()
    val wx by vm.weather.collectAsStateWithLifecycle()
    val light by app.sensors.lightLux.collectAsStateWithLifecycle()
    var calib by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var trend by remember { mutableStateOf("Estable") }
    var clouds by remember { mutableStateOf("Parcial") }
    var windUp by remember { mutableStateOf(false) }
    var t by remember { mutableStateOf("") }
    var rh by remember { mutableStateOf("") }
    var wind by remember { mutableStateOf("") }
    var wet by remember { mutableStateOf(false) }
    var sec by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val now by rememberNow(10_000L)

    UseLocation("altwx", 3000L, 0f)
    UseSensors("altwx", SensorProfile(accelPeriodUs = 200_000, pressure = true, light = true))

    val api = wx.firstOrNull { it.source == "API" }
    val summary = api?.raw?.takeIf { it.isNotEmpty() }?.let { WeatherService.summarize(it) }

    Page("Altitud y tiempo", { nav.back() }) {
        Panel("Altímetro híbrido") {
            Kv("Altitud", if (alt.altM.isNaN()) "—" else "${alt.altM.toInt()} m  ±${alt.sigmaM.toInt()}")
            Kv("Método", alt.source)
            Kv("Desnivel acumulado", "+${alt.gainM.toInt()} m  /  -${alt.lossM.toInt()} m")
            Kv("Velocidad vertical", "${alt.vSpeedMh.toInt()} m/h")
            Kv("Barómetro del móvil", if (app.sensors.hasPressure) "Disponible: ${if (press.isNaN()) "—" else String.format(java.util.Locale.US, "%.1f hPa", press)}" else "No incluye (se usa GPS filtrado)")
            Hint(if (app.sensors.hasPressure) "El barómetro mide cambios de altura con gran precisión y el GPS corrige la deriva."
                else "Sin barómetro la altitud depende del GPS (±10-30 m). El acelerómetro solo se usa para congelar el desnivel cuando estás quieto: integrarlo para medir altura derivaría en segundos.")
            Field(calib, { calib = it }, "Calibrar con cota conocida (m)", number = true)
            RowSpace {
                Small("Calibrar") { calib.toDoubleOrNull()?.let { app.altitude.calibrate(it); calib = "" } }
                Small("Reiniciar desnivel") { app.altitude.resetTotals() }
            }
        }

        Panel("Meteorología") {
            if (summary != null && api != null) {
                Kv("Datos del", Fmt.ago(api.ts, now))
                Kv("Presión (nivel del mar)", String.format(java.util.Locale.US, "%.1f hPa", summary.pressureNow))
                Kv("Tendencia 3 h", String.format(java.util.Locale.US, "%+.1f hPa", summary.trend3h))
                Kv("Racha máx. 24 h", "${summary.maxGust24h.toInt()} km/h")
                Kv("Prob. lluvia máx. 24 h", "${summary.maxPop24h}%")
                Text(summary.text, fontSize = 14.sp)
                Spark(wx.filter { it.source == "API" && !it.pressureHpa.isNaN() }.map { it.pressureHpa }.reversed())
            } else Hint("Sin datos meteorológicos descargados. Con una conexión breve puedes descargar un pronóstico de 48 h con histórico de presión.")
            Big(if (busy) "Descargando…" else "Descargar pronóstico (requiere red)") {
                val la = pos?.lat ?: s.lastLat; val lo = pos?.lon ?: s.lastLon
                if (la.isNaN()) { msg = "Sin posición para consultar." } else {
                    busy = true; msg = ""
                    vm.io {
                        val r = WeatherService.fetch(la, lo)
                        if (r != null) { app.db.weather().insert(r.first); msg = "Pronóstico guardado para uso offline." } else msg = "No se pudo descargar (¿sin red?)."
                        busy = false
                    }
                }
            }
            if (msg.isNotEmpty()) Hint(msg)
        }

        Panel("Presión del sensor") {
            if (!app.sensors.hasPressure) Hint("Este dispositivo no tiene barómetro. Usa el pronóstico descargado o la observación manual.")
            else {
                Kv("Presión actual", if (press.isNaN()) "—" else String.format(java.util.Locale.US, "%.1f hPa", press))
                val sensorObs = wx.filter { it.source == "SENSOR" }
                if (sensorObs.size >= 2) {
                    Spark(sensorObs.map { it.pressureHpa }.reversed())
                    val ref = sensorObs.lastOrNull { now - it.ts >= 2.5 * 3_600_000 }
                    if (ref != null && !press.isNaN()) Text(WeatherMath.pressureTrendText((press - ref.pressureHpa)))
                }
                Small("Registrar lectura ahora") {
                    if (!press.isNaN()) vm.io { app.db.weather().insert(WeatherObs(source = "SENSOR", pressureHpa = press.toDouble())) }
                }
                Hint("Registra una lectura cada pocas horas para obtener la tendencia: el cambio de presión predice el tiempo.")
            }
        }

        Panel("Observación manual → pronóstico") {
            Text("Presión / barómetro:", fontSize = 13.sp)
            Chips(listOf("Bajando", "Estable", "Subiendo"), trend) { trend = it }
            Text("Cielo:", fontSize = 13.sp)
            Chips(listOf("Despejado", "Parcial", "Nuboso", "Cubierto/oscuro"), clouds) { clouds = it }
            RowSpace { Text("Viento en aumento", androidx.compose.ui.Modifier.weight(1f)); androidx.compose.material3.Switch(windUp, { windUp = it }) }
            val tr = when (trend) { "Bajando" -> -1; "Subiendo" -> 1; else -> 0 }
            val cl = when (clouds) { "Despejado" -> 0; "Parcial" -> 1; "Nuboso" -> 2; else -> 3 }
            Text("➜ " + WeatherMath.manualForecast(tr, cl, windUp), fontSize = 15.sp)
            if (light >= 0) Hint("Luz ambiente: ${light.toInt()} lux")
        }

        Panel("Riesgo térmico") {
            Field(t, { t = it }, "Temperatura (°C)", number = true)
            Field(rh, { rh = it }, "Humedad relativa (%)", number = true)
            Field(wind, { wind = it }, "Viento (km/h)", number = true)
            RowSpace { Text("Ropa mojada", androidx.compose.ui.Modifier.weight(1f)); androidx.compose.material3.Switch(wet, { wet = it }) }
            val tc = t.toDoubleOrNull(); val h = rh.toDoubleOrNull(); val w = wind.toDoubleOrNull() ?: 0.0
            if (tc != null) {
                if (tc <= 10) {
                    Kv("Sensación por viento", String.format(java.util.Locale.US, "%.1f °C", WeatherMath.windChillC(tc, w)))
                    Text("Frío: " + WeatherMath.hypothermiaRisk(tc, w, wet), fontSize = 14.sp, color = Color(0xFF64B5F6))
                }
                if (h != null) {
                    Kv("Punto de rocío", String.format(java.util.Locale.US, "%.1f °C", WeatherMath.dewPointC(tc, h)))
                    if (tc >= 26) {
                        Kv("Índice de calor", String.format(java.util.Locale.US, "%.1f °C", WeatherMath.heatIndexC(tc, h)))
                        Text("Calor: " + WeatherMath.heatRisk(tc, h), fontSize = 14.sp, color = Color(0xFFFF8A65))
                    }
                }
            }
        }

        Panel("Distancia de la tormenta") {
            Field(sec, { sec = it }, "Segundos entre relámpago y trueno", number = true)
            sec.toDoubleOrNull()?.let {
                val km = WeatherMath.flashToBangKm(it)
                Text(String.format(java.util.Locale.US, "≈ %.1f km. ", km) + if (km < 3) "Muy cerca: busca refugio ya, aléjate de cumbres, árboles aislados y agua." else if (km < 10) "Cerca: prepárate para resguardarte." else "Lejos.")
            }
        }
        Gap(12)
    }
}
