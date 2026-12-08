package com.day0.survival.comms

import com.day0.survival.core.Mode
import com.day0.survival.data.Day0Db
import com.day0.survival.data.MeshNode
import com.day0.survival.data.MessageEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

interface Transport {
    val name: String
    val running: Boolean
    fun start()
    fun stop()
    suspend fun send(msg: MeshMessage)
    /** Ajusta el ciclo de trabajo según el modo / SOS (true = continuo). */
    fun configure(mode: Mode, sosActive: Boolean) {}
}

/**
 * Enrutador de malla: recibe de cualquier transporte, desduplica, guarda, avisa y reenvía
 * (BLE ↔ LAN ↔ LoRa/Meshtastic) con TTL para no crear tormentas de mensajes.
 */
class MeshRouter(private val db: Day0Db, private val scope: CoroutineScope, private val nodeId: () -> Int) {
    val transports = ArrayList<Transport>()
    val incoming = MutableSharedFlow<MeshMessage>(extraBufferCapacity = 64)
    val sosIncoming = MutableSharedFlow<MeshMessage>(extraBufferCapacity = 16)
    val status = MutableStateFlow<Map<String, String>>(emptyMap())
    val lastRxMs = MutableStateFlow(0L)

    private val seq = AtomicInteger((System.currentTimeMillis() % 200).toInt())
    private val seen = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > 512
    }

    fun nextSeq(): Int = seq.incrementAndGet() and 0xFF

    fun setStatus(transport: String, text: String) {
        status.value = status.value.toMutableMap().also { it[transport] = text }
    }

    fun onIncoming(msg: MeshMessage, from: String, rssi: Int = 0) {
        if (msg.nodeId == nodeId()) return
        val now = System.currentTimeMillis()
        synchronized(seen) {
            val last = seen[msg.key]
            if (last != null && now - last < 10 * 60_000L) return
            seen[msg.key] = now
        }
        lastRxMs.value = now
        scope.launch {
            try {
                db.nodes().upsert(
                    MeshNode(
                        nodeId = msg.nodeId.toLong() and 0xFFFFFFFFL, name = msg.name, lastSeen = now,
                        lat = msg.lat, lon = msg.lon, battery = msg.battery, rssi = rssi, channel = from
                    )
                )
                if (msg.type != MsgType.HELLO && msg.type != MsgType.POS) {
                    db.messages().insert(
                        MessageEntity(
                            direction = "IN", channel = from, type = MsgType.label(msg.type),
                            peer = if (msg.name.isNotBlank()) msg.name else msg.nodeHex(),
                            text = msg.display(), lat = msg.lat, lon = msg.lon, status = "RECEIVED"
                        )
                    )
                }
            } catch (_: Exception) { }
            incoming.emit(msg)
            if (msg.type == MsgType.SOS) sosIncoming.emit(msg)
            // reenvío con TTL: solo SOS y mensajes (las posiciones no se retransmiten)
            if (msg.ttl > 0 && (msg.type == MsgType.SOS || msg.type == MsgType.MSG)) {
                val fwd = msg.copy(ttl = msg.ttl - 1)
                transports.filter { it.name != from && it.running }.forEach {
                    try { it.send(fwd) } catch (_: Exception) { }
                }
            }
        }
    }

    suspend fun broadcast(msg: MeshMessage) {
        synchronized(seen) { seen[msg.key] = System.currentTimeMillis() }
        for (t in transports) {
            if (!t.running) continue
            try {
                t.send(msg)
                db.messages().insert(
                    MessageEntity(
                        direction = "OUT", channel = t.name, type = MsgType.label(msg.type),
                        peer = "todos", text = msg.display(), lat = msg.lat, lon = msg.lon, status = "SENT"
                    )
                )
            } catch (_: Exception) { }
        }
    }

    fun configure(mode: Mode, sosActive: Boolean) {
        transports.forEach { try { it.configure(mode, sosActive) } catch (_: Exception) { } }
    }

    fun anyRunning(): Boolean = transports.any { it.running }
}
