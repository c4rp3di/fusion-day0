package com.day0.survival.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.data.Presets
import com.day0.survival.vm.MainViewModel
import java.util.Calendar

private val phases = listOf(
    "Primeras 72 horas" to "• Seguridad personal y del grupo; evalúa heridas.\n• Agua: localiza, filtra y potabiliza; no gastes la reserva sin necesidad.\n• Refugio y abrigo; evita la hipotermia/golpe de calor.\n• Comunicación: radio a pilas, malla Day0, vecinos.\n• Consume primero lo perecedero (nevera/congelador).\n• Información: fuentes oficiales por radio.",
    "Semana 1-2" to "• Organiza turnos de descanso, vigilancia y tareas.\n• Racionamiento de comida y agua con el plan de Autonomía.\n• Saneamiento: letrina lejos de agua, lavado de manos, basura.\n• Mapa de recursos cercanos (agua, leña, vecinos con habilidades).\n• Salud: botiquín, vigilar deshidratación, higiene dental, heridas.",
    "Mes 1-3" to "• Fuente de agua sostenible y almacenamiento seguro.\n• Huerto de ciclo corto (rábano, lechuga, espinaca, judía).\n• Conservación de alimentos: secado, salazón, fermentación.\n• Energía: solar + baterías para comunicaciones y luz.\n• Trueque y acuerdos con la comunidad.",
    "Mes 3-12" to "• Huerto de ciclo largo y semillas propias (variedades no híbridas).\n• Reserva de leña/combustible; mantenimiento de herramientas.\n• Formación cruzada: primeros auxilios, mecánica, cocina de conservas.\n• Planes de salud mental: rutinas, descanso, objetivos pequeños.\n• Seguridad del refugio y relaciones con el entorno."
)

@Composable
fun GardenScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val pos by app.navigator.pos.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val lat = pos?.lat ?: s.lastLat
    val south = !lat.isNaN() && lat < 0
    val month = Calendar.getInstance().get(Calendar.MONTH) + 1
    val northMonth = if (south) ((month + 5) % 12) + 1 else month
    var phase by remember { mutableStateOf(phases[0].first) }
    val names = arrayOf("", "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    Page("Huerto y largo plazo", { nav.back() }) {
        Panel("Hoy se puede sembrar (${names[month]}${if (south) ", hemisferio sur" else ""})") {
            val now = Presets.crops.filter { northMonth in it.sowNorth }
            if (now.isEmpty()) Text("Nada recomendado este mes en clima templado: planifica, prepara el suelo y compostaje.")
            now.forEach { c ->
                Text("🌱 ${c.name} — cosecha en ~${c.daysToHarvest} días (${c.kcalPer100g} kcal/100 g)", fontSize = 14.sp)
                Hint(c.note)
            }
            Hint("Calendario orientativo para clima templado. Ajusta según heladas y altitud locales.")
        }
        Panel("Autosuficiencia (orientativo)") {
            Text("Cubrir las calorías de una persona con huerto puede requerir ≈ 200-400 m² bien trabajados con patata, legumbres, calabaza, maíz y cereal. Las hortalizas de hoja aportan vitaminas pero pocas calorías: prioriza cultivos energéticos y almacenables.", fontSize = 14.sp)
        }
        Panel("Hoja de ruta por fases") {
            Chips(phases.map { it.first }, phase) { phase = it }
            Text(phases.first { it.first == phase }.second, fontSize = 14.sp, lineHeight = 21.sp)
        }
        Panel("Cultivos recomendados (todos)") {
            Presets.crops.forEach { c ->
                Text("${c.name} · siembra: ${c.sowNorth.joinToString(",") { m -> if (south) (((m + 5) % 12) + 1).toString() else m.toString() }} · ${c.daysToHarvest} d", fontSize = 13.sp)
            }
        }
        Hint("Más detalle en Guías → Huerto, conservación de alimentos y saneamiento.")
        Gap(12)
    }
}
