package com.day0.survival.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Astro
import com.day0.survival.core.Fmt
import com.day0.survival.core.Geo
import com.day0.survival.core.Mode
import com.day0.survival.data.Supplies
import com.day0.survival.sensors.PowerMonitor
import com.day0.survival.service.Day0Service
import com.day0.survival.vm.MainViewModel

@Composable
fun HomeScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val pos by app.navigator.pos.collectAsStateWithLifecycle()
    val batt by app.power.battery.collectAsStateWithLifecycle()
    val alerts by app.alertEngine.alerts.collectAsStateWithLifecycle()
    val gnss by app.location.gnss.collectAsStateWithLifecycle()
    val alt by app.altitude.state.collectAsStateWithLifecycle()
    val samples by vm.powerSamples.collectAsStateWithLifecycle()
    val inv by vm.inventory.collectAsStateWithLifecycle()
    val status by app.router.status.collectAsStateWithLifecycle()
    val now by rememberNow()
    var svcOn by remember { mutableStateOf(Day0Service.running) }
    UseLocation("home", s.mode.gpsIntervalMs.coerceAtMost(10_000L), 0f)

    Page("Day0", null) {
        Panel("Modo de operación") {
            Chips(Mode.values().map { it.emoji + " " + it.label }, s.mode.emoji + " " + s.mode.label) { sel ->
                val m = Mode.values().first { it.emoji + " " + it.label == sel }
                vm.update { it.copy(mode = m) }
            }
            Hint(s.mode.desc)
        }

        if (alerts.isNotEmpty()) {
            Panel("Alertas", MaterialTheme.colorScheme.error) {
                alerts.sortedByDescending { it.level }.take(6).forEach { a ->
                    val c = when (a.level) { 2 -> Color(0xFFFF5252); 1 -> Color(0xFFFFB300); else -> Color(0xFF9AA5B1) }
                    Column {
                        Text(a.title, color = c, style = MaterialTheme.typography.titleSmall)
                        Text(a.text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        Big("🆘  SOS", Color(0xFFD32F2F)) { nav.go(Dest.SOS) }

        Panel("Situación") {
            if (pos != null) {
                val p = pos!!
                Kv("Posición", Geo.dd(p.lat, p.lon))
                Kv("Fuente", "${p.source} ±${p.accM.toInt()} m · ${Fmt.ago(p.t, now)}")
                if (!alt.altM.isNaN()) Kv("Altitud", "${alt.altM.toInt()} m (${alt.source})")
                Kv("Satélites", "${gnss.used} usados / ${gnss.visible} visibles")
                val sun = Astro.sunTimes(p.lat, p.lon, now)
                if (sun != null) Kv("Sol", "☀ ${Fmt.time(sun.first)} → 🌙 ${Fmt.time(sun.second)}")
                val mo = Astro.moon(now)
                Kv("Luna", "${mo.emoji} ${mo.name} (${(mo.illumination * 100).toInt()}%)")
                if (!s.startLat.isNaN()) Kv("Desde el inicio", Geo.fmtDist(Geo.distanceM(p.lat, p.lon, s.startLat, s.startLon)))
            } else {
                Text("Sin posición todavía. Sal al exterior o concede permisos de ubicación en Ajustes.", style = MaterialTheme.typography.bodySmall)
            }
            Small("Marcar aquí el punto de inicio") {
                pos?.let { p -> vm.update { it.copy(startLat = p.lat, startLon = p.lon) } }
            }
        }

        Panel("Energía") {
            val (h, reliable) = PowerMonitor.estimateHours(batt.pct, samples, s.mode)
            Kv("Batería", "${batt.pct}%" + if (batt.charging) " ⚡ cargando" else "")
            Kv("Autonomía estimada", Fmt.hours(h) + if (reliable) "" else " (estimación inicial)")
            Small("Ver detalles de energía") { nav.go(Dest.ENERGY) }
        }

        Panel("Suministros") {
            val rep = Supplies.compute(inv, s, now)
            Kv("Agua", Fmt.days(rep.waterDays) + "  (${s.people} pers.)")
            Kv("Comida", Fmt.days(rep.foodDays))
            if (rep.expired.isNotEmpty()) Kv("Caducados", "${rep.expired.size}", Color(0xFFFF5252))
            Small("Abrir recursos") { nav.go(Dest.RESOURCES) }
        }

        Panel("Comunicaciones") {
            status.forEach { (k, v) -> Kv(k, v) }
            if (status.isEmpty()) Hint("Servicio de vigilancia detenido. Actívalo abajo para malla y señal fantasma.")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Vigilancia en segundo plano")
                Switch(checked = svcOn, onCheckedChange = { on ->
                    svcOn = on
                    if (on) Day0Service.start(ctx) else Day0Service.stop(ctx)
                    vm.update { it.copy(autoStartService = on) }
                })
            }
            Small("Abrir comunicaciones") { nav.go(Dest.COMMS) }
        }
    }
}
