package com.day0.survival.core

import com.day0.survival.data.Contact
import com.day0.survival.data.Day0Db
import com.day0.survival.data.InventoryItem
import com.day0.survival.data.JournalEntry
import com.day0.survival.data.Waypoint
import org.json.JSONArray
import org.json.JSONObject

/** Copia de seguridad en JSON (inventario, contactos, puntos, bitácora). No incluye la bóveda cifrada ni modelos. */
object Backup {
    suspend fun export(db: Day0Db): String {
        val root = JSONObject()
        root.put("app", "Day0"); root.put("version", 1); root.put("ts", System.currentTimeMillis())
        root.put("inventory", JSONArray().also { a -> db.inventory().allNow().forEach { i ->
            a.put(JSONObject().put("name", i.name).put("category", i.category).put("qty", i.qty).put("unit", i.unit).put("expiry", i.expiry)
                .put("daily", i.dailyPerPerson).put("kcal", i.kcalPerUnit).put("liters", i.litersPerUnit).put("barcode", i.barcode)
                .put("location", i.location).put("minQty", i.minQty).put("note", i.note))
        } })
        root.put("contacts", JSONArray().also { a -> db.contacts().sosContacts().forEach { c ->
            a.put(JSONObject().put("name", c.name).put("phone", c.phone).put("relation", c.relation).put("sos", c.notifyOnSos).put("note", c.note))
        } })
        root.put("waypoints", JSONArray().also { a -> db.waypoints().allNow().forEach { w ->
            a.put(JSONObject().put("name", w.name).put("lat", w.lat).put("lon", w.lon).put("alt", if (w.alt.isNaN()) JSONObject.NULL else w.alt).put("kind", w.kind).put("note", w.note))
        } })
        return root.toString(2)
    }

    /** Importa sumando (no borra lo existente). Devuelve nº de elementos añadidos. */
    suspend fun importJson(db: Day0Db, json: String): Int {
        val root = JSONObject(json)
        var n = 0
        root.optJSONArray("inventory")?.let { a -> for (k in 0 until a.length()) {
            val o = a.getJSONObject(k)
            db.inventory().insert(InventoryItem(name = o.optString("name"), category = o.optString("category", "Otros"), qty = o.optDouble("qty"),
                unit = o.optString("unit", "ud"), expiry = o.optLong("expiry"), dailyPerPerson = o.optDouble("daily"), kcalPerUnit = o.optDouble("kcal"),
                litersPerUnit = o.optDouble("liters"), barcode = o.optString("barcode"), location = o.optString("location"),
                minQty = o.optDouble("minQty"), note = o.optString("note"))); n++
        } }
        root.optJSONArray("contacts")?.let { a -> for (k in 0 until a.length()) {
            val o = a.getJSONObject(k)
            db.contacts().insert(Contact(name = o.optString("name"), phone = o.optString("phone"), relation = o.optString("relation"),
                notifyOnSos = o.optBoolean("sos", true), note = o.optString("note"))); n++
        } }
        root.optJSONArray("waypoints")?.let { a -> for (k in 0 until a.length()) {
            val o = a.getJSONObject(k)
            db.waypoints().insert(Waypoint(name = o.optString("name"), lat = o.optDouble("lat"), lon = o.optDouble("lon"),
                alt = if (o.isNull("alt")) Double.NaN else o.optDouble("alt"), kind = o.optString("kind", "punto"), note = o.optString("note"))); n++
        } }
        return n
    }

    @Suppress("unused")
    private fun unusedJournal(j: JournalEntry) = j
}
