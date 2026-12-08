package com.day0.survival.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Fmt
import com.day0.survival.data.Cat
import com.day0.survival.data.InventoryItem
import com.day0.survival.data.Presets
import com.day0.survival.data.Supplies
import com.day0.survival.vm.MainViewModel
import java.util.Locale

@Composable
fun ResourcesScreen(vm: MainViewModel, nav: NavState) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val inv by vm.inventory.collectAsStateWithLifecycle()
    val now by rememberNow(30_000L)
    var tab by remember { mutableStateOf("Inventario") }

    var editId by remember { mutableStateOf(0L) }
    var name by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf(Cat.COMIDA) }
    var qty by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("ud") }
    var expiry by remember { mutableStateOf("") }
    var daily by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var liters by remember { mutableStateOf("") }
    var minQty by remember { mutableStateOf("") }
    var loc by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Todas") }
    var listId by remember { mutableStateOf("gobag") }
    var customCheck by remember { mutableStateOf("") }
    var horizon by remember { mutableStateOf("30") }
    var barcode by remember { mutableStateOf("") }
    var showForm by remember { mutableStateOf(false) }

    fun clearForm() { editId = 0; name = ""; qty = ""; unit = "ud"; expiry = ""; daily = ""; kcal = ""; liters = ""; minQty = ""; loc = ""; barcode = "" }
    fun load(i: InventoryItem) {
        editId = i.id; name = i.name; cat = i.category; qty = i.qty.toString(); unit = i.unit
        expiry = if (i.expiry > 0) Fmt.date(i.expiry) else ""; daily = if (i.dailyPerPerson > 0) i.dailyPerPerson.toString() else ""
        kcal = if (i.kcalPerUnit > 0) i.kcalPerUnit.toString() else ""; liters = if (i.litersPerUnit > 0) i.litersPerUnit.toString() else ""
        minQty = if (i.minQty > 0) i.minQty.toString() else ""; loc = i.location; barcode = i.barcode; showForm = true
    }

    Page("Recursos", { nav.back() }) {
        Chips(listOf("Inventario", "Autonomía", "Listas", "Plantillas"), tab) { tab = it }

        if (tab == "Inventario") {
            Small(if (showForm) "Ocultar formulario" else "➕ Nuevo artículo", Modifier.fillMaxWidth()) { showForm = !showForm; if (!showForm) clearForm() }
            if (showForm) Panel(if (editId == 0L) "Nuevo artículo" else "Editar artículo") {
                Field(name, { name = it }, "Nombre")
                Chips(Cat.all, cat) { cat = it }
                Field(qty, { qty = it }, "Cantidad", number = true)
                Field(unit, { unit = it }, "Unidad (ud, kg, L…)")
                Field(expiry, { expiry = it }, "Caducidad (dd/mm/aaaa) — vacío si no caduca")
                Field(minQty, { minQty = it }, "Alerta si baja de…", number = true)
                if (cat == Cat.AGUA) Field(liters, { liters = it }, "Litros por unidad", number = true)
                if (cat == Cat.COMIDA) Field(kcal, { kcal = it }, "kcal por unidad", number = true)
                Field(daily, { daily = it }, "Consumo por persona y día (unidades)", number = true)
                Field(loc, { loc = it }, "Ubicación (almacén, mochila…)")
                Big(if (editId == 0L) "Guardar" else "Actualizar") {
                    if (name.isNotBlank()) {
                        vm.saveItem(InventoryItem(
                            id = editId, name = name.trim(), category = cat, qty = qty.toDoubleOrNull() ?: 0.0, unit = unit.ifBlank { "ud" },
                            expiry = Fmt.parseDate(expiry), dailyPerPerson = daily.toDoubleOrNull() ?: 0.0, kcalPerUnit = kcal.toDoubleOrNull() ?: 0.0,
                            litersPerUnit = liters.toDoubleOrNull() ?: 0.0, minQty = minQty.toDoubleOrNull() ?: 0.0, location = loc, barcode = barcode
                        ))
                        clearForm(); showForm = false
                    }
                }
                Hint("Para escanear códigos de barras usa Más → Escáner.")
            }
            Chips(listOf("Todas") + Cat.all, filter) { filter = it }
            val list = if (filter == "Todas") inv else inv.filter { it.category == filter }
            if (list.isEmpty()) Hint("Sin artículos. Usa «Plantillas» para empezar rápido.")
            list.forEach { i ->
                val expired = i.expiry in 1 until now
                val soon = i.expiry >= now && i.expiry - now < 30L * 86_400_000L
                Panel(i.name, if (expired) Color(0xFFFF5252) else if (soon || (i.minQty > 0 && i.qty < i.minQty)) Color(0xFFFFB300) else null) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(String.format(Locale.US, "%.2f %s", i.qty, i.unit).replace(".00", ""), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Small("−") { vm.saveItem(i.copy(qty = (i.qty - 1).coerceAtLeast(0.0))) }
                        Small("+") { vm.saveItem(i.copy(qty = i.qty + 1)) }
                    }
                    Hint(i.category + (if (i.location.isNotBlank()) " · " + i.location else "") +
                        (if (i.expiry > 0) " · caduca " + Fmt.date(i.expiry) + (if (expired) " (CADUCADO)" else "") else ""))
                    RowSpace { Small("Editar") { load(i) }; Small("Borrar") { vm.deleteItem(i) } }
                }
            }
        }

        if (tab == "Autonomía") {
            val rep = Supplies.compute(inv, s, now)
            Panel("Personas y raciones") {
                Field(s.people.toString(), { v -> v.toIntOrNull()?.let { n -> vm.update { it.copy(people = n.coerceIn(1, 99)) } } }, "Personas", number = true)
                Field(s.waterLPerPersonDay.toString(), { v -> v.toFloatOrNull()?.let { n -> vm.update { it.copy(waterLPerPersonDay = n) } } }, "Litros de agua por persona y día", number = true)
                Field(s.kcalPerPersonDay.toString(), { v -> v.toIntOrNull()?.let { n -> vm.update { it.copy(kcalPerPersonDay = n) } } }, "kcal por persona y día", number = true)
                Hint("Mínimos de referencia: 3 L de agua/día (bebida + higiene básica) y ~2000 kcal/día por adulto.")
            }
            Panel("Autonomía actual") {
                Kv("Agua", String.format(Locale.US, "%.0f L → %s", rep.waterLiters, Fmt.days(rep.waterDays)))
                Kv("Comida", String.format(Locale.US, "%.0f kcal → %s", rep.foodKcal, Fmt.days(rep.foodDays)))
                Kv("Caducados", rep.expired.size.toString())
                Kv("Caducan en 30 d", rep.expiringSoon.size.toString())
            }
            Panel("Planificar horizonte") {
                Chips(listOf("3", "14", "30", "90", "365"), horizon) { horizon = it }
                val d = horizon.toInt()
                val needW = d * s.people * s.waterLPerPersonDay.toDouble()
                val needK = d.toDouble() * s.people * s.kcalPerPersonDay
                Kv("Agua necesaria", String.format(Locale.US, "%.0f L (faltan %.0f)", needW, (needW - rep.waterLiters).coerceAtLeast(0.0)))
                Kv("Calorías necesarias", String.format(Locale.US, "%.0f kcal (faltan %.0f)", needK, (needK - rep.foodKcal).coerceAtLeast(0.0)))
                LinearProgressIndicator(progress = { if (needK <= 0) 0f else (rep.foodKcal / needK).toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                if (rep.foodKcal in 1.0..needK) {
                    val per = rep.foodKcal / (d.toDouble() * s.people)
                    Text(String.format(Locale.US, "Para llegar a %d días tendrías que racionar a ≈ %.0f kcal/persona/día.", d, per) +
                        if (per < 1200) " ⚠ Es inferior al mínimo seguro prolongado (~1200-1500 kcal): prioriza conseguir más comida/agua." else "", fontSize = 13.sp)
                }
            }
            if (rep.perItemDays.isNotEmpty()) Panel("Días por artículo (por consumo diario)") {
                rep.perItemDays.take(20).forEach { (i, d) -> Kv(i.name, Fmt.days(d), if (d < 3) Color(0xFFFF5252) else Color.Unspecified) }
            }
        }

        if (tab == "Listas") {
            Chips(Presets.checklistNames.values.toList(), Presets.checklistNames[listId] ?: "") { sel ->
                listId = Presets.checklistNames.entries.first { it.value == sel }.key
            }
            val items by vm.checklist(listId).collectAsStateWithLifecycle(initialValue = emptyList())
            val done = items.count { it.done }
            Panel("$done / ${items.size} completado") {
                LinearProgressIndicator(progress = { if (items.isEmpty()) 0f else done.toFloat() / items.size }, modifier = Modifier.fillMaxWidth())
                items.forEach { c ->
                    Row(Modifier.fillMaxWidth().clickable { vm.toggleCheck(c) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = c.done, onCheckedChange = { vm.toggleCheck(c) })
                        Text(c.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        if (c.custom) Small("✕") { vm.deleteCheck(c) }
                    }
                }
                Field(customCheck, { customCheck = it }, "Añadir elemento propio")
                RowSpace {
                    Small("Añadir") { if (customCheck.isNotBlank()) { vm.addCheck(listId, customCheck.trim()); customCheck = "" } }
                    Small("Desmarcar todo") { vm.resetChecks(listId) }
                }
            }
        }

        if (tab == "Plantillas") {
            Hint("Toca para añadir con cantidades y consumos típicos (editables después).")
            Presets.itemTemplates.forEach { t ->
                Small("➕ ${t.name} (${t.qty.toInt()} ${t.unit}) · ${t.category}", Modifier.fillMaxWidth()) {
                    val exp = if (t.shelfMonths > 0) System.currentTimeMillis() + t.shelfMonths * 30L * 86_400_000L else 0L
                    vm.saveItem(InventoryItem(name = t.name, category = t.category, qty = t.qty, unit = t.unit, expiry = exp,
                        dailyPerPerson = t.dailyPerPerson, kcalPerUnit = t.kcalPerUnit, litersPerUnit = t.litersPerUnit))
                }
            }
            Hint("La caducidad se rellena con una estimación de vida útil: corrígela con la fecha real del envase.")
        }
        Gap(12)
    }
}
