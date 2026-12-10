package com.day0.survival.ai

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class ModelFile(val name: String, val path: String, val sizeBytes: Long, val kind: String)

/** Gestiona los modelos locales (GGUF, MediaPipe .task/.bin, TFLite) en el almacenamiento privado de la app. */
class ModelStore(private val context: Context) {
    val dir: File = File(context.filesDir, "models").also { it.mkdirs() }

    fun list(): List<ModelFile> =
        (dir.listFiles() ?: emptyArray()).filter { it.isFile && !it.name.endsWith(".part") }
            .sortedBy { it.name }
            .map { ModelFile(it.name, it.absolutePath, it.length(), kindOf(it.name)) }

    fun kindOf(name: String): String = when {
        name.endsWith(".gguf", true) -> "GGUF"
        name.endsWith(".task", true) || name.endsWith(".bin", true) -> "MEDIAPIPE"
        name.endsWith(".tflite", true) -> "TFLITE"
        name.endsWith(".txt", true) || name.endsWith(".csv", true) -> "ETIQUETAS"
        else -> "OTRO"
    }

    fun freeBytes(): Long = try { StatFs(dir.absolutePath).availableBytes } catch (_: Exception) { 0L }

    fun delete(name: String): Boolean = File(dir, name).delete()

    fun file(name: String): File = File(dir, name)

    /** Copia un archivo elegido con el selector del sistema. */
    suspend fun importFrom(uri: Uri, onProgress: (Long, Long) -> Unit): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            var name = "modelo_" + System.currentTimeMillis()
            var size = -1L
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0) name = c.getString(ni) ?: name
                    if (si >= 0) size = c.getLong(si)
                }
            }
            name = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
            if (size > 0 && size > freeBytes() - 200_000_000L) error("Espacio insuficiente para importar este modelo")
            val out = File(dir, name)
            val tmp = File(dir, "$name.part")
            context.contentResolver.openInputStream(uri).use { input ->
                if (input == null) error("No se pudo abrir el archivo")
                FileOutputStream(tmp).use { os ->
                    val buf = ByteArray(1 shl 20)
                    var total = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        os.write(buf, 0, n)
                        total += n
                        onProgress(total, size)
                    }
                }
            }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) error("No se pudo finalizar la importación")
            name
        }
    }

    data class DlState(val name: String = "", val done: Long = 0, val total: Long = -1, val running: Boolean = false, val msg: String = "")
    val dl = kotlinx.coroutines.flow.MutableStateFlow(DlState())
    private var dlJob: kotlinx.coroutines.Job? = null

    /** Lanza la descarga en el ámbito de la aplicación: sigue aunque salgas de la pantalla. */
    fun startDownload(scope: kotlinx.coroutines.CoroutineScope, url: String, fileName: String?, token: String) {
        if (dl.value.running) return
        val shown = (fileName ?: url.substringAfterLast('/')).ifBlank { "modelo" }
        dl.value = DlState(shown, 0, -1, true, "Conectando…")
        dlJob = scope.launch {
            val r = download(url, fileName, token) { d, t -> dl.value = DlState(shown, d, t, true, "") }
            dl.value = DlState(shown, 0, -1, false, r.fold({ "Descargado: $it" }, { "Error: ${it.message}" }))
        }
    }

    /** Descarga varios archivos seguidos (modelo + etiquetas + nombres). items = (url, nombre de archivo local). */
    fun startBatch(scope: kotlinx.coroutines.CoroutineScope, items: List<Pair<String, String>>, token: String) {
        if (dl.value.running) return
        dl.value = DlState(items.firstOrNull()?.second ?: "", 0, -1, true, "Conectando…")
        dlJob = scope.launch {
            for ((idx, item) in items.withIndex()) {
                val name = item.second
                dl.value = DlState("$name (${idx + 1}/${items.size})", 0, -1, true, "")
                val r = download(item.first, name, token) { d, t -> dl.value = DlState("$name (${idx + 1}/${items.size})", d, t, true, "") }
                if (r.isFailure) {
                    dl.value = DlState(name, 0, -1, false, "Error en $name: ${r.exceptionOrNull()?.message}")
                    return@launch
                }
            }
            dl.value = DlState("", 0, -1, false, "Descarga completa (${items.size} archivos). Ya puedes activarlo en Visión IA.")
        }
    }

    fun cancelDownload() {
        dlJob?.cancel()
        dl.value = DlState(dl.value.name, 0, -1, false, "Pausado (se reanuda al volver a pulsar descargar)")
    }

    /** Descarga HTTP(S) con reanudación (Range). El token solo viaja a huggingface.co. */
    suspend fun download(urlStr: String, fileName: String?, token: String, onProgress: (Long, Long) -> Unit): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                var u = URL(urlStr)
                val name = (fileName?.takeIf { it.isNotBlank() } ?: u.path.substringAfterLast('/').ifBlank { "modelo.bin" })
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                val out = File(dir, name)
                val tmp = File(dir, "$name.part")
                var have = if (tmp.exists()) tmp.length() else 0L
                var conn: HttpURLConnection? = null
                var hops = 0
                while (true) {
                    val c = u.openConnection() as HttpURLConnection
                    c.connectTimeout = 20_000
                    c.readTimeout = 30_000
                    c.instanceFollowRedirects = false
                    c.setRequestProperty("User-Agent", "Day0/1.0")
                    if (token.isNotBlank() && (u.host == "huggingface.co" || u.host.endsWith(".huggingface.co")))
                        c.setRequestProperty("Authorization", "Bearer $token")
                    if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                    c.connect()
                    val code = c.responseCode
                    if (code in 300..399 && hops++ < 6) {
                        val loc = c.getHeaderField("Location") ?: error("Redirección inválida")
                        u = URL(u, loc); c.disconnect(); continue
                    }
                    if (code == 416) { c.disconnect(); tmp.renameTo(out); return@runCatching name }
                    if (code == 401 || code == 403) { c.disconnect(); error("Acceso denegado (HTTP $code): modelo restringido; añade tu token de Hugging Face y acepta la licencia en su web") }
                    if (code !in 200..299) { c.disconnect(); error("HTTP $code") }
                    conn = c
                    break
                }
                val c = conn!!
                val partial = c.responseCode == 206
                if (!partial) have = 0L
                val len = c.contentLengthLong
                val total = if (len > 0) len + have else -1L
                if (total > 0 && total - have > freeBytes() - 200_000_000L) { c.disconnect(); error("Espacio insuficiente") }
                c.inputStream.use { input ->
                    FileOutputStream(tmp, partial).use { os ->
                        val buf = ByteArray(1 shl 18)
                        var done = have
                        var lastUi = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n)
                            done += n
                            val now = System.currentTimeMillis()
                            if (now - lastUi > 400) { lastUi = now; onProgress(done, total) }
                        }
                    }
                }
                c.disconnect()
                if (out.exists()) out.delete()
                if (!tmp.renameTo(out)) error("No se pudo finalizar la descarga")
                name
            }
        }
}
