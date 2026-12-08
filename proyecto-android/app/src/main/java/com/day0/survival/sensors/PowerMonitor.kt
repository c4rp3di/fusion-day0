package com.day0.survival.sensors

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import com.day0.survival.core.Mode
import com.day0.survival.data.Day0Db
import com.day0.survival.data.PowerSample
import kotlinx.coroutines.flow.MutableStateFlow

data class BatteryInfo(
    val pct: Int = -1,
    val charging: Boolean = false,
    val tempC: Double = Double.NaN,
    val voltageMv: Int = 0,
    val currentMa: Int = 0
)

class PowerMonitor(private val context: Context, private val db: Day0Db) {
    val battery = MutableStateFlow(BatteryInfo())
    private var lastSampleTs = 0L
    private var lastSamplePct = -1
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { read(i) }
    }

    fun start() {
        if (registered) return
        try {
            val sticky = context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            registered = true
            if (sticky != null) read(sticky)
        } catch (_: Exception) { }
    }

    fun stop() {
        if (!registered) return
        try { context.unregisterReceiver(receiver) } catch (_: Exception) { }
        registered = false
    }

    private fun read(i: Intent) {
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10.0
        val volt = i.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        var ma = 0
        try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
            ma = (bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) / 1000)
        } catch (_: Exception) { }
        battery.value = BatteryInfo(pct, charging, temp, volt, ma)
    }

    /** Guarda una muestra si cambió el porcentaje o pasaron 10 min. */
    suspend fun sample(mode: Mode) {
        val b = battery.value
        if (b.pct < 0) return
        val now = System.currentTimeMillis()
        if (b.pct != lastSamplePct || now - lastSampleTs > 600_000L) {
            db.power().insert(PowerSample(ts = now, pct = b.pct, charging = b.charging, tempC = b.tempC, mode = mode.name))
            lastSampleTs = now; lastSamplePct = b.pct
            db.power().prune(now - 14L * 86_400_000L)
        }
    }

    companion object {
        /** Consumo típico (%/h) de partida por modo cuando aún no hay historial. */
        fun defaultDrain(mode: Mode): Double = when (mode) {
            Mode.NORMAL -> 4.0
            Mode.SENDERISMO -> 6.0
            Mode.CRISIS -> 2.5
            Mode.LARGO_PLAZO -> 1.2
        }

        /**
         * Horas restantes. Usa regresión sobre las muestras de descarga recientes de ese mismo modo;
         * si no hay datos suficientes cae al consumo por defecto. Devuelve (horas, fiable).
         */
        fun estimateHours(pct: Int, samples: List<PowerSample>, mode: Mode): Pair<Double, Boolean> {
            if (pct <= 0) return Pair(0.0, true)
            val rel = samples.filter { !it.charging && it.mode == mode.name }.takeLast(40)
            if (rel.size >= 4) {
                val first = rel.first(); val last = rel.last()
                val dtH = (last.ts - first.ts) / 3_600_000.0
                val drop = (first.pct - last.pct).toDouble()
                if (dtH >= 0.5 && drop >= 1.0) return Pair(pct / (drop / dtH), true)
            }
            return Pair(pct / defaultDrain(mode), false)
        }
    }
}
