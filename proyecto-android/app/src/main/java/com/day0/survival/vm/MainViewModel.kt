package com.day0.survival.vm

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.day0.survival.Day0App
import com.day0.survival.core.Settings
import com.day0.survival.data.ChecklistItem
import com.day0.survival.data.Contact
import com.day0.survival.data.InventoryItem
import com.day0.survival.data.JournalEntry
import com.day0.survival.data.MedicalId
import com.day0.survival.data.VitalEntry
import com.day0.survival.data.Waypoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** ViewModel compartido: expone el estado persistente como StateFlow y las acciones de escritura. */
class MainViewModel(application: Application) : AndroidViewModel(application) {
    val app: Day0App = application as Day0App
    private val db = app.db

    private fun <T> Flow<T>.state(init: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), init)

    val settings: StateFlow<Settings> = app.settings
    val waypoints = db.waypoints().all().state(emptyList())
    val tracks = db.tracks().tracks().state(emptyList())
    val inventory = db.inventory().all().state(emptyList())
    val contacts = db.contacts().all().state(emptyList())
    val messages = db.messages().recent().state(emptyList())
    val nodes = db.nodes().all().state(emptyList())
    val journal = db.journal().all().state(emptyList())
    val vitals = db.vitals().all().state(emptyList())
    val weather = db.weather().recent().state(emptyList())
    val vault = db.vault().all().state(emptyList())
    val medical = db.medical().flow().state(null)
    val powerSamples = db.power().sinceFlow(System.currentTimeMillis() - 24L * 3_600_000L).state(emptyList())

    fun checklist(id: String) = db.checklist().items(id)

    fun io(block: suspend () -> Unit) { viewModelScope.launch(Dispatchers.IO) { try { block() } catch (_: Exception) { } } }

    fun update(t: (Settings) -> Settings) = io { app.prefs.update(t) }

    fun addWaypoint(w: Waypoint) = io { db.waypoints().insert(w) }
    fun deleteWaypoint(w: Waypoint) = io { db.waypoints().delete(w) }

    fun saveItem(i: InventoryItem) = io { if (i.id == 0L) db.inventory().insert(i) else db.inventory().update(i.copy(updatedAt = System.currentTimeMillis())) }
    fun deleteItem(i: InventoryItem) = io { db.inventory().delete(i) }

    fun saveContact(c: Contact) = io { if (c.id == 0L) db.contacts().insert(c) else db.contacts().update(c) }
    fun deleteContact(c: Contact) = io { db.contacts().delete(c) }

    fun addJournal(text: String, type: String = "nota") = io {
        val p = app.navigator.pos.value
        db.journal().insert(JournalEntry(type = type, text = text, lat = p?.lat ?: Double.NaN, lon = p?.lon ?: Double.NaN))
    }
    fun deleteJournal(j: JournalEntry) = io { db.journal().delete(j) }

    fun addVital(v: VitalEntry) = io { db.vitals().insert(v) }
    fun deleteVital(v: VitalEntry) = io { db.vitals().delete(v) }

    fun saveMedical(m: MedicalId) = io { db.medical().save(m) }

    fun toggleCheck(c: ChecklistItem) = io { db.checklist().update(c.copy(done = !c.done)) }
    fun addCheck(listId: String, text: String) = io { db.checklist().insert(ChecklistItem(listId = listId, text = text, custom = true, sort = 999)) }
    fun deleteCheck(c: ChecklistItem) = io { db.checklist().delete(c) }
    fun resetChecks(listId: String) = io { db.checklist().reset(listId) }
}
