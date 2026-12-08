package com.day0.survival.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Fmt
import com.day0.survival.core.Mode
import com.day0.survival.sensors.PowerMonitor
import com.day0.survival.vm.MainViewModel
import java.util.Locale

@Composable
fun EnergyScreen(vm: MainViewModel, nav: NavState) {
    val ctx = LocalContext.current
    val app = vm.app
    val s by vm.settings.collectAsStateWithLifecycle()
    val b by app.power.battery.collectAsStateWithLifecycle()
    val samples by vm.powerSamples.collectAsStateWithLifecycle()

    fun open(i: Intent) { try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }

    Page("Energía", { nav.back() }) {
        Panel("Batería") {
            Kv("Nivel", "${b.pct}%" + if (b.charging) " ⚡" else "")
            Kv("Temperatura", if (b.tempC.isNaN()) "—" else String.format(Locale.US, "%.1f °C", b.tempC), if (b.tempC > 42) Color(0xFFFF5252) else Color.Unspecified)
            Kv("Tensión", "${b.voltageMv} mV")
            Kv("Corriente", "${b.currentMa} mA")
            if (samples.size >= 2) { Spark(samples.map { it.pct.toDouble() }); Hint("Últimas 24 h") }
        }
        Panel("Autonomía por modo (con tus datos)") {
            Mode.values().forEach { m ->
                val (h, reliable) = PowerMonitor.estimateHours(b.pct, samples, m)
                Kv(m.emoji + " " + m.label, Fmt.hours(h) + if (reliable) "" else "  (estim.)", if (m == s.mode) Color(0xFFFFB300) else Color.Unspecified)
            }
            Hint("Las estimaciones «reales» se calculan con el historial de descarga de cada modo. Al principio usan valores típicos.")
        }
        Panel("Ahorro en crisis") {
            Small("Activar modo Crisis (ahorro agresivo)") { vm.update { it.copy(mode = Mode.CRISIS) } }
            Small("Activar modo Largo plazo (máxima autonomía)") { vm.update { it.copy(mode = Mode.LARGO_PLAZO) } }
            Text("• Pantalla al mínimo, tema rojo/oscuro y modo avión si no necesitas red.\n• La IA y la cámara solo bajo demanda.\n• GPS cada pocos minutos; la malla BLE funciona por ciclos de trabajo.\n• Carga solo con luz solar/powerbank; apaga datos móviles.", fontSize = 13.sp)
        }
        Panel("Que el sistema no mate a Day0") {
            Small("Excluir del ahorro de batería") {
                open(Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + ctx.packageName)))
            }
            Small("Lista de optimización de batería") { open(Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
            Small("Inicio automático (Xiaomi / HyperOS)") {
                val i = Intent().setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
                try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {
                    open(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)))
                }
            }
            Hint("En HyperOS: Ajustes → Aplicaciones → Day0 → Inicio automático ON, Ahorro de batería «Sin restricciones», y fija la app en recientes (candado).")
        }
        Gap(12)
    }
}
