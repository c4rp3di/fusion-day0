package com.day0.survival.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "waypoints")
data class Waypoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val lat: Double,
    val lon: Double,
    val alt: Double = Double.NaN,
    val kind: String = "punto",
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "tracks")
data class Track(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val startedAt: Long = System.currentTimeMillis(),
    val endedAt: Long = 0L,
    val distanceM: Double = 0.0,
    val gainM: Double = 0.0,
    val lossM: Double = 0.0
)

@Entity(tableName = "track_points", indices = [Index("trackId")])
data class TrackPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val trackId: Long,
    val lat: Double,
    val lon: Double,
    val alt: Double,
    val t: Long,
    val acc: Float,
    val source: String = "GPS"
)

@Entity(tableName = "inventory")
data class InventoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val category: String,
    val qty: Double,
    val unit: String = "ud",
    /** Fecha de caducidad en epoch ms; 0 = sin caducidad. */
    val expiry: Long = 0L,
    /** Unidades consumidas por persona y día (0 = no se calcula autonomía). */
    val dailyPerPerson: Double = 0.0,
    /** Equivalente en kcal por unidad (solo comida). */
    val kcalPerUnit: Double = 0.0,
    /** Litros por unidad (solo agua). */
    val litersPerUnit: Double = 0.0,
    val barcode: String = "",
    val location: String = "",
    val minQty: Double = 0.0,
    val note: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "contacts")
data class Contact(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String,
    val relation: String = "",
    val notifyOnSos: Boolean = true,
    val note: String = ""
)

@Entity(tableName = "messages", indices = [Index("ts")])
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long = System.currentTimeMillis(),
    /** IN / OUT */
    val direction: String,
    /** BLE / LAN / MESHTASTIC / SMS / WEBHOOK */
    val channel: String,
    val type: String,
    val peer: String,
    val text: String,
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
    /** PENDING / SENT / FAILED / RECEIVED */
    val status: String = "PENDING"
)

@Entity(tableName = "mesh_nodes")
data class MeshNode(
    @PrimaryKey val nodeId: Long,
    val name: String = "",
    val lastSeen: Long = 0L,
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN,
    val battery: Int = -1,
    val rssi: Int = 0,
    val channel: String = ""
)

@Entity(tableName = "journal", indices = [Index("ts")])
data class JournalEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long = System.currentTimeMillis(),
    val type: String = "nota",
    val text: String,
    val lat: Double = Double.NaN,
    val lon: Double = Double.NaN
)

@Entity(tableName = "vitals")
data class VitalEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long = System.currentTimeMillis(),
    val patient: String,
    val hr: Int = 0,
    val tempC: Double = Double.NaN,
    val spo2: Int = 0,
    val resp: Int = 0,
    val bp: String = "",
    val note: String = ""
)

@Entity(tableName = "weather_obs", indices = [Index("ts")])
data class WeatherObs(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long = System.currentTimeMillis(),
    /** SENSOR / MANUAL / API */
    val source: String,
    val pressureHpa: Double = Double.NaN,
    val tempC: Double = Double.NaN,
    val humidity: Double = Double.NaN,
    val windKmh: Double = Double.NaN,
    val gustKmh: Double = Double.NaN,
    val clouds: Int = -1,
    val precipMm: Double = Double.NaN,
    val note: String = "",
    /** JSON bruto (API) para análisis offline */
    val raw: String = ""
)

@Entity(tableName = "checklist")
data class ChecklistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listId: String,
    val text: String,
    val done: Boolean = false,
    val custom: Boolean = false,
    val sort: Int = 0
)

@Entity(tableName = "vault")
data class VaultNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val iv: String,
    val cipher: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "power_samples", indices = [Index("ts")])
data class PowerSample(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val pct: Int,
    val charging: Boolean,
    val tempC: Double,
    val mode: String
)

@Entity(tableName = "medical_id")
data class MedicalId(
    @PrimaryKey val id: Int = 1,
    val name: String = "",
    val birth: String = "",
    val blood: String = "",
    val allergies: String = "",
    val conditions: String = "",
    val medications: String = "",
    val emergencyNote: String = "",
    val organDonor: Boolean = false
)
