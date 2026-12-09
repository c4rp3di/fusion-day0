package com.day0.survival.ai

import android.content.Context
import com.day0.survival.core.ChatTemplate
import com.day0.survival.core.Mode
import com.day0.survival.data.Kb
import com.day0.survival.data.KbHit
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

data class ChatMsg(val fromUser: Boolean, val text: String, val engine: String = "", val ts: Long = System.currentTimeMillis())

/** Contexto vivo que se inyecta en cada consulta (sensores, suministros, modo...). */
data class LiveContext(
    val mode: Mode,
    val position: String,
    val battery: String,
    val sunset: String,
    val supplies: String,
    val alerts: String,
    val weather: String
) {
    fun asText(): String = buildString {
        append("Modo: ${mode.label}. ")
        if (position.isNotBlank()) append("Posición: $position. ")
        if (battery.isNotBlank()) append("Batería: $battery. ")
        if (sunset.isNotBlank()) append("Sol: $sunset. ")
        if (weather.isNotBlank()) append("Tiempo: $weather. ")
        if (supplies.isNotBlank()) append("Suministros: $supplies. ")
        if (alerts.isNotBlank()) append("Alertas: $alerts.")
    }
}

/**
 * Asistente de supervivencia. Capa 1: recuperación (RAG) sobre la base de conocimiento offline,
 * que SIEMPRE funciona. Capa 2: si hay un LLM local cargado, redacta la respuesta a partir de
 * los fragmentos recuperados y del contexto vivo.
 */
class AiAssistant(private val context: Context, private val store: ModelStore) {
    val messages = MutableStateFlow<List<ChatMsg>>(emptyList())
    val busy = MutableStateFlow(false)
    val engineLabel = MutableStateFlow("Base de conocimiento (sin LLM)")
    val lastError = MutableStateFlow("")

    private val mediaPipe = MediaPipeEngine(context)
    private var llama: LlamaEngine? = null
    private var active: LlmEngine? = null
    private var activeName = ""

    val llamaAvailable: Boolean get() = LlamaEngine.available
    val loadedModel: String get() = if (active?.isLoaded == true) activeName else ""

    suspend fun loadModel(name: String, llamaCtx: Int): Result<Unit> {
        unload()
        val f = store.file(name)
        if (!f.exists()) return Result.failure(IllegalStateException("Modelo no encontrado"))
        val engine: LlmEngine = when (store.kindOf(name)) {
            "GGUF" -> LlamaEngine { llamaCtx }.also { llama = it }
            "MEDIAPIPE" -> mediaPipe
            else -> return Result.failure(IllegalStateException("Formato no compatible con el chat"))
        }
        val r = engine.load(f.absolutePath)
        if (r.isSuccess) {
            active = engine; activeName = name
            engineLabel.value = "${engine.name} · $name"
            lastError.value = ""
        } else {
            lastError.value = r.exceptionOrNull()?.message ?: "Error al cargar"
        }
        return r
    }

    fun unload() {
        try { active?.close() } catch (_: Throwable) { }
        active = null; activeName = ""
        engineLabel.value = "Base de conocimiento (sin LLM)"
    }

    fun clear() { messages.value = emptyList() }

    private fun systemPrompt(live: LiveContext): String =
        "Eres Day0, asistente de supervivencia offline. Responde en español, breve, claro y en pasos numerados. " +
            "Usa SOLO los datos de referencia si son relevantes. Si hay riesgo vital, di primero que llamen a emergencias si pueden. " +
            "No inventes dosis de medicamentos. Si no sabes algo, dilo. Contexto: ${live.asText()}"

    /** Respuesta puramente local sin LLM: fragmentos relevantes ordenados. */
    fun kbAnswer(question: String): String {
        val hits = Kb.search(question, 3)
        if (hits.isEmpty()) return "No encuentro nada sobre eso en las guías offline. Prueba con otras palabras o revisa la sección Guías."
        return buildString {
            append("📚 Esto es lo más relevante en las guías offline:\n\n")
            hits.forEachIndexed { i, h ->
                append("${i + 1}. ${h.doc.title} (${h.doc.category})\n")
                append(h.passage.take(700))
                append("\n\n")
            }
            append("Abre la guía completa en la sección Guías.")
        }
    }

    suspend fun ask(
        question: String,
        live: LiveContext,
        template: ChatTemplate,
        maxTokens: Int,
        lowPowerBlock: Boolean
    ) {
        if (question.isBlank() || busy.value) return
        messages.value = messages.value + ChatMsg(true, question)
        busy.value = true
        try {
            val eng = active
            if (eng == null || !eng.isLoaded || lowPowerBlock) {
                val note = if (lowPowerBlock && eng?.isLoaded == true)
                    "⚡ Batería baja: respondo sin el modelo para ahorrar energía.\n\n" else ""
                messages.value = messages.value + ChatMsg(false, note + kbAnswer(question), "KB")
                return
            }
            val hits: List<KbHit> = Kb.search(question, 2)
            val ref = hits.joinToString("\n---\n") { "[${it.doc.title}] ${it.passage.take(650)}" }
            val user = (if (ref.isNotBlank()) "Datos de referencia:\n$ref\n\n" else "") + "Pregunta: $question"
            val prompt = template.wrap(systemPrompt(live), user)
            val res = eng.generate(prompt, maxTokens) { }
            val text: String? = res.getOrNull()
            res.exceptionOrNull()?.let { lastError.value = it.message ?: "Error de inferencia" }
            if (text.isNullOrBlank()) {
                messages.value = messages.value + ChatMsg(
                    false,
                    "⚠️ El modelo no respondió (${lastError.value}). Respuesta de las guías:\n\n" + kbAnswer(question), "KB"
                )
            } else {
                val cleaned = text.replace("<end_of_turn>", "").replace("<|im_end|>", "").replace("<|eot_id|>", "").replace("<|end|>", "").replace("</s>", "").trim()
                messages.value = messages.value + ChatMsg(false, cleaned, activeName)
            }
        } finally {
            busy.value = false
        }
    }

    fun hasModelFiles(): Boolean = store.list().any { it.kind == "GGUF" || it.kind == "MEDIAPIPE" }
    fun modelDir(): File = store.dir
}
