package com.day0.survival.sensors

import android.location.Location
import com.day0.survival.core.WeatherMath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

data class AltState(
    val altM: Double = Double.NaN,
    val gainM: Double = 0.0,
    val lossM: Double = 0.0,
    val vSpeedMh: Double = 0.0,
    val source: String = "—",
    val sigmaM: Double = 99.0
)

/**
 * Altimetría híbrida:
 *  - Filtro de Kalman 1D sobre la altitud GPS (sin barómetro, es lo único fiable: el acelerómetro
 *    no sirve para integrar altura, deriva en segundos).
 *  - Si el móvil TIENE barómetro, se usa como altura relativa de alta resolución, anclada al GPS.
 *  - Calibración manual (cota conocida) como corrección.
 *  - La quietud (acelerómetro) congela los acumulados para que el ruido GPS no sume desnivel falso.
 */
class AltitudeFusion(private val loc: LocationHub, private val sensors: SensorHub) {
    val state = MutableStateFlow(AltState())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var x = Double.NaN
    private var p = 100.0
    private var offset = 0.0
    private var baroRefP = Double.NaN
    private var baroRefAlt = Double.NaN
    private var gain = 0.0
    private var loss = 0.0
    private var lastRef = Double.NaN
    private var lastT = 0L
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            loc.location.collect { l -> if (l != null) onGps(l) }
        }
        scope.launch {
            sensors.pressureHpa.collect { pr -> if (!pr.isNaN()) onBaro(pr.toDouble()) }
        }
    }

    /** Calibra con una cota conocida (p. ej. cima, mapa o pueblo). */
    fun calibrate(knownAltM: Double) {
        val cur = state.value.altM
        if (!cur.isNaN()) offset += knownAltM - cur
        x = if (x.isNaN()) knownAltM else x + (knownAltM - cur)
        baroRefP = sensors.pressureHpa.value.toDouble()
        baroRefAlt = knownAltM
        publish("MANUAL", 3.0)
    }

    fun resetTotals() { gain = 0.0; loss = 0.0; publish(state.value.source, state.value.sigmaM) }

    private fun onGps(l: Location) {
        if (!l.hasAltitude()) return
        val z = loc.altitudeOf(l) + offset
        val vAcc = if (android.os.Build.VERSION.SDK_INT >= 26 && l.hasVerticalAccuracy()) l.verticalAccuracyMeters.toDouble() else 12.0
        val r = (vAcc * vAcc).coerceIn(4.0, 2500.0)
        if (x.isNaN()) { x = z; p = r } else {
            p += 0.05 // ruido de proceso
            val k = p / (p + r)
            x += k * (z - x)
            p *= (1 - k)
        }
        if (baroRefP.isNaN() && sensors.hasPressure && !sensors.pressureHpa.value.isNaN()) {
            baroRefP = sensors.pressureHpa.value.toDouble(); baroRefAlt = x
        }
        track(x, System.currentTimeMillis())
        publish(if (sensors.hasPressure) "GPS+BARÓMETRO" else "GPS (Kalman)", kotlin.math.sqrt(p))
    }

    private fun onBaro(pr: Double) {
        if (baroRefP.isNaN()) return
        val rel = baroRefAlt + WeatherMath.altitudeFromPressure(pr, baroRefP)
        // fusión complementaria: el barómetro manda a corto plazo, el GPS corrige la deriva
        if (x.isNaN()) x = rel else x += 0.35 * (rel - x)
        track(x, System.currentTimeMillis())
        publish("GPS+BARÓMETRO", 2.0)
    }

    private fun track(alt: Double, t: Long) {
        if (sensors.stationary.value) { lastT = t; return }
        if (lastRef.isNaN()) { lastRef = alt; lastT = t; return }
        val d = alt - lastRef
        if (abs(d) >= 3.0) { // histéresis de 3 m contra el ruido
            if (d > 0) gain += d else loss += -d
            val dtH = (t - lastT) / 3_600_000.0
            val vs = if (dtH > 0) d / dtH else 0.0
            lastRef = alt; lastT = t
            state.value = state.value.copy(vSpeedMh = vs)
        }
    }

    private fun publish(src: String, sigma: Double) {
        state.value = state.value.copy(altM = x, gainM = gain, lossM = loss, source = src, sigmaM = sigma)
    }
}
