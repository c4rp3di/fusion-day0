package com.day0.survival.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.Day0App
import com.day0.survival.data.Hazards
import com.day0.survival.data.Kb
import com.day0.survival.data.SpeciesCard
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

val catalogGroups = listOf("Plantas", "Setas", "Reptiles", "Insectos", "Arácnidos")

/** Grupo de catálogo al que pertenece un modelo instalado (por su nombre de archivo). */
fun groupOfModel(file: String): String {
    val f = file.lowercase()
    return when {
        "plants" in f || "planta" in f -> "Plantas"
        "hongo" in f || "fungi" in f || "seta" in f -> "Setas"
        "reptil" in f || "herps" in f -> "Reptiles"
        "insect" in f -> "Insectos"
        "arac" in f || "arach" in f -> "Arácnidos"
        else -> "Plantas"
    }
}

/** Nombre científico a partir de una etiqueta ("Urtica dioica (Ortiga)" → "Urtica dioica"). */
fun sciFromLabel(label: String): String = label.substringBefore(" (").trim()

private fun speciesNames(app: Day0App, group: String): List<String> {
    val files: List<Pair<String, String?>> = when (group) {
        "Plantas" -> listOf("iris_plants.txt" to "iris_plants.json", "aiy_plants.txt" to null)
        "Setas" -> listOf("hongos.txt" to null)
        "Reptiles" -> listOf("reptiles.txt" to null)
        "Insectos" -> listOf("insectos.txt" to null)
        else -> listOf("aracnidos.txt" to null)
    }
    val out = LinkedHashSet<String>()
    for ((lab, js) in files) {
        val lf = app.models.file(lab)
        if (!lf.exists()) continue
        val names: Map<String, String> = try {
            val jf = js?.let { app.models.file(it) }
            val o = if (jf != null && jf.exists()) JSONObject(jf.readText()).optJSONObject("species") else null
            if (o == null) emptyMap() else o.keys().asSequence().associateWith { k -> o.optString(k) }
        } catch (_: Exception) { emptyMap() }
        lf.readLines().forEach { line ->
            val t = line.trim().trim('"')
            val m = Regex("^\\d+\\s*,\\s*(.+)$").find(t)
            val base = (m?.groupValues?.get(1) ?: t).trim('"')
            val sci = sciFromLabel(names[base] ?: base)
            if (sci.length > 3 && sci.contains(' ') && !sci.equals("background", true)) out.add(sci)
        }
    }
    return out.toList()
}

private fun openUrl(ctx: android.content.Context, url: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
}

