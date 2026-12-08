package com.day0.survival.core

import kotlin.math.*

object WeatherMath {
    fun dewPointC(tC: Double, rh: Double): Double {
        val a = 17.625
        val b = 243.04
        val g = ln(rh.coerceIn(1.0, 100.0) / 100.0) + a * tC / (b + tC)
        return b * g / (a - g)
    }

    /** Índice de calor (Rothfusz). Solo válido > 26 °C. */
    fun heatIndexC(tC: Double, rh: Double): Double {
        val t = tC * 9 / 5 + 32
        var hi = 0.5 * (t + 61.0 + (t - 68.0) * 1.2 + rh * 0.094)
        if (hi >= 80) {
            hi = -42.379 + 2.04901523 * t + 10.14333127 * rh - 0.22475541 * t * rh -
                    0.00683783 * t * t - 0.05481717 * rh * rh + 0.00122874 * t * t * rh +
                    0.00085282 * t * rh * rh - 0.00000199 * t * t * rh * rh
        }
        return (hi - 32) * 5 / 9
    }

    /** Sensación térmica por viento (Environment Canada). Válido ≤ 10 °C y viento ≥ 4.8 km/h. */
    fun windChillC(tC: Double, windKmh: Double): Double {
        if (tC > 10 || windKmh < 4.8) return tC
        val v = windKmh.pow(0.16)
        return 13.12 + 0.6215 * tC - 11.37 * v + 0.3965 * tC * v
    }

    /** Altitud barométrica (ISA) respecto a presión de referencia. */
    fun altitudeFromPressure(p: Double, p0: Double): Double = 44330.0 * (1.0 - (p / p0).pow(1.0 / 5.255))

    fun seaLevelPressure(p: Double, altM: Double): Double = p / (1.0 - altM / 44330.0).pow(5.255)

    fun hypothermiaRisk(tC: Double, windKmh: Double, wet: Boolean): String {
        val eff = windChillC(tC, windKmh) - if (wet) 8 else 0
        return when {
            eff < -25 -> "EXTREMO: congelación en minutos. Refugio inmediato."
            eff < -10 -> "ALTO: riesgo serio de congelación e hipotermia."
            eff < 0 -> "MODERADO: abrígate por capas, evita sudar y mojarte."
            eff < 10 -> "BAJO-MODERADO: vigila temblores, manos torpes."
            else -> "BAJO"
        }
    }

    fun heatRisk(tC: Double, rh: Double): String {
        val hi = heatIndexC(tC, rh)
        return when {
            hi >= 54 -> "PELIGRO EXTREMO: golpe de calor inminente. Sombra, agua, reposo."
            hi >= 41 -> "PELIGRO: agotamiento/golpe de calor probables con esfuerzo."
            hi >= 32 -> "PRECAUCIÓN EXTREMA: hidrátate, reduce esfuerzo."
            hi >= 27 -> "PRECAUCIÓN: fatiga posible con exposición prolongada."
            else -> "BAJO"
        }
    }

    fun flashToBangKm(seconds: Double): Double = seconds * 0.343

    /** Tendencia de presión (hPa en 3 h) → texto. */
    fun pressureTrendText(deltaHpa3h: Double): String = when {
        deltaHpa3h <= -6 -> "Caída muy rápida: temporal probable en pocas horas."
        deltaHpa3h <= -3 -> "Caída rápida: empeoramiento, viento y lluvia probables."
        deltaHpa3h <= -1 -> "Caída lenta: tiempo tendiendo a empeorar."
        deltaHpa3h < 1 -> "Estable: sin cambios relevantes."
        deltaHpa3h < 3 -> "Subida lenta: mejoría gradual."
        else -> "Subida rápida: mejora, posible viento fuerte pasajero."
    }

    /** Pronóstico manual muy simple a partir de observaciones. */
    fun manualForecast(trend: Int, clouds: Int, windRising: Boolean): String {
        // trend: -1 bajando, 0 estable, 1 subiendo ; clouds: 0 despejado .. 3 cubierto/oscuro
        return when {
            trend < 0 && clouds >= 2 && windRising -> "Empeoramiento probable (lluvia/viento) en las próximas horas."
            trend < 0 && clouds >= 2 -> "Nubosidad creciente con presión bajando: posible lluvia."
            trend < 0 -> "Presión bajando: vigila el cielo, el tiempo puede cambiar."
            trend > 0 && clouds <= 1 -> "Mejoría: tiempo estable en las próximas horas."
            clouds == 3 -> "Cielo cubierto: posible lluvia ligera."
            windRising -> "Viento en aumento: posible frente cercano."
            else -> "Sin cambios significativos esperables."
        }
    }
}
