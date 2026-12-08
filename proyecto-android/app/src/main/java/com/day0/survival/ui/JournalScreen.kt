package com.day0.survival.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Fmt
import com.day0.survival.core.Geo
import com.day0.survival.vm.MainViewModel

@Composable
fun JournalScreen(vm: MainViewModel, nav: NavState) {
    val ctx = LocalContext.current
    val list by vm.journal.collectAsStateWithLifecycle()
    var text by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("nota") }
    var filter by remember { mutableStateOf("todas") }
    Page("Bitácora", { nav.back() }) {
        Panel("Nueva entrada (se guarda con hora y posición)") {
            Chips(listOf("nota", "agua", "comida", "salud", "evento", "decisión"), type) { type = it }
            Field(text, { text = it }, "Qué ha pasado / qué has hecho", singleLine = false, minLines = 2)
            Big("Guardar") { if (text.isNotBlank()) { vm.addJournal(text.trim(), type); text = "" } }
        }
        Chips(listOf("todas", "nota", "agua", "comida", "salud", "evento", "decisión", "SOS", "ocr"), filter) { filter = it }
        val shown = if (filter == "todas") list else list.filter { it.type == filter }
        Small("Compartir bitácora (texto)") {
            shareText(ctx, "Bitácora Day0", shown.joinToString("\n") { Fmt.dateTime(it.ts) + " [" + it.type + "] " + it.text +
                (if (!it.lat.isNaN()) " @" + Geo.dd(it.lat, it.lon) else "") })
        }
        shown.take(150).forEach { j ->
            Panel(Fmt.dateTime(j.ts) + " · " + j.type, if (j.type == "SOS") Color(0xFFFF5252) else null) {
                Text(j.text, fontSize = 14.sp)
                if (!j.lat.isNaN()) Hint(Geo.dd(j.lat, j.lon))
                Small("Borrar") { vm.deleteJournal(j) }
            }
        }
        if (shown.isEmpty()) Hint("Sin entradas. En una crisis prolongada, anotar agua, comida, salud y decisiones ayuda a planificar y a no perder el hilo.")
        Gap(12)
    }
}
