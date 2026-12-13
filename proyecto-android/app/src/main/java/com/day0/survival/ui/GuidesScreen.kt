package com.day0.survival.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Perms
import com.day0.survival.data.Kb
import com.day0.survival.data.KbDoc
import com.day0.survival.vm.MainViewModel
import com.day0.survival.voice.VoiceCommands

@Composable
private fun DocRow(d: KbDoc, nav: NavState, preview: String? = null) {
    Column(Modifier.fillMaxWidth().clickable { nav.go(Dest.GUIDE, d.id) }.padding(vertical = 6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (d.urgent) Badge2("URGENTE", Color(0xFFFF5252))
            Text(d.title, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        Hint(d.category + if (d.steps.isNotEmpty()) " · ${d.steps.size} pasos" else "")
        if (preview != null) Text(preview.take(160) + "…", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun GuidesScreen(vm: MainViewModel, nav: NavState) {
    var q by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Todas") }
    val cats = remember { listOf("Todas") + Kb.categories }
    Page("Guías offline", null) {
        Small("🗄️ Biblioteca de manuales en PDF (oficios, supervivencia, salud)", Modifier.fillMaxWidth()) { nav.go(Dest.LIBRARY) }
        Field(q, { q = it }, "Buscar (agua, fractura, fuego, radio…)")
        if (q.isBlank()) {
            Chips(cats, cat) { cat = it }
            val list = (if (cat == "Todas") Kb.docs else Kb.byCategory(cat)).sortedWith(compareByDescending<KbDoc> { it.urgent }.thenBy { it.title })
            Panel("${list.size} guías") { list.forEach { DocRow(it, nav) } }
            if (Kb.docs.isEmpty()) Hint("No se pudieron cargar las guías (assets/guias).")
        } else {
            val hits = Kb.search(q, 15)
            if (hits.isEmpty()) Hint("Sin resultados.")
            hits.forEach { h -> Panel { DocRow(h.doc, nav, h.passage) } }
        }
    }
}

@Composable
fun GuideReaderScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val ctx = LocalContext.current
    val doc = remember(nav.arg) { Kb.byId(nav.arg) }
    val s by vm.settings.collectAsStateWithLifecycle()
    var guided by remember { mutableStateOf(false) }
    var step by remember { mutableIntStateOf(0) }
    var mic by remember { mutableStateOf(false) }
    val running by app.metronome.running.collectAsStateWithLifecycle()
    val count by app.metronome.count.collectAsStateWithLifecycle()

    if (doc == null) { Page("Guía", { nav.back() }) { Text("Guía no encontrada.") }; return }
    val steps = doc.steps

    fun speakStep() { if (s.ttsEnabled && steps.isNotEmpty()) app.speaker.speak("Paso ${step + 1}. ${steps[step]}") }

    val voice = remember {
        VoiceCommands(ctx) { t ->
            when (VoiceCommands.interpret(t)) {
                "next" -> { if (step < steps.size - 1) step++; speakStep() }
                "prev" -> { if (step > 0) step--; speakStep() }
                "repeat" -> speakStep()
                "stop" -> app.speaker.stop()
                "start" -> { step = 0; speakStep() }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { voice.stop(); app.speaker.stop(); app.metronome.stop() } }
    LaunchedEffect(mic) { if (mic) voice.start() else voice.stop() }

    Page(doc.title, { nav.back() }) {
        if (doc.urgent) Badge2("URGENTE · si hay riesgo vital llama a emergencias", Color(0xFFFF5252))
        Hint(doc.category + if (doc.tags.isNotEmpty()) " · " + doc.tags.joinToString(", ") else "")

        if (steps.isNotEmpty()) {
            RowSpace {
                Text("Modo guiado por voz", Modifier.weight(1f))
                Switch(guided, { guided = it; if (it) { step = 0; speakStep() } else app.speaker.stop() })
            }
        }
        val isCpr = doc.tags.any { it.contains("rcp") } || doc.id.contains("rcp")
        if (isCpr) Panel("Ritmo de compresiones (100-120/min)", Color(0xFFFF5252)) {
            Text(if (running) "Compresión nº $count" else "Metrónomo detenido", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Big(if (running) "Parar metrónomo" else "Iniciar metrónomo 110/min", if (running) Color(0xFF9AA5B1) else Color(0xFFFF5252)) {
                if (running) app.metronome.stop() else app.metronome.start()
            }
            Small("📞 Llamar al 112") { try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }
        }

        if (guided && steps.isNotEmpty()) {
            Panel("Paso ${step + 1} de ${steps.size}", MaterialTheme.colorScheme.primary) {
                Text(steps[step], fontSize = 22.sp, fontWeight = FontWeight.Bold)
                RowSpace {
                    Small("‹ Anterior", Modifier.weight(1f)) { if (step > 0) step--; speakStep() }
                    Small("🔊", Modifier.weight(0.5f)) { speakStep() }
                    Small("Siguiente ›", Modifier.weight(1f)) { if (step < steps.size - 1) step++; speakStep() }
                }
                RowSpace {
                    Text(if (voice.available) "Comandos de voz (siguiente / anterior / repite / para)" else "Reconocimiento de voz no disponible en este dispositivo", Modifier.weight(1f), fontSize = 12.sp)
                    if (voice.available) Switch(mic, { on ->
                        if (on && !Perms.mic(ctx)) { mic = false } else { mic = on }
                    })
                }
                if (!Perms.mic(ctx)) Hint("Concede el micrófono en Ajustes para usar la voz.")
            }
        }

        doc.sections.forEach { sec ->
            Panel(if (sec.heading.isNotBlank()) sec.heading else null) {
                Text(sec.text.trim(), fontSize = 15.sp, lineHeight = 22.sp)
            }
        }
        RowSpace {
            Small("🔊 Leer todo") { app.speaker.speak(doc.title + ". " + doc.body.replace("\n", " ")) }
            Small("Parar voz") { app.speaker.stop() }
        }
        Gap(16)
    }
}

@Composable
fun FirstAidScreen(vm: MainViewModel, nav: NavState) {
    val ctx = LocalContext.current
    val docs = remember { (Kb.byCategory("Primeros auxilios") + Kb.byCategory("Medicina sin hospital")).sortedWith(compareByDescending<KbDoc> { it.urgent }.thenBy { it.title }) }
    var q by remember { mutableStateOf("") }
    Page("Primeros auxilios", { nav.back() }) {
        Panel("En una emergencia", Color(0xFFFF5252)) {
            Text("1) Seguridad: ¿es seguro acercarse?  2) ¿Responde?  3) Pide ayuda / llama a emergencias.  4) Actúa: hemorragia, respiración, circulación.", fontSize = 14.sp)
            RowSpace {
                Big("📞 112", Color(0xFFFF5252), Modifier.weight(1f)) { try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }
                Big("🆘 SOS", Color(0xFFD32F2F), Modifier.weight(1f)) { nav.go(Dest.SOS) }
            }
        }
        Field(q, { q = it }, "Buscar (quemadura, picadura, ahogo…)")
        val list = if (q.isBlank()) docs else Kb.search(q, 20).map { it.doc }.filter { it.category == "Primeros auxilios" || it.category == "Medicina sin hospital" }
        Panel("Protocolos y medicina sin hospital (con voz y pasos)") { list.forEach { d ->
            Column(Modifier.fillMaxWidth().clickable { nav.go(Dest.GUIDE, d.id) }.padding(vertical = 7.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (d.urgent) Badge2("URGENTE", Color(0xFFFF5252))
                    Text(d.title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        } }
        Panel("Herramientas") {
            Small("❤️ Constantes y ficha médica", Modifier.fillMaxWidth()) { nav.go(Dest.HEALTH) }
            Small("💓 Medir pulso con la cámara", Modifier.fillMaxWidth()) { nav.go(Dest.HEART) }
        }
        Hint("Esta app no sustituye formación en primeros auxilios ni atención profesional.")
    }
}
