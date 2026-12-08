package com.day0.survival.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface WaypointDao {
    @Query("SELECT * FROM waypoints ORDER BY createdAt DESC")
    fun all(): Flow<List<Waypoint>>
    @Query("SELECT * FROM waypoints ORDER BY createdAt DESC")
    suspend fun allNow(): List<Waypoint>
    @Insert suspend fun insert(w: Waypoint): Long
    @Update suspend fun update(w: Waypoint)
    @Delete suspend fun delete(w: Waypoint)
}

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY startedAt DESC")
    fun tracks(): Flow<List<Track>>
    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun track(id: Long): Track?
    @Insert suspend fun insertTrack(t: Track): Long
    @Update suspend fun updateTrack(t: Track)
    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteTrack(id: Long)
    @Insert suspend fun insertPoint(p: TrackPoint)
    @Query("SELECT * FROM track_points WHERE trackId = :id ORDER BY t ASC")
    suspend fun points(id: Long): List<TrackPoint>
    @Query("SELECT * FROM track_points WHERE trackId = :id ORDER BY t ASC")
    fun pointsFlow(id: Long): Flow<List<TrackPoint>>
    @Query("DELETE FROM track_points WHERE trackId = :id")
    suspend fun deletePoints(id: Long)
}

@Dao
interface InventoryDao {
    @Query("SELECT * FROM inventory ORDER BY category, name")
    fun all(): Flow<List<InventoryItem>>
    @Query("SELECT * FROM inventory")
    suspend fun allNow(): List<InventoryItem>
    @Query("SELECT * FROM inventory WHERE barcode = :code AND barcode != '' LIMIT 1")
    suspend fun byBarcode(code: String): InventoryItem?
    @Insert suspend fun insert(i: InventoryItem): Long
    @Update suspend fun update(i: InventoryItem)
    @Delete suspend fun delete(i: InventoryItem)
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY name")
    fun all(): Flow<List<Contact>>
    @Query("SELECT * FROM contacts WHERE notifyOnSos = 1")
    suspend fun sosContacts(): List<Contact>
    @Insert suspend fun insert(c: Contact): Long
    @Update suspend fun update(c: Contact)
    @Delete suspend fun delete(c: Contact)
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages ORDER BY ts DESC LIMIT 300")
    fun recent(): Flow<List<MessageEntity>>
    @Query("SELECT * FROM messages WHERE status = 'PENDING' AND channel = :channel ORDER BY ts ASC")
    suspend fun pending(channel: String): List<MessageEntity>
    @Insert suspend fun insert(m: MessageEntity): Long
    @Update suspend fun update(m: MessageEntity)
    @Query("DELETE FROM messages WHERE ts < :before")
    suspend fun prune(before: Long)
    @Query("DELETE FROM messages")
    suspend fun clear()
}

@Dao
interface NodeDao {
    @Query("SELECT * FROM mesh_nodes ORDER BY lastSeen DESC")
    fun all(): Flow<List<MeshNode>>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(n: MeshNode)
    @Query("DELETE FROM mesh_nodes")
    suspend fun clear()
}

@Dao
interface JournalDao {
    @Query("SELECT * FROM journal ORDER BY ts DESC LIMIT 1000")
    fun all(): Flow<List<JournalEntry>>
    @Insert suspend fun insert(j: JournalEntry): Long
    @Delete suspend fun delete(j: JournalEntry)
}

@Dao
interface VitalDao {
    @Query("SELECT * FROM vitals ORDER BY ts DESC LIMIT 500")
    fun all(): Flow<List<VitalEntry>>
    @Insert suspend fun insert(v: VitalEntry): Long
    @Delete suspend fun delete(v: VitalEntry)
}

@Dao
interface WeatherDao {
    @Query("SELECT * FROM weather_obs ORDER BY ts DESC LIMIT 200")
    fun recent(): Flow<List<WeatherObs>>
    @Query("SELECT * FROM weather_obs WHERE ts >= :since ORDER BY ts ASC")
    suspend fun since(since: Long): List<WeatherObs>
    @Query("SELECT * FROM weather_obs WHERE source = 'API' ORDER BY ts DESC LIMIT 1")
    suspend fun lastApi(): WeatherObs?
    @Insert suspend fun insert(w: WeatherObs): Long
    @Query("DELETE FROM weather_obs WHERE ts < :before")
    suspend fun prune(before: Long)
}

@Dao
interface ChecklistDao {
    @Query("SELECT * FROM checklist WHERE listId = :listId ORDER BY sort, id")
    fun items(listId: String): Flow<List<ChecklistItem>>
    @Query("SELECT COUNT(*) FROM checklist WHERE listId = :listId")
    suspend fun count(listId: String): Int
    @Insert suspend fun insert(c: ChecklistItem): Long
    @Insert suspend fun insertAll(list: List<ChecklistItem>)
    @Update suspend fun update(c: ChecklistItem)
    @Delete suspend fun delete(c: ChecklistItem)
    @Query("UPDATE checklist SET done = 0 WHERE listId = :listId")
    suspend fun reset(listId: String)
}

@Dao
interface VaultDao {
    @Query("SELECT * FROM vault ORDER BY title")
    fun all(): Flow<List<VaultNote>>
    @Insert suspend fun insert(v: VaultNote): Long
    @Update suspend fun update(v: VaultNote)
    @Delete suspend fun delete(v: VaultNote)
}

@Dao
interface PowerDao {
    @Query("SELECT * FROM power_samples WHERE ts >= :since ORDER BY ts ASC")
    suspend fun since(since: Long): List<PowerSample>
    @Query("SELECT * FROM power_samples WHERE ts >= :since ORDER BY ts ASC")
    fun sinceFlow(since: Long): Flow<List<PowerSample>>
    @Insert suspend fun insert(p: PowerSample)
    @Query("DELETE FROM power_samples WHERE ts < :before")
    suspend fun prune(before: Long)
}

@Dao
interface MedicalDao {
    @Query("SELECT * FROM medical_id WHERE id = 1")
    fun flow(): Flow<MedicalId?>
    @Query("SELECT * FROM medical_id WHERE id = 1")
    suspend fun now(): MedicalId?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun save(m: MedicalId)
}