// ======================================================================= Catálogos
@Composable
fun CatalogScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val scope = rememberCoroutineScope()
    val build by app.catalogBuilder.state.collectAsStateWithLifecycle()
    val dukeMsg by app.duke.progress.collectAsStateWithLifecycle()
    val dukeBusy by app.duke.running.collectAsStateWithLifecycle()
    var group by remember { mutableStateOf("Plantas") }
    var q by remember { mutableStateOf("") }
    var tick by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }

    LaunchedEffect(build.done, build.running) { tick++ }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            msg = try {
                val txt = withContext(Dispatchers.IO) { app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "" }
                val arr = JSONArray(txt)
                var n = 0
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (o.optString("sci").isBlank()) continue
                    app.catalog.put(SpeciesCard.fromJson(o).copy(custom = true, full = true, source = o.optString("source", "Paquete propio"),
                        group = o.optString("group", "Plantas"), fetchedAt = System.currentTimeMillis()))
                    n++
                }
                tick++
                "Importadas $n fichas."
            } catch (e: Exception) { "Error: ${e.message}" }
        }
    }

    val names = remember(group, tick) { if (group == "Todos") emptyList() else speciesNames(app, group) }
    val rows = remember(group, q, tick) { app.catalog.search(q, group).take(150) }

    Page("Catálogos de especies", { nav.back() }) {
        Chips(listOf("Todos") + catalogGroups, group) { group = it }
        Field(q, { q = it }, "Buscar por nombre científico o común")

        rows.forEach { r ->
            Column(Modifier.fillMaxWidth().clickable { nav.go(Dest.SPECIES, r.sci + "|" + r.group) }.padding(vertical = 5.dp)) {
                Text((if (r.common.isNotBlank()) r.common.replaceFirstChar { it.uppercase() } + " · " else "") + r.sci, fontSize = 15.sp,
                    fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                Hint(r.group + (if (r.family.isNotBlank()) " · " + r.family else "") + if (!r.hasText) " · sin texto aún" else "")
                Hazards.check(r.sci)?.let { Text("⚠ peligro", fontSize = 11.sp, color = Color(0xFFFF5252)) }
            }
        }
        if (rows.isEmpty()) Hint("Sin fichas todavía. Descarga el catálogo de un grupo abajo (necesitas antes su modelo en Visión IA).")
        Hint("${app.catalog.rows().size} fichas guardadas en total.")

        if (group != "Todos") Panel("Descargar catálogo: $group") {
            Hint("La lista de especies sale del modelo de visión instalado. Los textos vienen de Wikipedia (CC BY-SA) y se guardan para uso sin conexión.")
            if (names.isEmpty()) Text("Instala primero el modelo de $group en Visión IA → ⚙ Modelos.", fontSize = 13.sp, color = Color(0xFFFFB300))
            else {
                Kv("Especies del modelo", names.size.toString())
                Kv("Fichas guardadas", app.catalog.count(group).toString())
                if (build.running && build.group == group) {
                    if (build.total > 0) LinearProgressIndicator(progress = { build.done.toFloat() / build.total }, modifier = Modifier.fillMaxWidth())
                    Text("${build.done} / ${build.total} · ${build.msg}", fontSize = 12.sp)
                    Small("Pausar") { app.catalogBuilder.cancel() }
                } else {
                    Big("⬇ Descargar fichas ($group)") { app.catalogBuilder.start(group, names) }
                    if (build.msg.isNotEmpty() && build.group == group) Hint(build.msg)
                }
                Small("Borrar fichas de $group") { confirmClear = true }
            }
        }

        Panel("Usos etnobotánicos (Dr. Duke, USDA, dominio público)") {
            Text(if (app.duke.available) "✅ Base instalada. Las fichas muestran usos documentados cuando la especie está en ella." else "Descarga una vez la base de usos tradicionales (comestible, medicinal, otros) de miles de plantas.", fontSize = 13.sp)
            if (!dukeBusy) Small(if (app.duke.available) "Volver a importar" else "⬇ Descargar y preparar (unos MB)") { scope.launch { app.duke.import(scope); tick++ } }
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            if (dukeMsg.isNotEmpty()) Hint(dukeMsg)
            Hint("Son usos históricos documentados: no equivalen a una recomendación ni garantizan seguridad. No para automedicación.")
        }

        Panel("Importar paquete propio (JSON)") {
            Hint("Lista de objetos con sci, group, commonEs, summary y sections [{h,t}]. Sirve para catálogos locales (p. ej. plantas comestibles de tu zona).")
            Small("Importar archivo .json") { picker.launch(arrayOf("application/json", "text/plain", "*/*")) }
            if (msg.isNotEmpty()) Hint(msg)
        }
        Gap(12)
    }
    if (confirmClear) Confirm("Borrar fichas", "Se borrarán las fichas de $group guardadas en el móvil.", {
        confirmClear = false; app.catalog.clear(group); tick++
    }, { confirmClear = false })
}

