package com.day0.survival.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.ai.LiveContext
import com.day0.survival.core.Astro
import com.day0.survival.core.ChatTemplate
import com.day0.survival.core.Fmt
import com.day0.survival.core.Geo
import com.day0.survival.data.Supplies
import com.day0.survival.data.WeatherService
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.launch

@Composable
fun AiScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val ai = app.ai
    val s by vm.settings.collectAsStateWithLifecycle()
    val msgs by ai.messages.collectAsStateWithLifecycle()
    val busy by ai.busy.collectAsStateWithLifecycle()
    val label by ai.engineLabel.collectAsStateWithLifecycle()
    val err by ai.lastError.collectAsStateWithLifecycle()
    val pos by app.navigator.pos.collectAsStateWithLifecycle()
    val batt by app.power.battery.collectAsStateWithLifecycle()
    val alerts by app.alertEngine.alerts.collectAsStateWithLifecycle()
    val inv by vm.inventory.collectAsStateWithLifecycle()
    val wx by vm.weather.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(app.models.list()) }
    var showModels by remember { mutableStateOf(false) }
    var url by remember { mutableStateOf("") }
    var progress by remember { mutableFloatStateOf(-1f) }
    var info by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            info = "Importando…"
            scope.launch {
                val r = app.models.importFrom(uri) { done, total -> progress = if (total > 0) done.toFloat() / total else 0.5f }
                progress = -1f
                info = r.fold({ "Importado: $it" }, { "Error: ${it.message}" })
                models = app.models.list()
            }
        }
    }

    fun live(): LiveContext {
        val now = System.currentTimeMillis()
        val sun = if (pos != null) Astro.sunTimes(pos!!.lat, pos!!.lon, now) else null
        val sum = wx.firstOrNull { it.source == "API" }?.raw?.takeIf { it.isNotEmpty() }?.let { WeatherService.summarize(it) }
        return LiveContext(
            s.mode,
            if (pos != null) Geo.dd(pos!!.lat, pos!!.lon) else "",
            "${batt.pct}%" + if (batt.charging) " cargando" else "",
            if (sun != null) "orto ${Fmt.time(sun.first)} ocaso ${Fmt.time(sun.second)}" else "",
            Supplies.compute(inv, s).summary(),
            alerts.take(3).joinToString("; ") { it.title },
            sum?.text ?: ""
        )
    }

    fun send(q: String) {
        if (q.isBlank()) return
        input = ""
        scope.launch {
            ai.ask(q, live(), s.chatTemplate, s.llmMaxTokens, batt.pct in 0..9 && !batt.charging)
        }
    }

    Page("IA local", null) {
        Panel("Motor") {
            Text(label, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            if (ai.loadedModel.isEmpty()) Hint("Sin modelo cargado: respondo con búsqueda inteligente en las guías offline. Carga un modelo (GGUF o MediaPipe .task/.bin) para respuestas redactadas.")
            if (err.isNotEmpty()) Text("⚠ $err", color = Color(0xFFFF8A65), fontSize = 12.sp)
            Small(if (showModels) "Ocultar gestor de modelos" else "Gestor de modelos") { showModels = !showModels; models = app.models.list() }
        }

        if (showModels) {
            Panel("Modelos instalados") {
                if (models.isEmpty()) Hint("Ninguno. Importa un archivo o descarga por URL.")
                models.forEach { m ->
                    Column {
                        Text(m.name, fontSize = 14.sp)
                        Hint("${m.kind} · ${String.format(java.util.Locale.US, "%.0f", m.sizeBytes / 1_048_576.0)} MB" + if (m.name == s.activeModel) " · activo" else "")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (m.kind == "GGUF" || m.kind == "MEDIAPIPE") Small(if (loading) "…" else "Cargar") {
                                loading = true; info = "Cargando ${m.name}…"
                                scope.launch {
                                    val r = ai.loadModel(m.name, s.llamaCtx)
                                    loading = false
                                    info = if (r.isSuccess) "Modelo cargado" else "Error: ${r.exceptionOrNull()?.message}"
                                    if (r.isSuccess) vm.update { it.copy(activeModel = m.name) }
                                }
                            }
                            Small("Eliminar") { app.models.delete(m.name); models = app.models.list(); if (m.name == s.activeModel) ai.unload() }
                        }
                    }
                }
                Hint("Espacio libre: ${String.format(java.util.Locale.US, "%.1f", app.models.freeBytes() / 1_073_741_824.0)} GB")
                if (ai.llamaAvailable) Hint("llama.cpp disponible (GGUF).") else Hint("llama.cpp no compilado: los .gguf requieren day0.llama=true. Los .task/.bin de MediaPipe funcionan siempre.")
            }
            Panel("Añadir modelo") {
                Small("Importar desde el almacenamiento") { picker.launch(arrayOf("*/*")) }
                Field(url, { url = it }, "…o descargar desde URL https")
                Small("Descargar") {
                    if (url.startsWith("http")) {
                        info = "Descargando…"
                        scope.launch {
                            val r = app.models.download(url, null) { d, t -> progress = if (t > 0) d.toFloat() / t else 0.5f }
                            progress = -1f
                            info = r.fold({ "Descargado: $it" }, { "Error: ${it.message}" })
                            models = app.models.list()
                        }
                    }
                }
                if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                if (info.isNotEmpty()) Hint(info)
                Hint("Sugerencias: Gemma 2B/3 cuantizado (.task) para MediaPipe; Qwen2.5 1.5B / Llama 3.2 1-3B Q4_K_M (.gguf). Hazlo con wifi y con la batería cargada.")
            }
            Panel("Parámetros") {
                Text("Plantilla de chat", fontSize = 13.sp)
                Chips(ChatTemplate.values().map { it.label }, s.chatTemplate.label) { sel ->
                    vm.update { it.copy(chatTemplate = ChatTemplate.values().first { t -> t.label == sel }) }
                }
                Text("Máx. tokens (entrada + salida)", fontSize = 13.sp)
                Chips(listOf("512", "1024", "2048"), s.llmMaxTokens.toString()) { v -> vm.update { it.copy(llmMaxTokens = v.toInt()) } }
                Text("Contexto llama.cpp", fontSize = 13.sp)
                Chips(listOf("1024", "2048", "4096"), s.llamaCtx.toString()) { v -> vm.update { it.copy(llamaCtx = v.toInt()) } }
                if (ai.loadedModel.isNotEmpty()) Small("Descargar modelo de memoria") { ai.unload() }
            }
        }

        Panel("Conversación") {
            if (msgs.isEmpty()) {
                Hint("Pregunta algo: «cómo hago un torniquete», «cuánta agua necesito», «qué hago si anochece y estoy perdido»…")
                Chips(listOf("Herida sangrando", "Purificar agua", "Hipotermia", "Perdido en el monte", "Encender fuego"), "") { send(it) }
            }
            msgs.forEach { m ->
                Column(
                    Modifier.fillMaxWidth().background(
                        if (m.fromUser) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background, RoundedCornerShape(10.dp)
                    ).padding(10.dp)
                ) {
                    Text(if (m.fromUser) "Tú" else "Day0 · ${m.engine}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    Text(m.text, fontSize = 14.sp)
                    if (!m.fromUser) Small("🔊 Leer") { app.speaker.speak(m.text) }
                }
            }
            if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.padding(4.dp), strokeWidth = 2.dp)
                Text("Pensando… (en móvil puede tardar)", fontSize = 13.sp)
            }
            Field(input, { input = it }, "Escribe tu pregunta", singleLine = false)
            RowSpace {
                Big("Enviar", modifier = Modifier.weight(1f)) { send(input) }
                Small("Limpiar") { ai.clear() }
            }
            Hint("La IA puede equivocarse. En emergencias médicas llama a los servicios de emergencia si puedes.")
        }
        Gap(12)
    }
}
