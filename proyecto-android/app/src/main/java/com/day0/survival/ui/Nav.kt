package com.day0.survival.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

enum class Dest(val id: String, val title: String, val emoji: String, val top: Boolean = false) {
    HOME("home", "Panel", "🏠", true),
    NAV("nav", "Navegar", "🧭", true),
    AI("ai", "IA", "🧠", true),
    GUIDES("guides", "Guías", "📚", true),
    MORE("more", "Más", "☰", true),
    SOS("sos", "SOS", "🆘"),
    ALTWX("altwx", "Altitud y tiempo", "⛰️"),
    FIRSTAID("firstaid", "Primeros auxilios", "🩺"),
    HEALTH("health", "Salud y constantes", "❤️"),
    RESOURCES("resources", "Recursos", "📦"),
    SCANNER("scanner", "Escáner (OCR / códigos)", "📷"),
    VISION("vision", "Visión IA", "👁️"),
    HEART("heart", "Pulso por cámara", "💓"),
    COMMS("comms", "Comunicaciones", "📡"),
    PLAN("plan", "Contactos y plan", "👥"),
    ENERGY("energy", "Energía", "🔋"),
    VAULT("vault", "Bóveda", "🔐"),
    JOURNAL("journal", "Bitácora", "📓"),
    TOOLS("tools", "Calculadoras", "🧮"),
    GARDEN("garden", "Huerto y largo plazo", "🌱"),
    CATALOG("catalog", "Catálogos de especies", "📖"),
    LIBRARY("library", "Biblioteca offline", "🗄️"),
    PDF("pdf", "Lector de PDF", "📄"),
    SPECIES("species", "Ficha de especie", "🌿"),
    SETTINGS("settings", "Ajustes", "⚙️"),
    GUIDE("guide", "Guía", "📖"),
    ONBOARD("onboard", "Bienvenida", "👋")
}

class NavState {
    val stack = mutableStateListOf(Dest.HOME)
    var arg by mutableStateOf("")
    val current: Dest get() = stack.last()

    fun go(d: Dest, a: String = "") {
        arg = a
        if (d.top) { stack.clear(); stack.add(d) } else if (stack.last() != d) stack.add(d)
    }

    fun back(): Boolean {
        if (stack.size > 1) { stack.removeAt(stack.size - 1); return true }
        return false
    }
}
