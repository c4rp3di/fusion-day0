package com.day0.survival.core

/** Perfiles de funcionamiento. Cada uno ajusta consumo y funciones. */
enum class Mode(
    val label: String,
    val emoji: String,
    val desc: String,
    val gpsIntervalMs: Long,
    val gpsMinDistM: Float,
    val bleScanOnMs: Long,
    val bleScanOffMs: Long,
    val alertEveryMs: Long,
    val aiRecommended: Boolean,
    val visionAllowed: Boolean
) {
    NORMAL(
        "Normal", "🏠", "Uso diario. Equilibrio entre información y batería.",
        20_000L, 10f, 4_000L, 8_000L, 120_000L, true, true
    ),
    SENDERISMO(
        "Senderismo", "🥾", "Ruta al aire libre: GPS frecuente, track, alertas de ruta.",
        4_000L, 3f, 4_000L, 6_000L, 60_000L, true, true
    ),
    CRISIS(
        "Crisis", "🚨", "Emergencia activa: ahorro agresivo, malla activa, visión desactivada.",
        45_000L, 25f, 3_000L, 9_000L, 90_000L, false, false
    ),
    LARGO_PLAZO(
        "Largo plazo", "🏕️", "Escenario prolongado: máxima autonomía, rutinas diarias, sin IA salvo bajo demanda.",
        300_000L, 100f, 2_000L, 28_000L, 600_000L, false, false
    );

    companion object {
        fun from(name: String?): Mode = values().firstOrNull { it.name == name } ?: NORMAL
    }
}

enum class ChatTemplate(val label: String) {
    GEMMA("Gemma"), CHATML("ChatML (Qwen, etc.)"), LLAMA3("Llama 3"), PHI3("Phi-3"), MISTRAL("Mistral"), PLAIN("Texto plano");

    fun wrap(system: String, user: String): String = when (this) {
        GEMMA -> "<start_of_turn>user\n$system\n\n$user<end_of_turn>\n<start_of_turn>model\n"
        CHATML -> "<|im_start|>system\n$system<|im_end|>\n<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n"
        LLAMA3 -> "<|start_header_id|>system<|end_header_id|>\n\n$system<|eot_id|><|start_header_id|>user<|end_header_id|>\n\n$user<|eot_id|><|start_header_id|>assistant<|end_header_id|>\n\n"
        PHI3 -> "<|system|>\n$system<|end|>\n<|user|>\n$user<|end|>\n<|assistant|>\n"
        MISTRAL -> "[INST] $system\n\n$user [/INST]"
        PLAIN -> "$system\n\nPregunta: $user\nRespuesta:"
    }


    /** Prompt multi-turno: incluye el historial (true = usuario) y la pregunta actual. */
    fun wrapChat(system: String, history: List<Pair<Boolean, String>>, user: String): String {
        val turns = history + Pair(true, user)
        val sb = StringBuilder()
        when (this) {
            GEMMA -> {
                var first = true
                for ((isUser, t) in turns) {
                    if (isUser) {
                        sb.append("<start_of_turn>user\n")
                        if (first) { sb.append(system).append("\n\n"); first = false }
                        sb.append(t).append("<end_of_turn>\n")
                    } else sb.append("<start_of_turn>model\n").append(t).append("<end_of_turn>\n")
                }
                sb.append("<start_of_turn>model\n")
            }
            CHATML -> {
                sb.append("<|im_start|>system\n").append(system).append("<|im_end|>\n")
                for ((isUser, t) in turns) sb.append("<|im_start|>").append(if (isUser) "user" else "assistant").append("\n").append(t).append("<|im_end|>\n")
                sb.append("<|im_start|>assistant\n")
            }
            LLAMA3 -> {
                sb.append("<|start_header_id|>system<|end_header_id|>\n\n").append(system).append("<|eot_id|>")
                for ((isUser, t) in turns) sb.append("<|start_header_id|>").append(if (isUser) "user" else "assistant").append("<|end_header_id|>\n\n").append(t).append("<|eot_id|>")
                sb.append("<|start_header_id|>assistant<|end_header_id|>\n\n")
            }
            PHI3 -> {
                sb.append("<|system|>\n").append(system).append("<|end|>\n")
                for ((isUser, t) in turns) sb.append(if (isUser) "<|user|>\n" else "<|assistant|>\n").append(t).append("<|end|>\n")
                sb.append("<|assistant|>\n")
            }
            MISTRAL -> {
                var first = true
                for ((isUser, t) in turns) {
                    if (isUser) {
                        sb.append("[INST] ")
                        if (first) { sb.append(system).append("\n\n"); first = false }
                        sb.append(t).append(" [/INST]")
                    } else sb.append(" ").append(t).append("</s>")
                }
            }
            PLAIN -> {
                sb.append(system).append("\n\n")
                for ((isUser, t) in turns) sb.append(if (isUser) "Pregunta: " else "Respuesta: ").append(t).append("\n")
                sb.append("Respuesta:")
            }
        }
        return sb.toString()
    }

    companion object {
        fun from(name: String?): ChatTemplate = values().firstOrNull { it.name == name } ?: GEMMA

        /** Adivina la plantilla por el nombre del archivo/repositorio. */
        fun guess(name: String): ChatTemplate {
            val n = name.lowercase()
            return when {
                "qwen" in n || "salamandra" in n || "smollm" in n || "chatml" in n || "hermes" in n -> CHATML
                "llama-3" in n || "llama3" in n || "llama_3" in n -> LLAMA3
                "gemma" in n -> GEMMA
                "phi" in n -> PHI3
                "mistral" in n || "mixtral" in n -> MISTRAL
                else -> GEMMA
            }
        }
    }
}
