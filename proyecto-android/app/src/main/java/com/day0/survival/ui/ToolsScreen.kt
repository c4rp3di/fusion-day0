package com.day0.survival.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.data.Presets
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun ToolsScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    var tab by remember { mutableStateOf("Agua") }
    var liters by remember { mutableStateOf("10") }
    var cloudy by remember { mutableStateOf(false) }
    var altitude by remember { mutableStateOf("0") }
    var weight by remember { mutableStateOf("70") }
    var panelW by remember { mutableStateOf("20") }
    var sunH by remember { mutableStateOf("4") }
    var dailyWh by remember { mutableStateOf("30") }
    var autonomyDays by remember { mutableStateOf("3") }
    var mah by remember { mutableStateOf("20000") }
    var text by remember { mutableStateOf("SOS") }
    var playing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsStateWithLifecycle()

    Page("Calculadoras y referencias", { nav.back() }) {
        Chips(listOf("Agua", "Energía", "Morse", "Radio", "Señales"), tab) { tab = it }

        if (tab == "Agua") {
            Panel("Potabilizar") {
                Field(liters, { liters = it }, "Litros a tratar", number = true)
                Field(altitude, { altitude = it }, "Altitud (m)", number = true)
                RowSpace { Text("Agua turbia / muy fría", androidx.compose.ui.Modifier.weight(1f)); androidx.compose.material3.Switch(cloudy, { cloudy = it }) }
                val l = liters.toDoubleOrNull() ?: 0.0
                val alt = altitude.toDoubleOrNull() ?: 0.0
                val drops = l * (if (cloudy) 4 else 2)
                Kv("Lejía sin aditivos (5-6 %)", String.format(Locale.US, "%.0f gotas (≈ %.1f mL)", drops, drops * 0.05))
                Text("Mezcla, espera 30 min (60 si está fría/turbia). Debe oler ligeramente a cloro. Filtra antes la turbiedad con tela.", fontSize = 13.sp)
                Kv("Hervir", if (alt > 2000) "3 minutos (más de 2000 m)" else "1 minuto a ebullición")
                Kv("Pastillas", "Sigue el prospecto (cloro/dióxido de cloro: 30 min–4 h según tipo)")
                Hint("SODIS: botellas PET transparentes llenas, 6 h a pleno sol (2 días si está nublado). Solo con agua poco turbia.")
                Hint("El cloro no elimina bien los quistes de Cryptosporidium: filtra además o hierve si hay riesgo.")
            }
            Panel("Hidratación diaria") {
                Field(weight, { weight = it }, "Peso (kg)", number = true)
                val w = weight.toDoubleOrNull() ?: 0.0
                Kv("Básico (reposo, templado)", String.format(Locale.US, "%.1f L/día", w * 0.035))
                Kv("Esfuerzo o calor", String.format(Locale.US, "%.1f – %.1f L/día", w * 0.05, w * 0.07))
                Hint("Orina clara/pajiza = buena hidratación. Oscura, mareo o dolor de cabeza = bebe y descansa.")
            }
        }

        if (tab == "Energía") {
            Panel("Balance solar") {
                Field(panelW, { panelW = it }, "Panel solar (W)", number = true)
                Field(sunH, { sunH = it }, "Horas de sol útiles al día", number = true)
                Field(dailyWh, { dailyWh = it }, "Consumo diario (Wh)", number = true)
                Field(autonomyDays, { autonomyDays = it }, "Días de autonomía deseados", number = true)
                val gen = (panelW.toDoubleOrNull() ?: 0.0) * (sunH.toDoubleOrNull() ?: 0.0) * 0.7
                val use = dailyWh.toDoubleOrNull() ?: 0.0
                Kv("Generación estimada", String.format(Locale.US, "%.0f Wh/día (rend. 70 %%)", gen))
                Kv("Balance diario", String.format(Locale.US, "%+.0f Wh", gen - use), if (gen >= use) Color(0xFF4CAF50) else Color(0xFFFF5252))
                Kv("Batería necesaria", String.format(Locale.US, "%.0f Wh (%.0f%% de profundidad útil 80 %%)", use * (autonomyDays.toDoubleOrNull() ?: 0.0) / 0.8, 80.0))
            }
            Panel("Powerbank") {
                Field(mah, { mah = it }, "Capacidad (mAh)", number = true)
                val wh = (mah.toDoubleOrNull() ?: 0.0) * 3.7 / 1000.0
                Kv("Energía nominal", String.format(Locale.US, "%.0f Wh", wh))
                Kv("Recargas útiles de un móvil (≈15 Wh, rend. 70 %)", String.format(Locale.US, "%.1f", wh * 0.7 / 15.0))
            }
        }

        if (tab == "Morse") {
            Panel("Conversor Morse y alfabeto fonético") {
                Field(text, { text = it.uppercase().take(40) }, "Texto")
                val morse = text.map { c -> if (c == ' ') "/" else (Presets.morse[c] ?: "") }.filter { it.isNotEmpty() }.joinToString(" ")
                Kv("Morse", morse)
                val ph = text.filter { it != ' ' }.map { c -> Presets.phonetic.firstOrNull { it.first == c.toString() }?.second ?: c.toString() }.joinToString(" ")
                Kv("Fonético", ph)
                Small(if (playing) "Emitiendo…" else "Emitir con la linterna") {
                    if (!playing && app.signals.hasTorch) {
                        playing = true
                        scope.launch {
                            val u = 220L
                            for (ch in morse) {
                                when (ch) {
                                    '.' -> { app.signals.torch(true); delay(u); app.signals.torch(false); delay(u) }
                                    '-' -> { app.signals.torch(true); delay(u * 3); app.signals.torch(false); delay(u) }
                                    '/' -> delay(u * 4)
                                    ' ' -> delay(u * 2)
                                }
                            }
                            playing = false
                        }
                    }
                }
            }
            Panel("Tabla fonética") { Text(Presets.phonetic.joinToString("   ") { it.first + "=" + it.second }, fontSize = 13.sp) }
        }

        if (tab == "Radio") {
            Panel("Frecuencias de emergencia") { Presets.radioFrequencies.forEach { (a, b) -> Kv(a, b) } }
            Panel("Teléfonos de emergencia") { Presets.emergencyNumbers.forEach { (a, b) -> Kv(a, b) } }
            Hint("Verifica las frecuencias y la normativa de tu país. Habla claro: quién eres, dónde estás, qué ocurre, cuántos sois.")
        }

        if (tab == "Señales") {
            Panel("Señales visuales para aeronaves (suelo)") { Presets.groundSignals.forEach { (a, b) -> Kv(a, b) } }
            Hint("Hazlas grandes (≥ 3 m), con contraste y en terreno despejado. Espejo: barre el horizonte con el reflejo hacia la aeronave.")
        }
        Gap(12)
    }
}
