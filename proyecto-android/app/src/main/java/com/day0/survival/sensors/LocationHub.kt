package com.day0.survival.sensors

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow

data class GnssInfo(val visible: Int = 0, val used: Int = 0)

/** GPS/Red con LocationManager (sin depender de Google Play Services). */
@Suppress("DEPRECATION")
class LocationHub(private val context: Context) : LocationListener {
    private val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    private val main = Handler(Looper.getMainLooper())

    val location = MutableStateFlow<Location?>(null)
    val gnss = MutableStateFlow(GnssInfo())
    val running = MutableStateFlow(false)
    val gpsEnabled = MutableStateFlow(true)

    /** Último fix con precisión útil (≤ 60 m) y su instante. */
    @Volatile var lastGoodFix: Location? = null
    @Volatile var lastGoodFixAt: Long = 0L

    private var intervalMs = 20_000L
    private var minDist = 10f
    private var gnssCb: GnssStatus.Callback? = null
    private val owners = LinkedHashMap<String, Pair<Long, Float>>()

    @Synchronized
    fun request(owner: String, intervalMs: Long, minDistM: Float) {
        owners[owner] = Pair(intervalMs, minDistM)
        reapply()
    }

    @Synchronized
    fun release(owner: String) {
        if (owners.remove(owner) != null) reapply()
    }

    @SuppressLint("MissingPermission")
    private fun reapply() {
        stopInternal()
        if (owners.isEmpty()) return
        intervalMs = owners.values.minOf { it.first }
        minDist = owners.values.minOf { it.second }
        try {
            gpsEnabled.value = lm.isProviderEnabled(LocationManager.GPS_PROVIDER)
            if (lm.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, intervalMs, minDist, this, Looper.getMainLooper())
            }
            if (lm.allProviders.contains(LocationManager.NETWORK_PROVIDER)) {
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, maxOf(intervalMs, 30_000L), maxOf(minDist, 25f), this, Looper.getMainLooper())
            }
            val cb = object : GnssStatus.Callback() {
                override fun onSatelliteStatusChanged(status: GnssStatus) {
                    var used = 0
                    for (i in 0 until status.satelliteCount) if (status.usedInFix(i)) used++
                    gnss.value = GnssInfo(status.satelliteCount, used)
                }
            }
            gnssCb = cb
            lm.registerGnssStatusCallback(cb, main)
            running.value = true
            if (location.value == null) {
                (lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER))?.let { accept(it) }
            }
        } catch (_: SecurityException) {
            running.value = false
        } catch (_: Exception) {
            running.value = false
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopInternal() {
        try { lm.removeUpdates(this) } catch (_: Exception) { }
        try { gnssCb?.let { lm.unregisterGnssStatusCallback(it) } } catch (_: Exception) { }
        gnssCb = null
        running.value = false
    }

    private fun accept(loc: Location) {
        val cur = location.value
        val isGps = loc.provider == LocationManager.GPS_PROVIDER
        val curIsRecentGps = cur != null && cur.provider == LocationManager.GPS_PROVIDER &&
                (System.currentTimeMillis() - cur.time) < 30_000L
        if (!isGps && curIsRecentGps) return
        location.value = Location(loc)
        if (loc.hasAccuracy() && loc.accuracy <= 60f) {
            lastGoodFix = Location(loc)
            lastGoodFixAt = System.currentTimeMillis()
        }
    }

    override fun onLocationChanged(loc: Location) { accept(loc) }
    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    override fun onProviderEnabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) gpsEnabled.value = true
    }
    override fun onProviderDisabled(provider: String) {
        if (provider == LocationManager.GPS_PROVIDER) gpsEnabled.value = false
    }

    fun hasMslAltitude(l: Location): Boolean =
        Build.VERSION.SDK_INT >= 34 && l.hasMslAltitude()

    fun altitudeOf(l: Location): Double =
        if (Build.VERSION.SDK_INT >= 34 && l.hasMslAltitude()) l.mslAltitudeMeters else l.altitude
}
