package com.day0.survival.sensors

import android.hardware.GeomagneticField
import com.day0.survival.core.Geo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

data class FusedPos(
    val lat: Double,
    val lon: Double,
    val accM: Float,
    /** GPS, RED, ESTIMADA (navegación inercial) */
    val source: String,
    val t: Long,
    val speedMs: Float = 0f
)

/**
 * Fusiona GPS + pasos + rumbo. Cuando el GPS se pierde o es muy impreciso (cañón, dosel, interior)
 * estima la posición avanzando paso a paso desde el último fix fiable (navegación inercial / dead reckoning).
 */
class Navigator(
    private val loc: LocationHub,
    private val sensors: SensorHub,
    private val stepLengthProvider: () -> Float
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val pos = MutableStateFlow<FusedPos?>(null)
    val drDistanceM = MutableStateFlow(0.0)
    val declination = MutableStateFlow(0f)
    var drEnabled = true

    private var anchorLat = Double.NaN
    private var anchorLon = Double.NaN
    private var curLat = Double.NaN
    private var curLon = Double.NaN
    private var anchorAcc = 10f
    private var drMeters = 0.0
    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            loc.location.collect { l ->
                if (l == null) return@collect
                val good = l.hasAccuracy() && l.accuracy <= 40f
                val netOk = l.provider == "network" && l.hasAccuracy() && l.accuracy <= 300f
                if (good || (netOk && pos.value?.source != "GPS")) {
                    curLat = l.latitude; curLon = l.longitude
                    if (good) {
                        anchorLat = curLat; anchorLon = curLon; anchorAcc = l.accuracy; drMeters = 0.0
                        drDistanceM.value = 0.0
                    }
                    pos.value = FusedPos(
                        l.latitude, l.longitude, if (l.hasAccuracy()) l.accuracy else 50f,
                        if (good) "GPS" else "RED", System.currentTimeMillis(), if (l.hasSpeed()) l.speed else 0f
                    )
                    try {
                        declination.value = GeomagneticField(
                            l.latitude.toFloat(), l.longitude.toFloat(),
                            (if (l.hasAltitude()) l.altitude else 0.0).toFloat(), System.currentTimeMillis()
                        ).declination
                    } catch (_: Exception) { }
                } else if (pos.value == null) {
                    pos.value = FusedPos(l.latitude, l.longitude, l.accuracy, "RED", System.currentTimeMillis())
                }
            }
        }
        scope.launch {
            sensors.stepEvents.collect {
                if (!drEnabled || curLat.isNaN()) return@collect
                val gpsAge = System.currentTimeMillis() - loc.lastGoodFixAt
                if (gpsAge < 12_000L) return@collect // GPS fiable: no hace falta estimar
                val hMag = sensors.heading.value
                if (hMag.isNaN()) return@collect
                val trueHeading = (hMag + declination.value + 360f) % 360f
                val step = stepLengthProvider().toDouble()
                val (nl, no) = Geo.destination(curLat, curLon, trueHeading.toDouble(), step)
                curLat = nl; curLon = no
                drMeters += step
                drDistanceM.value = drMeters
                pos.value = FusedPos(
                    curLat, curLon, (anchorAcc + 0.1f * drMeters.toFloat() + 5f), "ESTIMADA",
                    System.currentTimeMillis()
                )
            }
        }
    }

    fun trueHeading(): Float {
        val h = sensors.heading.value
        return if (h.isNaN()) Float.NaN else (h + declination.value + 360f) % 360f
    }

    fun stop() { started = false }

    fun uncertainty(): Float = pos.value?.accM ?: Float.NaN

}
