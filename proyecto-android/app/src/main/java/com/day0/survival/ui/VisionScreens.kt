package com.day0.survival.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Fmt
import com.day0.survival.data.InventoryItem
import com.day0.survival.data.VitalEntry
import com.day0.survival.vision.InputScale
import com.day0.survival.vision.PpgProcessor
import com.day0.survival.vision.Prediction
import com.day0.survival.vision.TfliteClassifier
import com.day0.survival.vm.MainViewModel
import com.day0.survival.data.Cat
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.launch
import java.util.Calendar

// ---------------------------------------------------------------- Pulso (PPG)
@Composable
fun HeartScreen(vm: MainViewModel, nav: NavState) {
    val ppg = remember { PpgProcessor() }
    var running by remember { mutableStateOf(false) }
    var finger by remember { mutableStateOf(false) }
    var secs by remember { mutableStateOf(0.0) }
    var bpm by remember { mutableStateOf(0) }
    var saved by remember { mutableStateOf(false) }
    val s by vm.settings.collectAsStateWithLifecycle()

    Page("Pulso por cámara", { nav.back() }) {
        Panel("Cómo medir") {
            Text("Cubre a la vez la cámara trasera y el flash con la yema del dedo, sin presionar fuerte. Quédate quieto 15-20 s.", fontSize = 14.sp)
            Hint("Estimación óptica (PPG). Útil para tendencias; no es un dispositivo médico.")
        }
        NeedsCamera {
            Panel {
                if (running) {
                    CameraView(Modifier.fillMaxWidth().height(110.dp), torch = true) { img ->
                        try {
                            val planes = img.planes
                            if (planes.size >= 3) {
                                var ys = 0L; var yn = 0
                                val yb = planes[0].buffer
                                var i = 0
                                while (i < yb.limit()) { ys += (yb.get(i).toInt() and 0xFF); yn++; i += 23 }
                                var vs = 0L; var vn = 0
                                val vb = planes[2].buffer
                                i = 0
                                while (i < vb.limit()) { vs += (vb.get(i).toInt() and 0xFF); vn++; i += 11 }
                                if (yn > 0 && vn > 0) {
                                    ppg.add(System.currentTimeMillis(), ys.toDouble() / yn, vs.toDouble() / vn)
                                    finger = ppg.fingerOn
                                    secs = ppg.seconds
                                    if (secs >= 8.0) { val b = ppg.compute(); if (b > 0) bpm = b }
                                }
                            }
                        } finally { img.close() }
                    }
                    Text(if (finger) "Dedo detectado ✓" else "Coloca el dedo sobre cámara y flash", color = if (finger) Color(0xFF4CAF50) else Color(0xFFFFB300))
                    LinearProgressIndicator(progress = { (secs / 15.0).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text(if (bpm > 0) "$bpm lpm" else "Midiendo…", fontSize = 40.sp, fontWeight = FontWeight.Black)
                    if (bpm > 0) Text(PpgProcessor.interpret(bpm), fontSize = 13.sp)
                    Small("Detener") { running = false }
                    if (bpm > 0) Small(if (saved) "Guardado ✓" else "Guardar en constantes") {
                        vm.addVital(VitalEntry(patient = s.nodeName, hr = bpm, note = "PPG cámara")); saved = true
                    }
                } else {
                    Big("Iniciar medición") { ppg.reset(); bpm = 0; secs = 0.0; saved = false; running = true }
                    if (bpm > 0) Text("Última: $bpm lpm", fontSize = 18.sp)
                }
            }
        }
        Gap(12)
    }
}

// ---------------------------------------------------------------- Escáner OCR / códigos
private fun findDates(text: String): List<Long> {
    val out = ArrayList<Long>()
    fun make(d: Int, m: Int, y0: Int): Long? {
        val y = if (y0 < 100) 2000 + y0 else y0
        if (m !in 1..12 || d !in 1..31 || y !in 2000..2100) return null
        return Calendar.getInstance().apply { clear(); set(y, m - 1, d) }.timeInMillis
    }
    Regex("(\\d{1,2})[/.\\-](\\d{1,2})[/.\\-](\\d{2,4})").findAll(text).forEach { r ->
        make(r.groupValues[1].toInt(), r.groupValues[2].toInt(), r.groupValues[3].toInt())?.let { out.add(it) }
    }
    Regex("(?<![\\d/.\\-])(\\d{1,2})[/.\\-](\\d{4})(?![\\d/.\\-])").findAll(text).forEach { r ->
        make(28, r.groupValues[1].toInt(), r.groupValues[2].toInt())?.let { out.add(it) }
    }
    return out.distinct()
}

@Composable
fun ScannerScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    var mode by remember { mutableStateOf("Código de barras") }
    var ocr by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var expiry by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(Cat.COMIDA) }
    var msg by remember { mutableStateOf("") }
    var frozen by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val recognizer = remember { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    val scanner = remember { BarcodeScanning.getClient() }
    var last by remember { mutableStateOf(0L) }
    DisposableEffect(Unit) { onDispose { try { recognizer.close(); scanner.close() } catch (_: Exception) { } } }

    Page("Escáner", { nav.back() }) {
        Chips(listOf("Código de barras", "Texto (OCR)"), mode) { mode = it; frozen = false }
        NeedsCamera {
            Panel {
                if (!frozen) CameraView(Modifier.fillMaxWidth().height(260.dp)) { img ->
                    val now = System.currentTimeMillis()
                    val media = img.image
                    if (media == null || now - last < 700) { img.close() } else {
                        last = now
                        val input = InputImage.fromMediaImage(media, img.imageInfo.rotationDegrees)
                        if (mode == "Código de barras") {
                            scanner.process(input)
                                .addOnSuccessListener { list ->
                                    val v = list.firstOrNull { it.rawValue != null }?.rawValue
                                    if (v != null) { code = v; frozen = true }
                                }
                                .addOnCompleteListener { img.close() }
                        } else {
                            recognizer.process(input)
                                .addOnSuccessListener { t -> if (t.text.isNotBlank()) ocr = t.text }
                                .addOnCompleteListener { img.close() }
                        }
                    }
                } else Small("Reanudar escaneo") { frozen = false; code = "" }
            }
        }

        if (mode == "Código de barras") {
            Panel("Inventario") {
                Text(if (code.isBlank()) "Apunta al código de barras." else "Código: $code", fontWeight = FontWeight.Bold)
                Field(name, { name = it }, "Nombre del producto")
                Chips(Cat.all, cat) { cat = it }
                Field(qty, { qty = it }, "Cantidad", number = true)
                Field(expiry, { expiry = it }, "Caducidad (dd/mm/aaaa)")
                Big("Añadir / sumar al inventario") {
                    scope.launch {
                        val existing = if (code.isNotBlank()) app.db.inventory().byBarcode(code) else null
                        val q = qty.toDoubleOrNull() ?: 1.0
                        if (existing != null) {
                            app.db.inventory().update(existing.copy(qty = existing.qty + q, updatedAt = System.currentTimeMillis()))
                            msg = "Sumado a «${existing.name}»"
                        } else if (name.isNotBlank()) {
                            app.db.inventory().insert(InventoryItem(name = name, category = cat, qty = q, expiry = Fmt.parseDate(expiry), barcode = code))
                            msg = "Añadido «$name»"
                        } else msg = "Escribe un nombre."
                        if (existing != null || name.isNotBlank()) { name = ""; code = ""; frozen = false }
                    }
                }
                if (msg.isNotEmpty()) Hint(msg)
            }
        } else {
            Panel("Texto reconocido") {
                if (ocr.isBlank()) Hint("Apunta a un cartel, etiqueta o documento.") else Text(ocr, fontSize = 14.sp)
                val dates = findDates(ocr)
                if (dates.isNotEmpty()) {
                    Hint("Fechas detectadas (toca para usar como caducidad):")
                    Chips(dates.map { Fmt.date(it) }, "") { expiry = it; mode = "Código de barras" }
                }
                RowSpace {
                    Small("📓 A la bitácora") { if (ocr.isNotBlank()) vm.addJournal("OCR: " + ocr.take(500), "ocr") }
                    Small("🔊 Leer") { app.speaker.speak(ocr) }
                    Small("Compartir") { shareText(app, "Texto OCR", ocr) }
                }
            }
        }
        Gap(12)
    }
}

// ---------------------------------------------------------------- Visión IA (TFLite)
private data class VisionPack(val title: String, val note: String, val sizeMb: Int, val files: List<Pair<String, String>>)

private const val HF_IRIS = "https://huggingface.co/brunopaiva15/iris/resolve/main/"
private const val GH_SPECIES = "https://github.com/mlgraham/species-classifiers/releases/download/v0.1.0/"

private val visionPacks = listOf(
    VisionPack("🌿 Plantas · Iris 9 (recomendado)", "1.569 especies, 320 px. Licencia CC BY 4.0.", 10,
        listOf(HF_IRIS + "plants.tflite" to "iris_plants.tflite", HF_IRIS + "labels.txt" to "iris_plants.txt", HF_IRIS + "model.json" to "iris_plants.json")),
    VisionPack("🌿 Plantas · Google AIY (2.101 especies)", "iNaturalist, 224 px, int8. Apache-2.0.", 4,
        listOf(GH_SPECIES + "plants_int8.tflite" to "aiy_plants.tflite", GH_SPECIES + "plants_labels.txt" to "aiy_plants.txt")),
    VisionPack("🍄 Setas y hongos (NO para decidir si se comen)", "341 especies. Solo orientativo.", 3,
        listOf(GH_SPECIES + "fungi_int8.tflite" to "hongos.tflite", GH_SPECIES + "fungi_labels.txt" to "hongos.txt")),
    VisionPack("🐍 Reptiles y anfibios", "483 especies (serpientes, lagartos, ranas…).", 3,
        listOf(GH_SPECIES + "herps_int8.tflite" to "reptiles.tflite", GH_SPECIES + "herps_labels.txt" to "reptiles.txt")),
    VisionPack("🐞 Insectos", "1.022 especies (picaduras, plagas).", 4,
        listOf(GH_SPECIES + "insects_int8.tflite" to "insectos.tflite", GH_SPECIES + "insects_labels.txt" to "insectos.txt")),
    VisionPack("🕷️ Arácnidos", "153 especies (arañas, escorpiones, garrapatas).", 3,
        listOf(GH_SPECIES + "arachnids_int8.tflite" to "aracnidos.tflite", GH_SPECIES + "arachnids_labels.txt" to "aracnidos.txt"))
)

@Composable
fun VisionScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    var models by remember { mutableStateOf(app.models.list().filter { it.kind == "TFLITE" }) }
    var chosen by remember { mutableStateOf("") }
    var classifier by remember { mutableStateOf<TfliteClassifier?>(null) }
    var preds by remember { mutableStateOf<List<Prediction>>(emptyList()) }
    var msg by remember { mutableStateOf("") }
    var scaleSel by remember { mutableStateOf(InputScale.ZERO_ONE) }
    var showMgr by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(0L) }
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsStateWithLifecycle()
    val dl by app.models.dl.collectAsStateWithLifecycle()

    androidx.compose.runtime.LaunchedEffect(dl.running, dl.msg) { models = app.models.list().filter { it.kind == "TFLITE" } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val out = ArrayList<String>()
            for (u in uris) {
                val r = app.models.importFrom(u) { _, _ -> }
                out.add(r.fold({ "✓ $it" }, { "✗ ${it.message}" }))
            }
            msg = out.joinToString("\n")
            models = app.models.list().filter { it.kind == "TFLITE" }
        }
    }
    DisposableEffect(Unit) { onDispose { classifier?.close() } }

    fun activate(name: String) {
        classifier?.close()
        val base = name.substringBeforeLast('.')
        val stem = base.removeSuffix("_int8").removeSuffix("_float32")
        val labels = listOf("$base.txt", "$base.csv", "${stem}_labels.txt", "$stem.txt", "labels.txt", "labels.csv").map { app.models.file(it) }.firstOrNull { it.exists() }
        val names = listOf("$base.json", "model.json").map { app.models.file(it) }.firstOrNull { it.exists() }
        val c = TfliteClassifier(app.models.file(name), labels, names)
        val r = c.load()
        if (r.isSuccess) {
            classifier = c; chosen = name; scaleSel = c.scale
            msg = "Modelo listo · entrada ${c.inputSize} · ${c.classCount} clases · " + (if (labels == null) "⚠ sin etiquetas (se mostrarán números)" else "etiquetas: ${labels.name}")
            preds = emptyList()
            showMgr = false
        } else {
            classifier = null
            val e = r.exceptionOrNull()?.message ?: ""
            msg = "Error: $e" + if (e.contains("Didn't find op") || e.contains("version")) "\n→ Este modelo es más nuevo que el motor TFLite de la app. Usa uno de los modelos de la lista de descargas." else ""
        }
    }

    Page("Visión IA", { nav.back() }) {
        RowSpace {
            Small(if (showMgr) "✕ Cerrar" else "⚙ Modelos", Modifier.weight(1f)) { showMgr = !showMgr }
            Small("📖 Catálogos", Modifier.weight(1f)) { nav.go(Dest.CATALOG) }
        }
        if (!s.mode.visionAllowed) Panel("Modo ${s.mode.label}", Color(0xFFFFB300)) { Text("La visión está desaconsejada en este modo para ahorrar batería. Puedes usarla igualmente.", fontSize = 13.sp) }

        if (showMgr) {
            Panel("Descargar modelos de identificación") {
                Hint("Con wifi. Se descargan desde Hugging Face y GitHub (modelo + etiquetas) y quedan guardados para usarlos sin conexión.")
                visionPacks.forEach { p ->
                    Small("⬇ ${p.title} · ~${p.sizeMb} MB", Modifier.fillMaxWidth()) {
                        app.models.startBatch(app.appScope, p.files.map { (u, n) -> u to n }, "")
                    }
                    Hint(p.note)
                }
                if (dl.running) {
                    Text(dl.name, fontSize = 13.sp)
                    if (dl.total > 0) LinearProgressIndicator(progress = { (dl.done.toFloat() / dl.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (dl.msg.isNotEmpty()) Hint(dl.msg)
            }
            Panel("Modelos instalados") {
                if (models.isEmpty()) Hint("Ninguno todavía: descarga uno arriba o impórtalo.")
                models.forEach { m -> Small((if (chosen == m.name) "✓ " else "") + m.name, Modifier.fillMaxWidth()) { activate(m.name) } }
                Small("Importar archivos (modelo + etiquetas)") { picker.launch(arrayOf("*/*")) }
                val c = classifier
                if (c != null && c.isFloatInput) {
                    Text("Escala de entrada (cámbiala si los resultados salen absurdos):", fontSize = 12.sp)
                    Chips(InputScale.values().map { it.label }, scaleSel.label) { sel ->
                        scaleSel = InputScale.values().first { it.label == sel }; c.scale = scaleSel
                    }
                }
            }
        }
        if (msg.isNotEmpty()) Hint(msg)

        val clf = classifier
        if (clf == null) {
            Panel("Elige qué quieres identificar") {
                if (models.isEmpty()) Text("Aún no hay modelos. Pulsa «⚙ Modelos» y descarga uno (Iris 9 para plantas).", fontSize = 14.sp)
                else {
                    models.forEach { m -> Big((groupEmoji(groupOfModel(m.name))) + " " + groupOfModel(m.name) + "  ·  " + m.name) { activate(m.name) } }
                }
            }
        } else NeedsCamera {
            Panel(groupEmoji(groupOfModel(chosen)) + " " + chosen) {
                CameraView(Modifier.fillMaxWidth().height(260.dp), rgba = true) { img ->
                    val now = System.currentTimeMillis()
                    try {
                        if (now - last > 900) {
                            last = now
                            var bmp: Bitmap = img.toBitmap()
                            val rot = img.imageInfo.rotationDegrees
                            if (rot != 0) {
                                val mtx = android.graphics.Matrix().apply { postRotate(rot.toFloat()) }
                                bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, mtx, true)
                            }
                            preds = classifier?.classify(bmp, 4) ?: emptyList()
                        }
                    } catch (_: Exception) { } finally { img.close() }
                }
                Hint("Acércate, buena luz y la planta centrada. Prueba varias partes (hoja, flor, fruto). Toca un resultado para ver su ficha.")
                preds.forEach { p ->
                    val sci = sciFromLabel(p.label)
                    val haz = com.day0.survival.data.Hazards.check(sci)
                    Small((if (haz != null) "⚠ " else "") + "${p.label}  —  ${(p.score * 100).toInt()}%  ›", Modifier.fillMaxWidth()) {
                        nav.go(Dest.SPECIES, sci + "|" + groupOfModel(chosen))
                    }
                }
                if (preds.isNotEmpty() && preds.first().score < 0.5f) Text("Confianza baja: no es fiable.", fontSize = 13.sp, color = Color(0xFFFFB300))
            }
        }
        Panel("Seguridad") {
            Text("Nunca comas plantas, setas o frutos basándote solo en una identificación automática: confunde especies mortales con comestibles. Úsalo como pista, no como veredicto. El modelo siempre responde algo, aunque no sea una planta.", fontSize = 13.sp, color = Color(0xFFFF8A65))
        }
        Gap(12)
    }
}

private fun groupEmoji(g: String) = when (g) { "Plantas" -> "🌿"; "Setas" -> "🍄"; "Reptiles" -> "🐍"; "Insectos" -> "🐞"; else -> "🕷️" }
