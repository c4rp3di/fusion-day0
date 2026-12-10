package com.day0.survival.vision

import android.graphics.Bitmap
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.sqrt

/** Frecuencia cardíaca por fotopletismografía (PPG) con la cámara trasera y el flash. */
class PpgProcessor {
    private val t = ArrayList<Long>()
    private val v = ArrayList<Double>()
    var fingerOn = false
        private set
    var lastBpm = 0
    var quality = 0.0

    fun reset() { t.clear(); v.clear(); lastBpm = 0; quality = 0.0 }

    val seconds: Double get() = if (t.size < 2) 0.0 else (t.last() - t.first()) / 1000.0

    /** [brightness] media del plano Y; [redness] media del plano V (Cr). */
    fun add(tMs: Long, brightness: Double, redness: Double) {
        fingerOn = redness > 135.0 && brightness in 25.0..252.0
        if (!fingerOn) { if (t.size > 0) reset(); return }
        t.add(tMs); v.add(brightness)
        if (t.size > 900) { t.removeAt(0); v.removeAt(0) }
    }

    /** Calcula BPM con los últimos ~12 s. Devuelve 0 si la señal no es fiable. */
    fun compute(): Int {
        if (seconds < 8.0) return 0
        val n = v.size
        val w = 8
        val det = DoubleArray(n)
        for (i in 0 until n) {
            var s = 0.0; var c = 0
            for (k in maxOf(0, i - 8)..minOf(n - 1, i + 8)) { s += v[k]; c++ }
            det[i] = v[i] - s / c
        }
        val sm = DoubleArray(n)
        for (i in 0 until n) {
            var s = 0.0; var c = 0
            for (k in maxOf(0, i - 2)..minOf(n - 1, i + 2)) { s += det[k]; c++ }
            sm[i] = s / c
        }
        val mean = sm.average()
        val sd = sqrt(sm.sumOf { (it - mean) * (it - mean) } / n)
        if (sd < 0.05) return 0
        val peaks = ArrayList<Long>()
        for (i in w until n - w) {
            if (sm[i] > mean + 0.4 * sd && sm[i] >= sm[i - 1] && sm[i] > sm[i + 1]) {
                var isMax = true
                for (k in (i - 4)..(i + 4)) if (k in 0 until n && sm[k] > sm[i]) { isMax = false; break }
                if (isMax && (peaks.isEmpty() || t[i] - peaks.last() > 330)) peaks.add(t[i])
            }
        }
        if (peaks.size < 6) return 0
        val rr = ArrayList<Double>()
        for (i in 1 until peaks.size) {
            val d = (peaks[i] - peaks[i - 1]).toDouble()
            if (d in 330.0..1500.0) rr.add(d)
        }
        if (rr.size < 5) return 0
        val m = rr.average()
        val sdr = sqrt(rr.sumOf { (it - m) * (it - m) } / rr.size)
        quality = (1.0 - (sdr / m).coerceIn(0.0, 1.0))
        if (sdr / m > 0.35) return 0
        lastBpm = (60000.0 / m).toInt()
        return lastBpm
    }

    companion object {
        fun interpret(bpm: Int, restingAdult: Boolean = true): String = when {
            bpm <= 0 -> "Sin lectura fiable"
            bpm < 50 -> "Baja (bradicardia). Si hay mareo, confusión o frío extremo: vigila hipotermia/shock y busca ayuda."
            bpm <= 100 -> "Dentro del rango normal en reposo (60-100)."
            bpm <= 120 -> "Elevada. Puede deberse a esfuerzo, fiebre, deshidratación o dolor."
            else -> "Muy elevada (taquicardia). En reposo puede indicar shock, golpe de calor o deshidratación grave: reposo, hidratación y ayuda."
        } + if (!restingAdult) "" else "  (Estimación óptica: no es un dispositivo médico.)"
    }
}

data class Prediction(val label: String, val score: Float)

enum class InputScale(val label: String) { ZERO_ONE("0 a 1"), MINUS_ONE_ONE("-1 a 1"), RAW_255("0 a 255") }

