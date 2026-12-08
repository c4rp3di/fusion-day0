package com.day0.survival.core

import kotlin.math.*

object Astro {
    private fun jd(ms: Long) = ms / 86400000.0 + 2440587.5
    private fun fromJd(j: Double) = ((j - 2440587.5) * 86400000.0).toLong()

    /** Devuelve (orto, ocaso) en epoch ms alrededor de [nowMs], o null en día/noche polar. */
    fun sunTimes(lat: Double, lon: Double, nowMs: Long, altDeg: Double = -0.833): Pair<Long, Long>? {
        val jdate = jd(nowMs)
        val n = ceil(jdate - 2451545.0 + 0.0008)
        val lw = -lon
        val jStar = n - lw / 360.0
        val m = (357.5291 + 0.98560028 * jStar) % 360.0
        val mr = Math.toRadians(m)
        val c = 1.9148 * sin(mr) + 0.0200 * sin(2 * mr) + 0.0003 * sin(3 * mr)
        val lambda = (m + c + 180.0 + 102.9372) % 360.0
        val lr = Math.toRadians(lambda)
        val jTransit = 2451545.0 + jStar + 0.0053 * sin(mr) - 0.0069 * sin(2 * lr)
        val sinDec = sin(lr) * sin(Math.toRadians(23.4397))
        val dec = asin(sinDec)
        val phi = Math.toRadians(lat)
        val cosW = (sin(Math.toRadians(altDeg)) - sin(phi) * sinDec) / (cos(phi) * cos(dec))
        if (cosW > 1.0 || cosW < -1.0) return null
        val w = Math.toDegrees(acos(cosW))
        return Pair(fromJd(jTransit - w / 360.0), fromJd(jTransit + w / 360.0))
    }

    /** Altura del sol sobre el horizonte (grados) y acimut verdadero. */
    fun sunPosition(lat: Double, lon: Double, ms: Long): Pair<Double, Double> {
        val d = jd(ms) - 2451545.0
        val g = Math.toRadians((357.529 + 0.98560028 * d) % 360.0)
        val q = (280.459 + 0.98564736 * d) % 360.0
        val l = Math.toRadians((q + 1.915 * sin(g) + 0.020 * sin(2 * g)) % 360.0)
        val e = Math.toRadians(23.439 - 0.00000036 * d)
        val ra = atan2(cos(e) * sin(l), cos(l))
        val dec = asin(sin(e) * sin(l))
        val gmst = (18.697374558 + 24.06570982441908 * d) % 24.0
        val lst = Math.toRadians(((gmst * 15.0) + lon) % 360.0)
        val ha = lst - ra
        val phi = Math.toRadians(lat)
        val alt = asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(ha))
        val az = atan2(-sin(ha), tan(dec) * cos(phi) - sin(phi) * cos(ha))
        return Pair(Math.toDegrees(alt), (Math.toDegrees(az) + 360.0) % 360.0)
    }

    data class Moon(val ageDays: Double, val illumination: Double, val name: String, val emoji: String)

    fun moon(ms: Long): Moon {
        val synodic = 29.530588853
        var age = (jd(ms) - 2451550.1) % synodic
        if (age < 0) age += synodic
        val illum = (1 - cos(2 * PI * age / synodic)) / 2
        val (name, emoji) = when {
            age < 1.85 -> "Luna nueva" to "🌑"
            age < 5.53 -> "Creciente" to "🌒"
            age < 9.22 -> "Cuarto creciente" to "🌓"
            age < 12.91 -> "Gibosa creciente" to "🌔"
            age < 16.61 -> "Luna llena" to "🌕"
            age < 20.30 -> "Gibosa menguante" to "🌖"
            age < 23.99 -> "Cuarto menguante" to "🌗"
            age < 27.68 -> "Menguante" to "🌘"
            else -> "Luna nueva" to "🌑"
        }
        return Moon(age, illum, name, emoji)
    }

    /** Minutos hasta el ocaso (negativo si ya se puso), o null. */
    fun minutesToSunset(lat: Double, lon: Double, nowMs: Long): Long? {
        val t = sunTimes(lat, lon, nowMs) ?: return null
        return (t.second - nowMs) / 60000L
    }
}
