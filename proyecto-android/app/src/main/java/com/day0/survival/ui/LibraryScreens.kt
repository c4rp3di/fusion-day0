package com.day0.survival.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.data.LibEntry
import com.day0.survival.data.LibraryCatalog
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

// ======================================================================= Biblioteca
@Composable
fun LibraryScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val lib = app.library
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dl by lib.dl.collectAsStateWithLifecycle()
    val ver by lib.version.collectAsStateWithLifecycle()
    var cat by remember { mutableStateOf(LibraryCatalog.C_SURV) }
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var importFor by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val r = lib.importPdf(uri, importFor)
            msg = r.fold({ "Importado: $it" }, { "Error: ${it.message}" })
            importFor = null
        }
    }

    val entries = remember(ver) { lib.all() }
    val shown = entries.filter { it.cat == cat }

    Page("Biblioteca offline", { nav.back() }) {
        Hint("Manuales y guías en PDF (muchos ilustrados) para leer sin conexión. Se descargan una vez con wifi y quedan guardados.")
        Chips(LibraryCatalog.cats, cat) { cat = it }

        if (dl.running || dl.msg.isNotEmpty()) Panel("Descarga", if (dl.running) Color(0xFFFFB300) else null) {
            if (dl.running) {
                Text(entries.firstOrNull { it.id == dl.id }?.title ?: dl.id, fontSize = 13.sp)
                if (dl.total > 0) LinearProgressIndicator(progress = { (dl.done.toFloat() / dl.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Hint(String.format(Locale.US, "%.1f MB", dl.done / 1_048_576.0) + if (dl.total > 0) String.format(Locale.US, " de %.1f MB", dl.total / 1_048_576.0) else "")
            } else Hint(dl.msg)
        }

        shown.forEach { e ->
            val have = lib.has(e.id)
            Panel(e.title, if (have) Color(0xFF4CAF50) else null) {
                Hint("${e.org} · ${e.lang}" + if (e.mb > 0 && !have) " · ~${e.mb} MB" else "")
                if (e.note.isNotBlank()) Text(e.note, fontSize = 13.sp)
                Hint("Licencia: ${e.license}")
                if (have) {
                    Text("✓ Descargado · " + String.format(Locale.US, "%.1f MB", lib.sizeMb(e.id)), fontSize = 13.sp, color = Color(0xFF4CAF50))
                    RowSpace {
                        Big("📖 Abrir", Color(0xFF4CAF50), Modifier.weight(1f)) { nav.go(Dest.PDF, e.id + "|" + e.title) }
                        Small("Borrar") { lib.delete(e) }
                    }
                } else {
                    if (e.url.isNotBlank()) Big("⬇ Descargar" + if (e.mb > 0) " (~${e.mb} MB)" else "") { lib.startDownload(app.appScope, e) }
                    if (e.page.isNotBlank()) {
                        Small("🔗 Abrir página oficial", Modifier.fillMaxWidth()) {
                            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(e.page)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
                        }
                        Small("📥 Ya lo descargué: importar PDF", Modifier.fillMaxWidth()) { importFor = e.id; picker.launch(arrayOf("application/pdf")) }
                    }
                    if (e.custom) Small("Quitar de la lista") { lib.delete(e) }
                }
            }
        }
        if (shown.isEmpty()) Hint("Nada en esta categoría todavía.")

        Panel("Añadir tus propios documentos") {
            Hint("Pega el enlace directo a un .pdf (p. ej. de Archive.org) o importa un PDF que ya tengas en el móvil.")
            Field(title, { title = it }, "Título")
            Field(url, { url = it }, "Enlace https a un PDF")
            Small("⬇ Descargar PDF del enlace", Modifier.fillMaxWidth()) {
                if (title.isNotBlank() && url.startsWith("http")) {
                    val e = lib.addCustom(title.trim(), url.trim()); cat = LibraryCatalog.C_MINE
                    lib.startDownload(app.appScope, e); title = ""; url = ""
                } else msg = "Escribe un título y un enlace que empiece por http."
            }
            Small("📥 Importar PDF del móvil", Modifier.fillMaxWidth()) { importFor = null; picker.launch(arrayOf("application/pdf")); cat = LibraryCatalog.C_MINE }
            if (msg.isNotEmpty()) Hint(msg)
        }
        Hint("La mayoría de manuales de dominio público están en inglés. Los documentos del gobierno de EE. UU. son de dominio público; Hesperian permite copiar sin ánimo de lucro con crédito. Respeta siempre la licencia de lo que añadas.")
        Gap(12)
    }
}

// ======================================================================= Visor de PDF
@Composable
fun PdfViewerScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val id = remember(nav.arg) { nav.arg.substringBefore('|') }
    val title = remember(nav.arg) { nav.arg.substringAfter('|', "Documento") }
    val density = LocalDensity.current
    val screenPx = with(density) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val mutex = remember { Mutex() }
    var renderer by remember { mutableStateOf<PdfRenderer?>(null) }
    var pfd by remember { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pages by remember { mutableIntStateOf(0) }
    var page by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var invert by remember { mutableStateOf(false) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf("") }
    var jump by remember { mutableStateOf("") }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    DisposableEffect(id) {
        try {
            val f = app.library.file(id)
            val p = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
            val r = PdfRenderer(p)
            pfd = p; renderer = r; pages = r.pageCount
            page = app.library.lastPage(id).coerceIn(0, (r.pageCount - 1).coerceAtLeast(0))
        } catch (e: Exception) { error = "No se pudo abrir el PDF: ${e.message}" }
        onDispose {
            runBlocking { mutex.withLock { try { renderer?.close() } catch (_: Exception) { }; try { pfd?.close() } catch (_: Exception) { } } }
            renderer = null; bmp = null
        }
    }

    LaunchedEffect(renderer, page, zoom) {
        val r = renderer ?: return@LaunchedEffect
        val wPx = (screenPx * zoom).toInt().coerceIn(400, 3000)
        val b = withContext(Dispatchers.Default) {
            mutex.withLock {
                try {
                    r.openPage(page).use { p ->
                        val h = (wPx.toFloat() * p.height / p.width).toInt().coerceAtLeast(1)
                        val bm = Bitmap.createBitmap(wPx, h, Bitmap.Config.ARGB_8888)
                        bm.eraseColor(android.graphics.Color.WHITE)
                        p.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bm
                    }
                } catch (_: Exception) { null }
            }
        }
        bmp = b
        vScroll.scrollTo(0)
        app.library.saveLastPage(id, page)
    }

    val invertFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f
        )))
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 64.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { nav.back() }) { Text("‹ Atrás", fontSize = 15.sp) }
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, maxLines = 1)
        }
        if (error.isNotEmpty()) { Text(error, color = Color(0xFFFF8A65), modifier = Modifier.padding(12.dp)); return@Column }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Small("‹") { if (page > 0) page-- }
            Text("${page + 1} / $pages", fontSize = 14.sp, modifier = Modifier.padding(horizontal = 4.dp))
            Small("›") { if (page < pages - 1) page++ }
            Small("−") { zoom = (zoom - 0.5f).coerceAtLeast(1f) }
            Small("+") { zoom = (zoom + 0.5f).coerceAtMost(3f) }
            Small(if (invert) "☾" else "☀") { invert = !invert }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Small("−10") { page = (page - 10).coerceAtLeast(0) }
            Small("+10") { page = (page + 10).coerceAtMost((pages - 1).coerceAtLeast(0)) }
            Field(jump, { jump = it.filter { c -> c.isDigit() }.take(5) }, "Ir a pág.", Modifier.weight(1f), number = true)
            Small("Ir") { jump.toIntOrNull()?.let { page = (it - 1).coerceIn(0, (pages - 1).coerceAtLeast(0)); jump = "" } }
        }
        Box(Modifier.weight(1f).fillMaxWidth().verticalScroll(vScroll).horizontalScroll(hScroll)) {
            val b = bmp
            if (b != null) Image(
                bitmap = b.asImageBitmap(), contentDescription = null,
                modifier = Modifier.width(with(density) { b.width.toDp() }),
                colorFilter = if (invert) invertFilter else null
            ) else Text("Cargando página…", modifier = Modifier.padding(16.dp))
        }
    }
}
