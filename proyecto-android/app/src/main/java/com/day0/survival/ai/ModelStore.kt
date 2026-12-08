package com.day0.survival.ai

import android.content.Context
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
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
        name.endsWith(".txt", true) -> "ETIQUETAS"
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

    /** Descarga por HTTP(S) con reanudación (Range). */
    suspend fun download(urlStr: String, fileName: String?, onProgress: (Long, Long) -> Unit): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val u = URL(urlStr)
                val name = (fileName?.takeIf { it.isNotBlank() } ?: u.path.substringAfterLast('/').ifBlank { "modelo.bin" })
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                val out = File(dir, name)
                val tmp = File(dir, "$name.part")
                var have = if (tmp.exists()) tmp.length() else 0L
                var conn = u.openConnection() as HttpURLConnection
                conn.connectTimeout = 20_000
                conn.readTimeout = 30_000
                conn.instanceFollowRedirects = true
                if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
                conn.connect()
                val code = conn.responseCode
                if (code == 416) { // ya completo
                    tmp.renameTo(out); return@runCatching name
                }
                if (code !in 200..299) error("HTTP $code")
                val partial = code == 206
                if (!partial) have = 0L
                val len = conn.contentLengthLong
                val total = if (len > 0) len + have else -1L
                if (total > 0 && total - have > freeBytes() - 200_000_000L) error("Espacio insuficiente")
                conn.inputStream.use { input ->
                    FileOutputStream(tmp, partial).use { os ->
                        val buf = ByteArray(1 shl 18)
                        var done = have
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            os.write(buf, 0, n)
                            done += n
                            onProgress(done, total)
                        }
                    }
                }
                conn.disconnect()
                if (out.exists()) out.delete()
                if (!tmp.renameTo(out)) error("No se pudo finalizar la descarga")
                name
            }
        }
}
