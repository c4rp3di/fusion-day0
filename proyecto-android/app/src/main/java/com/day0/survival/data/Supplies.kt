package com.day0.survival.data

import com.day0.survival.core.Settings

object Cat {
    const val AGUA = "Agua"
    const val COMIDA = "Comida"
    const val MEDICO = "Médico"
    const val ENERGIA = "Energía"
    const val HERRAMIENTAS = "Herramientas"
    const val COMUNICACION = "Comunicación"
    const val HIGIENE = "Higiene"
    const val REFUGIO = "Refugio"
    const val DOCUMENTOS = "Documentos"
    const val OTROS = "Otros"
    val all = listOf(AGUA, COMIDA, MEDICO, ENERGIA, HERRAMIENTAS, COMUNICACION, HIGIENE, REFUGIO, DOCUMENTOS, OTROS)
}

data class SupplyReport(
    val waterLiters: Double,
    val waterDays: Double,
    val foodKcal: Double,
    val foodDays: Double,
    val expired: List<InventoryItem>,
    val expiringSoon: List<InventoryItem>,
    val lowStock: List<InventoryItem>,
    val perItemDays: List<Pair<InventoryItem, Double>>
) {
    fun summary(): String = buildString {
        append("agua ${fmt(waterDays)} d, comida ${fmt(foodDays)} d")
        if (expired.isNotEmpty()) append(", ${expired.size} caducados")
        if (expiringSoon.isNotEmpty()) append(", ${expiringSoon.size} caducan pronto")
    }
    private fun fmt(d: Double) = if (d.isInfinite() || d.isNaN()) "—" else String.format(java.util.Locale.US, "%.1f", d)
}

object Supplies {
    fun compute(items: List<InventoryItem>, s: Settings, now: Long = System.currentTimeMillis()): SupplyReport {
        val people = s.people.coerceAtLeast(1)
        val valid = items.filter { it.expiry == 0L || it.expiry >= now }
        val water = valid.filter { it.category == Cat.AGUA }.sumOf { it.qty * it.litersPerUnit }
        val kcal = valid.filter { it.category == Cat.COMIDA }.sumOf { it.qty * it.kcalPerUnit }
        val waterDays = if (water <= 0) 0.0 else water / (people * s.waterLPerPersonDay)
        val foodDays = if (kcal <= 0) 0.0 else kcal / (people * s.kcalPerPersonDay)
        val expired = items.filter { it.expiry in 1 until now }
        val soon = items.filter { it.expiry >= now && it.expiry - now < 30L * 86_400_000L }
        val low = items.filter { it.minQty > 0 && it.qty < it.minQty }
        val per = items.filter { it.dailyPerPerson > 0 }
            .map { it to it.qty / (it.dailyPerPerson * people) }
            .sortedBy { it.second }
        return SupplyReport(water, waterDays, kcal, foodDays, expired, soon, low, per)
    }
}
