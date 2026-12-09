package com.day0.survival.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.ai.Hf
import com.day0.survival.ai.HfFile
import com.day0.survival.ai.HfRepo
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.launch
import java.util.Locale

private fun mb(bytes: Long): String =
    if (bytes <= 0) "?" else if (bytes > 1_073_741_824L) String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0) else String.format(Locale.US, "%.0f MB", bytes / 1_048_576.0)

/** Catálogo + búsqueda en Hugging Face + descarga con reanudación. */
@Composable
fun ModelDownloader(vm: MainViewModel, onChanged: () -> Unit) {
    val app = vm.app
    val s by vm.settings.collectAsStateWithLifecycle()
    val dl by app.models.dl.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var token by remember(s.hfToken) { mutableStateOf(s.hfToken) }
    var query by remember { mutableStateOf("") }
    var onlyGguf by remember { mutableStateOf("GGUF") }
    var repos by remember { mutableStateOf<List<HfRepo>>(emptyList()) }
    var repoFiles by remember { mutableStateOf<List<HfFile>>(emptyList()) }
    var openRepo by remember { mutableStateOf("") }
    var repoInput by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(dl.running, dl.msg) { if (!dl.running) onChanged() }

    Panel("Descarga en curso", if (dl.running) Color(0xFFFFB300) else null) {
        if (dl.running) {
            Text(dl.name, fontSize = 14.sp)
            if (dl.total > 0) LinearProgressIndicator(progress = { (dl.done.toFloat() / dl.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Hint("${mb(dl.done)} de ${mb(dl.total)}")
            Small("Pausar") { app.models.cancelDownload() }
        } else Hint(if (dl.msg.isNotEmpty()) dl.msg else "Ninguna. Elige un modelo del catálogo o busca en Hugging Face.")
    }

    Panel("Catálogo recomendado (GGUF · llama.cpp)") {
        Hint("Cuantizados Q4_K_M, repositorios públicos de Hugging Face. Con wifi y batería cargada. Un 3B va bien en móviles de 12 GB de RAM.")
        for (m in Hf.catalog) {
            Small((if (m.file.isEmpty()) "📂 " else "⬇ ") + "${m.label} · ~${m.approxMb} MB", Modifier.fillMaxWidth()) {
                if (m.file.isEmpty()) {
                    openRepo = m.repo; repoInput = m.repo; msg = "Cargando archivos…"
                    scope.launch {
                        val f = Hf.files(m.repo, s.hfToken)
                        repoFiles = f.getOrDefault(emptyList())
                        msg = f.exceptionOrNull()?.message ?: if (repoFiles.isEmpty()) "Sin archivos compatibles en ${m.repo}" else "Elige un archivo en «Buscar en Hugging Face» (más abajo)."
                    }
                } else app.models.startDownload(app.appScope, Hf.resolveUrl(m.repo, m.file), m.file, s.hfToken)
            }
            Hint(m.note)
        }
    }

    Panel("Buscar en Hugging Face") {
        Field(query, { query = it }, "Buscar (qwen, llama, gemma, phi, mistral…)")
        Chips(listOf("GGUF", "Todos"), onlyGguf) { onlyGguf = it }
        Small(if (busy) "Buscando…" else "Buscar") {
            if (query.isNotBlank() && !busy) {
                busy = true; msg = ""
                scope.launch {
                    val r = Hf.search(query, onlyGguf == "GGUF", s.hfToken)
                    repos = r.getOrDefault(emptyList())
                    msg = r.exceptionOrNull()?.message ?: if (repos.isEmpty()) "Sin resultados" else ""
                    busy = false
                }
            }
        }
        repos.forEach { r ->
            Small("${r.id}  ·  ⬇${r.downloads}", Modifier.fillMaxWidth()) {
                openRepo = r.id; repoInput = r.id
                scope.launch {
                    val f = Hf.files(r.id, s.hfToken)
                    repoFiles = f.getOrDefault(emptyList())
                    msg = f.exceptionOrNull()?.message ?: if (repoFiles.isEmpty()) "Sin archivos .gguf/.task en este repositorio" else ""
                }
            }
        }
        Field(repoInput, { repoInput = it }, "…o escribe un repositorio (usuario/nombre)")
        Small("Listar archivos del repositorio") {
            if (repoInput.contains("/")) {
                openRepo = repoInput.trim()
                scope.launch {
                    val f = Hf.files(openRepo, s.hfToken)
                    repoFiles = f.getOrDefault(emptyList())
                    msg = f.exceptionOrNull()?.message ?: if (repoFiles.isEmpty()) "Sin archivos compatibles" else ""
                }
            }
        }
        if (repoFiles.isNotEmpty()) {
            Text("Archivos de $openRepo", fontSize = 13.sp)
            Hint("Elige uno: Q4_K_M es el mejor equilibrio; Q8 es más grande y lento.")
            repoFiles.forEach { f ->
                Small("⬇ ${f.name} · ${mb(f.size)}", Modifier.fillMaxWidth()) {
                    app.models.startDownload(app.appScope, Hf.resolveUrl(openRepo, f.name), f.name.substringAfterLast('/'), s.hfToken)
                }
            }
        }
        if (msg.isNotEmpty()) Hint(msg)
    }

    Panel("Token de Hugging Face (opcional)") {
        Hint("Solo para modelos restringidos (p. ej. Gemma/Llama oficiales): crea un token de lectura en huggingface.co/settings/tokens y acepta la licencia del modelo. Se guarda en el dispositivo y solo se envía a huggingface.co.")
        Field(token, { token = it }, "Token (hf_…)")
        Small("Guardar token") { vm.update { it.copy(hfToken = token.trim()) } }
    }
}
