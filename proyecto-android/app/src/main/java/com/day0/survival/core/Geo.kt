package com.day0.survival.core

import kotlin.math.*

object Geo {
    private const val R = 6371008.8

    fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dp = p2 - p1
        val dl = Math.toRadians(lon2 - lon1)
        val a = sin(dp / 2).pow(2) + cos(p1) * cos(p2) * sin(dl / 2).pow(2)
        return 2 * R * asin(min(1.0, sqrt(a)))
    }

    /** Rumbo inicial 0..360 (verdadero). */
    fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val p1 = Math.toRadians(lat1)
        val p2 = Math.toRadians(lat2)
        val dl = Math.toRadians(lon2 - lon1)
        val y = sin(dl) * cos(p2)
        val x = cos(p1) * sin(p2) - sin(p1) * cos(p2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun destination(lat: Double, lon: Double, bearingDeg: Double, distM: Double): Pair<Double, Double> {
        val d = distM / R
        val b = Math.toRadians(bearingDeg)
        val p1 = Math.toRadians(lat)
        val l1 = Math.toRadians(lon)
        val p2 = asin(sin(p1) * cos(d) + cos(p1) * sin(d) * cos(b))
        val l2 = l1 + atan2(sin(b) * sin(d) * cos(p1), cos(d) - sin(p1) * sin(p2))
        return Pair(Math.toDegrees(p2), ((Math.toDegrees(l2) + 540.0) % 360.0) - 180.0)
    }

    fun angleDiff(a: Double, b: Double): Double {
        var d = (a - b + 540.0) % 360.0 - 180.0
        if (d < -180) d += 360.0
        return d
    }

    fun fmtDist(m: Double): String = when {
        m.isNaN() -> "—"
        m < 1000 -> "${m.roundToInt()} m"
        m < 10000 -> String.format(java.util.Locale.US, "%.2f km", m / 1000)
        else -> String.format(java.util.Locale.US, "%.1f km", m / 1000)
    }

    fun cardinal(deg: Double): String {
        val names = arrayOf("N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE", "S", "SSO", "SO", "OSO", "O", "ONO", "NO", "NNO")
        return names[(((deg % 360) + 360) % 360 / 22.5 + 0.5).toInt() % 16]
    }

    fun dd(lat: Double, lon: Double): String = String.format(java.util.Locale.US, "%.6f, %.6f", lat, lon)

    fun dms(lat: Double, lon: Double): String {
        fun one(v: Double, pos: String, neg: String): String {
            val a = abs(v)
            val d = a.toInt()
            val m = ((a - d) * 60).toInt()
            val s = (a - d - m / 60.0) * 3600
            return String.format(java.util.Locale.US, "%d°%02d'%04.1f\"%s", d, m, s, if (v >= 0) pos else neg)
        }
        return one(lat, "N", "S") + " " + one(lon, "E", "O")
    }

    /** UTM (WGS84). Devuelve p. ej. "30T 441234 4472345". */
    fun utm(lat: Double, lon: Double): String {
        if (lat < -80 || lat > 84) return "fuera de UTM"
        val a = 6378137.0
        val f = 1 / 298.257223563
        val k0 = 0.9996
        val e2 = f * (2 - f)
        val ep2 = e2 / (1 - e2)
        var zone = ((lon + 180) / 6).toInt() + 1
        if (zone > 60) zone = 60
        // Excepciones de Noruega/Svalbard
        if (lat in 56.0..64.0 && lon in 3.0..12.0) zone = 32
        val lon0 = Math.toRadians((zone - 1) * 6 - 180 + 3.0)
        val phi = Math.toRadians(lat)
        val lam = Math.toRadians(lon)
        val n = a / sqrt(1 - e2 * sin(phi).pow(2))
        val t = tan(phi).pow(2)
        val c = ep2 * cos(phi).pow(2)
        val aa = cos(phi) * (lam - lon0)
        val m = a * ((1 - e2 / 4 - 3 * e2 * e2 / 64 - 5 * e2.pow(3) / 256) * phi -
                (3 * e2 / 8 + 3 * e2 * e2 / 32 + 45 * e2.pow(3) / 1024) * sin(2 * phi) +
                (15 * e2 * e2 / 256 + 45 * e2.pow(3) / 1024) * sin(4 * phi) -
                (35 * e2.pow(3) / 3072) * sin(6 * phi))
        val x = k0 * n * (aa + (1 - t + c) * aa.pow(3) / 6 +
                (5 - 18 * t + t * t + 72 * c - 58 * ep2) * aa.pow(5) / 120) + 500000.0
        var y = k0 * (m + n * tan(phi) * (aa * aa / 2 + (5 - t + 9 * c + 4 * c * c) * aa.pow(4) / 24 +
                (61 - 58 * t + t * t + 600 * c - 330 * ep2) * aa.pow(6) / 720))
        if (lat < 0) y += 10000000.0
        val bands = "CDEFGHJKLMNPQRSTUVWX"
        val band = bands[min(19, max(0, ((lat + 80) / 8).toInt()))]
        return "$zone$band ${x.roundToInt()} ${y.roundToInt()}"
    }

    /** Localizador Maidenhead (radioaficionados), 6 caracteres. */
    fun maidenhead(lat: Double, lon: Double): String {
        val lo = lon + 180.0
        val la = lat + 90.0
        val sb = StringBuilder()
        sb.append('A' + (lo / 20).toInt())
        sb.append('A' + (la / 10).toInt())
        sb.append('0' + ((lo % 20) / 2).toInt())
        sb.append('0' + (la % 10).toInt())
        sb.append('a' + ((lo % 2) * 12).toInt())
        sb.append('a' + ((la % 1) * 24).toInt())
        return sb.toString()
    }

    fun geoUri(lat: Double, lon: Double) = "geo:${String.format(java.util.Locale.US, "%.6f,%.6f", lat, lon)}"
    fun mapsLink(lat: Double, lon: Double) = "https://maps.google.com/?q=${String.format(java.util.Locale.US, "%.6f,%.6f", lat, lon)}"
}
