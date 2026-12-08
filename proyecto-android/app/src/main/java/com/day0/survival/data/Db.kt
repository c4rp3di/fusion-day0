package com.day0.survival.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        Waypoint::class, Track::class, TrackPoint::class, InventoryItem::class, Contact::class,
        MessageEntity::class, MeshNode::class, JournalEntry::class, VitalEntry::class,
        WeatherObs::class, ChecklistItem::class, VaultNote::class, PowerSample::class, MedicalId::class
    ],
    version = 1,
    exportSchema = false
)
abstract class Day0Db : RoomDatabase() {
    abstract fun waypoints(): WaypointDao
    abstract fun tracks(): TrackDao
    abstract fun inventory(): InventoryDao
    abstract fun contacts(): ContactDao
    abstract fun messages(): MessageDao
    abstract fun nodes(): NodeDao
    abstract fun journal(): JournalDao
    abstract fun vitals(): VitalDao
    abstract fun weather(): WeatherDao
    abstract fun checklist(): ChecklistDao
    abstract fun vault(): VaultDao
    abstract fun power(): PowerDao
    abstract fun medical(): MedicalDao

    companion object {
        fun create(context: Context): Day0Db =
            Room.databaseBuilder(context.applicationContext, Day0Db::class.java, "day0.db")
                .fallbackToDestructiveMigration()
                .build()
    }
}
