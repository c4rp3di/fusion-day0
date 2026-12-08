package com.day0.survival.sensors

/**
 * Detecta caída: caída libre (<0.5 g) o impacto fuerte (>2.8 g) seguido de quietud ≥ 4 s.
 * Es una heurística: puede dar falsos positivos, por eso siempre hay cuenta atrás cancelable.
 */
class FallDetector(private val onFall: () -> Unit) {
    private var impactNs = 0L
    private var freeFallNs = 0L
    private var armed = false
    private var calmSince = 0L
    private var lastFireNs = 0L

    fun onSample(tNs: Long, mag: Float) {
        val g = mag / 9.81f
        if (g < 0.5f) freeFallNs = tNs
        if (g > 2.8f && (tNs - freeFallNs < 1_200_000_000L || g > 4.0f)) {
            impactNs = tNs; armed = true; calmSince = 0L
        }
        if (armed) {
            val sinceImpact = tNs - impactNs
            val still = g in 0.85f..1.15f
            if (sinceImpact > 700_000_000L) {
                if (still) {
                    if (calmSince == 0L) calmSince = tNs
                    if (tNs - calmSince >= 4_000_000_000L) {
                        armed = false
                        if (tNs - lastFireNs > 30_000_000_000L) { lastFireNs = tNs; onFall() }
                    }
                } else if (g > 1.4f || g < 0.7f) {
                    calmSince = 0L // sigue moviéndose: probablemente se levantó
                }
            }
            if (sinceImpact > 20_000_000_000L) { armed = false; calmSince = 0L }
        }
    }
}
