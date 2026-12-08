package com.day0.survival.ui

import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Fmt
import com.day0.survival.data.MedicalId
import com.day0.survival.data.VitalEntry
import com.day0.survival.vm.MainViewModel

private data class TriageNode(val q: String, val yes: String, val no: String, val note: String = "")

private val triage: Map<String, TriageNode> = mapOf(
    "walk" to TriageNode("¿Puede caminar?", "VERDE", "resp"),
    "resp" to TriageNode("¿Respira?", "rr", "airway"),
    "airway" to TriageNode("Abre la vía aérea (inclina la cabeza, eleva la barbilla). ¿Respira ahora?", "ROJO", "NEGRO", "Si no respira tras abrir la vía aérea se clasifica como fallecido/no recuperable en triaje masivo."),
    "rr" to TriageNode("¿Más de 30 respiraciones por minuto?", "ROJO", "perf"),
    "perf" to TriageNode("¿Relleno capilar > 2 s o sin pulso radial?", "ROJO", "mental", "Controla hemorragias graves de inmediato."),
    "mental" to TriageNode("¿NO obedece órdenes simples (p. ej. «apriete mi mano»)?", "ROJO", "AMARILLO")
)

@Composable
fun HealthScreen(vm: MainViewModel, nav: NavState) {
    val med by vm.medical.collectAsStateWithLifecycle()
    val vitals by vm.vitals.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf("Ficha médica") }
    val m = med ?: MedicalId()
    var name by remember(med) { mutableStateOf(m.name) }
    var birth by remember(med) { mutableStateOf(m.birth) }
    var blood by remember(med) { mutableStateOf(m.blood) }
    var allergies by remember(med) { mutableStateOf(m.allergies) }
    var cond by remember(med) { mutableStateOf(m.conditions) }
    var meds by remember(med) { mutableStateOf(m.medications) }
    var note by remember(med) { mutableStateOf(m.emergencyNote) }
    var donor by remember(med) { mutableStateOf(m.organDonor) }

    var patient by remember { mutableStateOf("") }
    var hr by remember { mutableStateOf("") }
    var temp by remember { mutableStateOf("") }
    var spo2 by remember { mutableStateOf("") }
    var resp by remember { mutableStateOf("") }
    var bp by remember { mutableStateOf("") }
    var vnote by remember { mutableStateOf("") }
    var node by remember { mutableStateOf("walk") }
    var result by remember { mutableStateOf("") }
    var history by remember { mutableStateOf(listOf<String>()) }

    Page("Salud", { nav.back() }) {
        Chips(listOf("Ficha médica", "Constantes", "Triaje START"), tab) { tab = it }

        if (tab == "Ficha médica") {
            Panel("Ficha médica de emergencia") {
                Hint("Se guarda solo en este dispositivo. Muéstrala a quien te atienda.")
                Field(name, { name = it }, "Nombre")
                Field(birth, { birth = it }, "Fecha de nacimiento")
                Field(blood, { blood = it }, "Grupo sanguíneo")
                Field(allergies, { allergies = it }, "Alergias", singleLine = false)
                Field(cond, { cond = it }, "Enfermedades / condiciones", singleLine = false)
                Field(meds, { meds = it }, "Medicación habitual (con dosis según tu médico)", singleLine = false)
                Field(note, { note = it }, "Notas de emergencia", singleLine = false)
                RowSpace { Text("Donante de órganos", Modifier.weight(1f)); Switch(donor, { donor = it }) }
                Big("Guardar ficha") { vm.saveMedical(MedicalId(1, name, birth, blood, allergies, cond, meds, note, donor)) }
            }
            if (med != null) Panel("Vista rápida para socorristas", Color(0xFFFF5252)) {
                Kv("Nombre", m.name); Kv("Sangre", m.blood); Kv("Alergias", m.allergies.ifBlank { "—" })
                Kv("Condiciones", m.conditions.ifBlank { "—" }); Kv("Medicación", m.medications.ifBlank { "—" })
            }
        }

        if (tab == "Constantes") {
            Panel("Registrar constantes") {
                Field(patient, { patient = it }, "Paciente")
                Field(hr, { hr = it.filter { c -> c.isDigit() } }, "Pulso (lpm)", number = true)
                Field(resp, { resp = it.filter { c -> c.isDigit() } }, "Respiraciones/min", number = true)
                Field(temp, { temp = it }, "Temperatura (°C)", number = true)
                Field(spo2, { spo2 = it.filter { c -> c.isDigit() } }, "SpO₂ (%) si hay pulsioxímetro", number = true)
                Field(bp, { bp = it }, "Tensión (p. ej. 120/80)")
                Field(vnote, { vnote = it }, "Observaciones (dolor, consciencia, tratamiento)", singleLine = false)
                Big("Guardar registro") {
                    vm.addVital(VitalEntry(patient = patient.ifBlank { "—" }, hr = hr.toIntOrNull() ?: 0, tempC = temp.toDoubleOrNull() ?: Double.NaN,
                        spo2 = spo2.toIntOrNull() ?: 0, resp = resp.toIntOrNull() ?: 0, bp = bp, note = vnote))
                    hr = ""; temp = ""; spo2 = ""; resp = ""; bp = ""; vnote = ""
                }
                Hint("Referencias adulto en reposo: pulso 60-100, respiración 12-20, temp 36-37,5 °C, SpO₂ ≥ 94%. Fuera de rango o empeorando → ayuda médica.")
            }
            vitals.take(40).forEach { v ->
                Panel(v.patient + " · " + Fmt.dateTime(v.ts)) {
                    val parts = ArrayList<String>()
                    if (v.hr > 0) parts.add("Pulso ${v.hr}")
                    if (v.resp > 0) parts.add("Resp ${v.resp}")
                    if (!v.tempC.isNaN()) parts.add("T ${v.tempC}°C")
                    if (v.spo2 > 0) parts.add("SpO₂ ${v.spo2}%")
                    if (v.bp.isNotBlank()) parts.add("TA ${v.bp}")
                    Text(parts.joinToString("  ·  "), fontSize = 14.sp)
                    if (v.note.isNotBlank()) Hint(v.note)
                    Small("Borrar") { vm.deleteVital(v) }
                }
            }
        }

        if (tab == "Triaje START") {
            Panel("Triaje START (varias víctimas)") {
                Hint("Clasifica en segundos para atender primero a quien más lo necesita. Protocolo simplificado.")
                if (result.isEmpty()) {
                    val n = triage[node]!!
                    Text(n.q, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    if (n.note.isNotEmpty()) Hint(n.note)
                    RowSpace {
                        Big("SÍ", Color(0xFF4CAF50), Modifier.weight(1f)) { history = history + node; if (n.yes in listOf("VERDE", "AMARILLO", "ROJO", "NEGRO")) result = n.yes else node = n.yes }
                        Big("NO", Color(0xFFFF5252), Modifier.weight(1f)) { history = history + node; if (n.no in listOf("VERDE", "AMARILLO", "ROJO", "NEGRO")) result = n.no else node = n.no }
                    }
                } else {
                    val c = when (result) { "ROJO" -> Color(0xFFFF1744); "AMARILLO" -> Color(0xFFFFEB3B); "VERDE" -> Color(0xFF4CAF50); else -> Color(0xFF9E9E9E) }
                    Text(result, fontSize = 48.sp, fontWeight = FontWeight.Black, color = c)
                    Text(when (result) {
                        "ROJO" -> "Inmediato: riesgo vital, atender primero."
                        "AMARILLO" -> "Diferido: grave pero estable, vigilar."
                        "VERDE" -> "Leve: puede esperar; puede ayudar."
                        else -> "Fallecido / sin posibilidad de recuperación en el contexto actual."
                    }, fontSize = 15.sp)
                    Big("Siguiente víctima") { node = "walk"; result = ""; history = emptyList() }
                }
            }
        }
        Gap(12)
    }
}