/** Clasificador TFLite con modelo importado por el usuario (plantas, setas, insectos, reptiles…). */
class TfliteClassifier(private val modelFile: File, private val labelsFile: File?, private val namesFile: File? = null) {
    private var interp: Interpreter? = null
    private var labels: List<String> = emptyList()
    private var inW = 224
    private var inH = 224
    private var inType = DataType.FLOAT32
    private var outType = DataType.FLOAT32
    private var outN = 0
    var scale = InputScale.ZERO_ONE
    val isFloatInput: Boolean get() = inType == DataType.FLOAT32
    val inputSize: String get() = "${inW}x$inH"
    val classCount: Int get() = outN

    fun load(): Result<Unit> = runCatching {
        val ch = FileInputStream(modelFile).channel
        val buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size())
        val opts = Interpreter.Options().apply { setNumThreads(3) }
        val ip = Interpreter(buf, opts)
        interp = ip
        val shape = ip.getInputTensor(0).shape() // [1, h, w, 3]
        inH = shape[1]; inW = shape[2]
        inType = ip.getInputTensor(0).dataType()
        outType = ip.getOutputTensor(0).dataType()
        outN = ip.getOutputTensor(0).shape().last()
        // nombres científicos opcionales (JSON con {"species": {id: nombre}}), como en Iris
        val names: Map<String, String> = try {
            val txt = namesFile?.takeIf { it.exists() }?.readText()
            val o = if (txt != null) org.json.JSONObject(txt).optJSONObject("species") else null
            if (o == null) emptyMap() else o.keys().asSequence().associateWith { k -> o.optString(k) }
        } catch (_: Exception) { emptyMap() }
        labels = (labelsFile?.takeIf { it.exists() }?.readLines() ?: emptyList())
            .map { line ->
                val t = line.trim()
                // formato CSV "id,nombre" (p. ej. etiquetas de Google AIY) → nombre
                val m = Regex("^\\d+\\s*,\\s*(.+)$").find(t)
                val base = (m?.groupValues?.get(1) ?: t).trim('"')
                names[base] ?: base
            }
            .filter { it.isNotEmpty() && it.lowercase() != "id,name" }
        // Iris espera valores 0-255 (la normalización va dentro del grafo)
        if (modelFile.name.lowercase().startsWith("iris")) scale = InputScale.RAW_255
    }

    fun classify(bmp: Bitmap, top: Int = 3): List<Prediction> {
        val ip = interp ?: return emptyList()
        // recorte cuadrado central al 87,5 % (como en el entrenamiento de la mayoría de clasificadores)
        val side = minOf(bmp.width, bmp.height)
        val crop = (side * 0.875f).toInt().coerceAtLeast(8)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - crop) / 2, (bmp.height - crop) / 2, crop, crop)
        val scaled = Bitmap.createScaledBitmap(sq, inW, inH, true)
        val bytes = if (inType == DataType.FLOAT32) 4 else 1
        val input = ByteBuffer.allocateDirect(inW * inH * 3 * bytes).order(ByteOrder.nativeOrder())
        val px = IntArray(inW * inH)
        scaled.getPixels(px, 0, inW, 0, 0, inW, inH)
        for (p in px) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            if (inType == DataType.FLOAT32) {
                when (scale) {
                    InputScale.MINUS_ONE_ONE -> { input.putFloat((r - 127.5f) / 127.5f); input.putFloat((g - 127.5f) / 127.5f); input.putFloat((b - 127.5f) / 127.5f) }
                    InputScale.RAW_255 -> { input.putFloat(r.toFloat()); input.putFloat(g.toFloat()); input.putFloat(b.toFloat()) }
                    InputScale.ZERO_ONE -> { input.putFloat(r / 255f); input.putFloat(g / 255f); input.putFloat(b / 255f) }
                }
            } else { input.put(r.toByte()); input.put(g.toByte()); input.put(b.toByte()) }
        }
        input.rewind()
        val scores = FloatArray(outN)
        if (outType == DataType.FLOAT32) {
            val out = Array(1) { FloatArray(outN) }
            ip.run(input, out)
            System.arraycopy(out[0], 0, scores, 0, outN)
        } else {
            val out = Array(1) { ByteArray(outN) }
            ip.run(input, out)
            for (i in 0 until outN) scores[i] = (out[0][i].toInt() and 0xFF) / 256f
        }
        return scores.indices.sortedByDescending { scores[it] }.take(top)
            .map { Prediction(labels.getOrNull(it) ?: "clase $it", scores[it]) }
    }

    fun close() { try { interp?.close() } catch (_: Exception) { }; interp = null }
}
