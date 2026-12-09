package com.day0.survival.ai

import android.content.Context
import com.day0.survival.core.ChatTemplate
import com.day0.survival.core.Mode
import com.day0.survival.data.Kb
import com.day0.survival.data.KbHit
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

data class ChatMsg(
    val fromUser: Boolean, val text: String, val engine: String = "", val ts: Long = System.currentTimeMillis(),
    val thinking: String = "", val trace: String = "", val stats: String = ""
)

/** Estado en vivo de una generación (para mostrar progreso, pensamiento y traza). */
data class LiveGen(
    val active: Boolean = false, val phase: String = "", val answer: String = "", val thinking: String = "",
    val trace: List<String> = emptyList(), val startedAt: Long = 0L, val firstTokenAt: Long = 0L, val pieces: Int = 0
)

/** Separa el razonamiento <think>…</think> (Qwen3, DeepSeek-R1…) de la respuesta final. */
fun splitThink(raw: String): Pair<String, String> {
    val s = raw.indexOf("<think>")
    if (s < 0) return Pair("", raw)
    val e = raw.indexOf("</think>", s)
    return if (e < 0) Pair(raw.substring(s + 7).trim(), raw.substring(0, s).trim())
    else Pair(raw.substring(s + 7, e).trim(), (raw.substring(0, s) + raw.substring(e + 8)).trim())
}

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
    val live = MutableStateFlow(LiveGen())
    @Volatile private var cancelFlag = false
    fun cancel() { cancelFlag = true }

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
        "Eres Day0, asistente de supervivencia offline. Recuerdas la conversación anterior. Responde en español, breve, claro y, si es un procedimiento, en pasos numerados. Si el usuario solo conversa, responde con naturalidad. " +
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
        live0: LiveContext,
        template: ChatTemplate,
        maxTokens: Int,
        lowPowerBlock: Boolean
    ) {
        if (question.isBlank() || busy.value) return
        messages.value = messages.value + ChatMsg(true, question)
        busy.value = true
        cancelFlag = false
        val t0 = System.currentTimeMillis()
        val trace = ArrayList<String>()
        fun sec() = String.format(java.util.Locale.US, "%5.1fs", (System.currentTimeMillis() - t0) / 1000.0)
        fun step(text: String, phase: String) {
            trace.add(sec() + "  " + text)
            live.value = live.value.copy(active = true, phase = phase, trace = trace.toList())
        }
        live.value = LiveGen(active = true, phase = "Buscando en las guías…", startedAt = t0)
        try {
            val eng = active
            if (eng == null || !eng.isLoaded || lowPowerBlock) {
                val note = if (lowPowerBlock && eng?.isLoaded == true)
                    "⚡ Batería baja: respondo sin el modelo para ahorrar energía.\n\n" else ""
                val why = if (eng == null || !eng.isLoaded) "ℹ️ No hay ningún modelo cargado, por eso solo busco en las guías (sin memoria ni razonamiento). Carga uno en IA → Gestor de modelos.\n\n" else ""
                messages.value = messages.value + ChatMsg(false, why + note + kbAnswer(question), "KB")
                return
            }
            // Historial reciente (memoria de la conversación), recortado al presupuesto de contexto
            val prevMsgs = messages.value.dropLast(1).filter { !(it.engine == "KB") && !it.text.startsWith("📚") }
            val budget = if (eng is MediaPipeEngine) 800 else 1800
            val hist = ArrayList<Pair<Boolean, String>>()
            var used = 0
            for (m in prevMsgs.asReversed().take(8)) {
                val t = m.text.replace("\n\n(⏹ cancelado)", "").trim().take(if (m.fromUser) 300 else 550)
                if (t.isBlank()) continue
                if (used + t.length > budget) break
                used += t.length
                hist.add(0, Pair(m.fromUser, t))
            }
            while (hist.isNotEmpty() && !hist.first().first) hist.removeAt(0) // debe empezar por el usuario
            val lastUser = prevMsgs.lastOrNull { it.fromUser }?.text ?: ""
            val searchQ = if (question.length < 40 && lastUser.isNotBlank()) "$lastUser $question" else question
            val hits: List<KbHit> = Kb.search(searchQ, 2)
            step("Memoria: ${hist.size} mensajes previos · Guías consultadas: " + (if (hits.isEmpty()) "ninguna relevante" else hits.joinToString(" · ") { it.doc.title }), "Preparando el prompt…")
            val ref = hits.joinToString("\n---\n") { "[${it.doc.title}] ${it.passage.take(550)}" }
            val user = (if (ref.isNotBlank()) "Datos de referencia (úsalos solo si vienen al caso):\n$ref\n\n" else "") + "Pregunta: $question"
            val prompt = template.wrapChat(systemPrompt(live0), hist, user)
            step("Prompt de ~${prompt.length / 3} tokens (${prompt.length} caracteres) enviado a $activeName", "Procesando el prompt (la CPU está leyendo todo el texto)…")

            var pieces = 0
            var firstAt = 0L
            val res = eng.generate(prompt, maxTokens) { partial ->
                pieces++
                if (pieces == 1) {
                    firstAt = System.currentTimeMillis()
                    trace.add(sec() + "  Primer token recibido (el modelo ya genera)")
                }
                if (pieces <= 3 || pieces % 2 == 0) {
                    val (th, an) = splitThink(partial)
                    live.value = live.value.copy(
                        phase = if (th.isNotEmpty() && an.isEmpty()) "Pensando…" else "Generando respuesta…",
                        answer = an, thinking = th, pieces = pieces, firstTokenAt = firstAt, trace = trace.toList()
                    )
                }
                !cancelFlag
            }
            val raw: String? = res.getOrNull()
            res.exceptionOrNull()?.let { lastError.value = it.message ?: "Error de inferencia"; trace.add(sec() + "  Error: " + lastError.value) }
            val total = (System.currentTimeMillis() - t0) / 1000.0
            val genSec = if (firstAt > 0) (System.currentTimeMillis() - firstAt) / 1000.0 else 0.0
            val stats = String.format(java.util.Locale.US, "%.0f s en total", total) +
                (if (pieces > 0 && genSec > 0.5) String.format(java.util.Locale.US, " · %d piezas · %.1f piezas/s", pieces, pieces / genSec) else "")
            if (raw.isNullOrBlank()) {
                messages.value = messages.value + ChatMsg(
                    false,
                    "⚠️ El modelo no respondió (${lastError.value}). Respuesta de las guías:\n\n" + kbAnswer(question), "KB",
                    trace = trace.joinToString("\n"), stats = stats
                )
            } else {
                val (th, an) = splitThink(raw)
                var cleaned = an.replace("<end_of_turn>", "").replace("<|im_end|>", "").replace("<|eot_id|>", "")
                    .replace("<|end|>", "").replace("</s>", "").trim()
                if (cancelFlag) cleaned += "\n\n(⏹ cancelado)"
                messages.value = messages.value + ChatMsg(false, cleaned, activeName, thinking = th, trace = trace.joinToString("\n"), stats = stats)
            }
        } finally {
            live.value = LiveGen()
            busy.value = false
        }
    }

    fun hasModelFiles(): Boolean = store.list().any { it.kind == "GGUF" || it.kind == "MEDIAPIPE" }
    fun modelDir(): File = store.dir
}
