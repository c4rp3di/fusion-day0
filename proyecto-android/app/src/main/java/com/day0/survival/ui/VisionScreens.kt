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
@Composable
fun VisionScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    var models by remember { mutableStateOf(app.models.list().filter { it.kind == "TFLITE" }) }
    var chosen by remember { mutableStateOf("") }
    var classifier by remember { mutableStateOf<TfliteClassifier?>(null) }
    var preds by remember { mutableStateOf<List<Prediction>>(emptyList()) }
    var msg by remember { mutableStateOf("") }
    var m11 by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(0L) }
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsStateWithLifecycle()

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val r = app.models.importFrom(uri) { _, _ -> }
            msg = r.fold({ "Importado: $it" }, { "Error: ${it.message}" })
            models = app.models.list().filter { it.kind == "TFLITE" }
        }
    }
    DisposableEffect(Unit) { onDispose { classifier?.close() } }

    Page("Visión IA", { nav.back() }) {
        if (!s.mode.visionAllowed) Panel("Modo ${s.mode.label}", Color(0xFFFFB300)) { Text("La visión está desaconsejada en este modo para ahorrar batería. Puedes usarla igualmente.", fontSize = 13.sp) }
        Panel("Cómo hacer que identifique plantas") {
            Text("Day0 no trae un modelo de plantas dentro: necesita uno en formato TFLite más su lista de etiquetas.", fontSize = 13.sp)
            Text("1) Consigue un clasificador de plantas TFLite (p. ej. «AIY Vision Classifier Plants V1», de Google, en Kaggle Models; o busca «plants tflite» en Hugging Face desde IA → Gestor de modelos con el filtro «Todos»).\n2) Consigue también su archivo de etiquetas (.txt o .csv) y deja el MISMO nombre que el modelo (planta.tflite + planta.txt) o llámalo labels.txt.\n3) Impórtalos aquí con «Importar modelo o etiquetas».\n4) Toca el modelo para activarlo y apunta a la planta.", fontSize = 13.sp)
            Hint("Si los resultados salen en inglés o en latín, es normal. Revisa la guía «Identificar plantas con Visión IA» antes de fiarte.")
            Small("Abrir gestor de modelos (IA)") { nav.go(Dest.AI) }
        }
        Panel("Modelo TFLite") {
            Hint("Importa un clasificador de imágenes .tflite (plantas, setas, rocas, huellas…) y, junto a él, un .txt con las etiquetas del mismo nombre (p. ej. planta.tflite + planta.txt).")
            models.forEach { m ->
                Small((if (chosen == m.name) "✓ " else "") + m.name, Modifier.fillMaxWidth()) {
                    classifier?.close()
                    val base = m.name.substringBeforeLast('.')
                    val labels = listOf("$base.txt", "$base.csv", "labels.txt", "labels.csv").map { app.models.file(it) }.firstOrNull { it.exists() }
                    val c = TfliteClassifier(app.models.file(m.name), labels)
                    val r = c.load()
                    if (r.isSuccess) { classifier = c; chosen = m.name; msg = "Modelo listo" } else { classifier = null; msg = "Error: ${r.exceptionOrNull()?.message}" }
                }
            }
            Small("Importar modelo o etiquetas") { picker.launch(arrayOf("*/*")) }
            RowSpace { Text("Normalizar a [-1, 1]", Modifier.weight(1f)); Switch(m11, { m11 = it; classifier?.minusOneToOne = it }) }
            if (msg.isNotEmpty()) Hint(msg)
        }
        NeedsCamera {
            if (classifier != null) Panel("Cámara") {
                CameraView(Modifier.fillMaxWidth().height(260.dp), rgba = true) { img ->
                    val now = System.currentTimeMillis()
                    try {
                        if (now - last > 900) {
                            last = now
                            val bmp: Bitmap = img.toBitmap()
                            preds = classifier?.classify(bmp, 3) ?: emptyList()
                        }
                    } catch (_: Exception) { } finally { img.close() }
                }
                preds.forEach { Text("${it.label}  —  ${(it.score * 100).toInt()}%", fontSize = 16.sp, fontWeight = FontWeight.Medium) }
            }
        }
        Panel("Seguridad") {
            Text("Nunca comas plantas, setas o frutos basándote solo en una identificación automática: confunde especies mortales con comestibles. Úsalo como pista, no como veredicto.", fontSize = 13.sp, color = Color(0xFFFF8A65))
        }
        Gap(12)
    }
}
