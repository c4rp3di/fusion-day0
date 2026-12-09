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
