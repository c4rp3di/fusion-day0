package com.day0.survival.ai

import android.content.Context
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

interface LlmEngine {
    val name: String
    val isLoaded: Boolean
    suspend fun load(path: String): Result<Unit>
    suspend fun generate(prompt: String, maxTokens: Int, onPartial: (String) -> Unit): Result<String>
    fun close()
}

/** Motor MediaPipe LLM Inference (.task / .bin, p. ej. Gemma 2B/3 cuantizado). Es el motor por defecto. */
class MediaPipeEngine(private val context: Context) : LlmEngine {
    override val name = "MediaPipe LLM"
    private var llm: LlmInference? = null
    private var loadedPath: String = ""
    private var loadedMax = 0
    override val isLoaded: Boolean get() = llm != null

    override suspend fun load(path: String): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            if (!File(path).exists()) error("El modelo no existe: $path")
            close()
            loadedPath = path
            build(1024)
        }
    }

    private fun build(maxTokens: Int) {
        val opts = LlmInference.LlmInferenceOptions.builder()
            .setModelPath(loadedPath)
            .setMaxTokens(maxTokens)
            .setTopK(40)
            .setTemperature(0.5f)
            .setRandomSeed(101)
            .build()
        llm = LlmInference.createFromOptions(context, opts)
        loadedMax = maxTokens
    }

    override suspend fun generate(prompt: String, maxTokens: Int, onPartial: (String) -> Unit): Result<String> =
        withContext(Dispatchers.Default) {
            runCatching {
                if (llm == null) error("Modelo no cargado")
                // MediaPipe fija el máximo (entrada+salida) al crear el motor: se recrea si cambia
                if (maxTokens != loadedMax && loadedPath.isNotEmpty()) { llm?.close(); llm = null; build(maxTokens) }
                val out = llm!!.generateResponse(prompt)
                onPartial(out)
                out
            }
        }

    override fun close() {
        try { llm?.close() } catch (_: Throwable) { }
        llm = null
    }
}

fun interface LlamaTokenCallback {
    /** Devuelve false para detener la generación. */
    fun onToken(piece: String): Boolean
}

/**
 * Motor llama.cpp (GGUF) vía JNI. Solo funciona si se compiló con day0.llama=true
 * (ver gradle.properties). Si la librería nativa no existe, [available] es false y la app usa MediaPipe.
 */
class LlamaEngine(private val ctxSize: () -> Int) : LlmEngine {
    override val name = "llama.cpp (GGUF)"
    private var handle: Long = 0L
    override val isLoaded: Boolean get() = handle != 0L

    private external fun nativeLoad(path: String, nCtx: Int, threads: Int): Long
    private external fun nativeGenerate(handle: Long, prompt: String, maxTokens: Int, cb: LlamaTokenCallback): String
    private external fun nativeFree(handle: Long)

    override suspend fun load(path: String): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            if (!available) error("La librería nativa llama.cpp no está compilada (day0.llama=false)")
            close()
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
            handle = nativeLoad(path, ctxSize(), threads)
            if (handle == 0L) error("llama.cpp no pudo cargar el modelo (¿formato GGUF válido? ¿memoria suficiente?)")
        }
    }

    override suspend fun generate(prompt: String, maxTokens: Int, onPartial: (String) -> Unit): Result<String> =
        withContext(Dispatchers.Default) {
            runCatching {
                if (handle == 0L) error("Modelo no cargado")
                val sb = StringBuilder()
                val res = nativeGenerate(handle, prompt, maxTokens, LlamaTokenCallback { piece ->
                    sb.append(piece)
                    onPartial(sb.toString())
                    true
                })
                if (res.isNotEmpty()) res else sb.toString()
            }
        }

    override fun close() {
        if (handle != 0L) {
            try { nativeFree(handle) } catch (_: Throwable) { }
            handle = 0L
        }
    }

    companion object {
        val available: Boolean = try {
            System.loadLibrary("day0llama"); true
        } catch (_: Throwable) { false }
    }
}