// ======================================================================= Ficha
@Composable
fun SpeciesScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sci = remember(nav.arg) { nav.arg.substringBefore('|') }
    val group = remember(nav.arg) { nav.arg.substringAfter('|', "Plantas") }
    var card by remember(sci) { mutableStateOf(app.catalog.get(sci) ?: SpeciesCard(sci, group)) }
    var loading by remember(sci) { mutableStateOf(false) }
    var note by remember(sci) { mutableStateOf("") }
    val uses = remember(sci, card.fetchedAt) { app.duke.uses(sci) }
    val hazard = remember(sci) { Hazards.check(sci) }

    fun refresh() {
        if (loading) return
        loading = true; note = ""
        scope.launch {
            val before = card
            val c = app.catalogBuilder.enrich(card)
            card = c
            note = if (c.summary.isBlank() && before.summary.isBlank()) "No he encontrado artículo (¿sin conexión?). Conéctate un momento y pulsa «Actualizar»." else ""
            loading = false
        }
    }
    LaunchedEffect(sci) { if (!card.full && !card.custom) refresh() }

    val bmp = remember(card.imageFile) {
        if (card.imageFile.isNotBlank() && File(card.imageFile).exists()) BitmapFactory.decodeFile(card.imageFile)?.asImageBitmap() else null
    }

    Page(card.displayName(), { nav.back() }) {
        if (bmp != null) Image(bitmap = bmp, contentDescription = card.sci, modifier = Modifier.fillMaxWidth().height(220.dp), contentScale = ContentScale.Crop)
        Text(card.sci, fontSize = 17.sp, fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.primary)
        Hint(listOf(card.group, card.family, if (card.commonEn.isNotBlank()) "EN: " + card.commonEn else "").filter { it.isNotBlank() }.joinToString(" · "))
        if (loading) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()); Hint("Descargando la ficha…") }
        if (note.isNotEmpty()) Hint(note)

        if (hazard != null) Panel("PELIGRO", Color(0xFFFF1744)) {
            Text(hazard.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFF5252))
        }
        Panel("Antes de usarla", Color(0xFFFFB300)) {
            Text("Esta ficha NO confirma que la planta o seta sea segura ni que la identificación sea correcta. Un error puede ser mortal. Confirma con rasgos propios y una persona experta.", fontSize = 13.sp)
        }

        if (card.summary.isNotBlank()) Panel("Resumen") {
            Text(card.summary, fontSize = 14.sp, lineHeight = 21.sp)
            if (card.lang == "en") Hint("Texto en inglés (no hay artículo en español).")
        }
        card.sections.forEach { (h, t) -> Panel(h) { Text(t, fontSize = 14.sp, lineHeight = 21.sp) } }

        if (group == "Plantas" || card.group == "Plantas" || uses.isNotEmpty()) Panel("Usos documentados (Dr. Duke · USDA)") {
            if (uses.isNotEmpty()) uses.take(25).forEach { Text("• $it", fontSize = 13.sp) }
            else Hint(if (app.duke.available) "Sin datos de usos para esta especie en la base de Duke." else "Descarga la base de usos en Catálogos para ver aquí usos tradicionales.")
            Hint("Usos históricos documentados. No son recomendación ni prueba de seguridad; no para automedicación.")
        }

        val related = remember(sci, card.commonEs) {
            val ids = LinkedHashSet<String>()
            hazard?.guides?.let { ids.addAll(it) }
            Kb.search(sci + " " + card.commonEs, 3).forEach { ids.add(it.doc.id) }
            if (card.group == "Plantas" || group == "Plantas") { ids.add("pl_vision"); ids.add("pl_comestibles") }
            ids.mapNotNull { Kb.byId(it) }.take(5)
        }
        if (related.isNotEmpty()) Panel("Guías relacionadas") {
            related.forEach { d ->
                Text("📖 " + d.title, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth().clickable { nav.go(Dest.GUIDE, d.id) }.padding(vertical = 6.dp))
            }
        }

        Panel("Acciones") {
            RowSpace {
                Small("📓 Guardar hallazgo") {
                    vm.addJournal("Hallazgo: ${card.displayName()} (${card.sci}) · ${card.group}. Identificación por IA, SIN confirmar.", "evento")
                    note = "Guardado en la bitácora con tu posición."
                }
                Small("↻ Actualizar") { refresh() }
            }
            if (card.wikiUrl.isNotBlank()) Small("🔗 Abrir en Wikipedia", Modifier.fillMaxWidth()) { openUrl(ctx, card.wikiUrl) }
            Small("Compartir", Modifier.fillMaxWidth()) {
                shareText(ctx, card.sci, card.displayName() + " (" + card.sci + ")\n\n" + card.summary.take(600) + "\n\nFuente: " + card.source + " " + card.wikiUrl)
            }
        }
        Hint("Fuentes: ${card.source}${if (card.thumbUrl.isNotBlank()) ". Imagen: Wikimedia Commons (licencia en la página del artículo)" else ""}. Nombres comunes: GBIF. Usos: Dr. Duke (USDA, CC0).")
        Gap(16)
    }
}
