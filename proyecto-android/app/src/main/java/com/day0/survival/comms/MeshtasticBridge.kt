package com.day0.survival.comms

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import com.day0.survival.core.Perms
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import kotlin.random.Random

/** Mensajes/posiciones recibidos de la malla LoRa (para mostrarlos en la pantalla de comunicaciones). */
data class MtNode(val num: Long, val name: String, val lat: Double, val lon: Double, val lastHeard: Long)

/**
 * Puente a un nodo Meshtastic (LoRa, alcance de km). Dos enlaces posibles con el nodo:
 *  - TCP (nodo con Wi-Fi o conectado a la misma red/hotspot), puerto 4403.
 *  - BLE GATT (nodo emparejado; Android pedirá el PIN, por defecto 123456).
 * Habla el protocolo de cliente de Meshtastic con un protobuf mínimo propio (sin SDK externo).
 */
@SuppressLint("MissingPermission")
class MeshtasticBridge(
    private val context: Context,
    private val router: MeshRouter,
    private val hostProvider: () -> String,
    private val bleAddrProvider: () -> String,
    private val nodeId: () -> Int
) : Transport {
    override val name = "LORA"
    override var running = false
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private var sock: Socket? = null
    private var out: OutputStream? = null
    private val writeLock = Mutex()
    val mtNodes = kotlinx.coroutines.flow.MutableStateFlow<Map<Long, MtNode>>(emptyMap())
    val connected = kotlinx.coroutines.flow.MutableStateFlow(false)
    @Volatile private var myNum = 0L

    // BLE
    private var gatt: BluetoothGatt? = null
    private var toRadio: BluetoothGattCharacteristic? = null
    private var fromRadio: BluetoothGattCharacteristic? = null
    private var pendingRead: CompletableDeferred<ByteArray?>? = null
    private var pendingWrite: CompletableDeferred<Boolean>? = null
    private val pumpLock = Mutex()
    private var bleReady: CompletableDeferred<Boolean>? = null

    override fun start() {
        if (running) return
        running = true
        job = scope.launch {
            var backoff = 5_000L
            while (isActive) {
                val host = hostProvider().trim()
                val ble = bleAddrProvider().trim()
                try {
                    when {
                        host.isNotEmpty() -> runTcp(host)
                        ble.isNotEmpty() -> runBle(ble)
                        else -> { router.setStatus(name, "Sin nodo configurado"); delay(15_000L); continue }
                    }
                    backoff = 5_000L
                } catch (e: Exception) {
                    router.setStatus(name, "Sin enlace: ${e.message ?: e.javaClass.simpleName}")
                }
                connected.value = false
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(120_000L)
            }
        }
    }

    override fun stop() {
        running = false
        job?.cancel()
        try { sock?.close() } catch (_: Exception) { }
        try { gatt?.close() } catch (_: Exception) { }
        sock = null; gatt = null; out = null
        connected.value = false
        router.setStatus(name, "Detenido")
    }

    // ---------------- TCP ----------------
    private suspend fun runTcp(hostSpec: String) {
        val host = hostSpec.substringBefore(':')
        val port = hostSpec.substringAfter(':', "4403").toIntOrNull() ?: 4403
        router.setStatus(name, "Conectando a $host:$port…")
        val s = Socket()
        s.connect(InetSocketAddress(host, port), 6000)
        s.tcpNoDelay = true
        s.soTimeout = 0
        sock = s
        out = s.getOutputStream()
        sendFrame(PbWriter().varint(3, Random.nextLong(1, 0xFFFFFF)).toByteArray()) // ToRadio.want_config_id
        connected.value = true
        router.setStatus(name, "Conectado (TCP $host)")
        val input = s.getInputStream()
        while (running && !s.isClosed) {
            val frame = readFrame(input) ?: break
            handleFromRadio(frame)
        }
        try { s.close() } catch (_: Exception) { }
        out = null
        throw IllegalStateException("conexión cerrada por el nodo")
    }

    private fun readFrame(i: InputStream): ByteArray? {
        var state = 0
        while (true) {
            val c = i.read()
            if (c < 0) return null
            when (state) {
                0 -> if (c == 0x94) state = 1
                1 -> state = if (c == 0xC3) 2 else if (c == 0x94) 1 else 0
                2 -> {
                    val c2 = i.read()
                    if (c2 < 0) return null
                    val len = (c shl 8) or c2
                    if (len > 512) { state = 0; continue }
                    val buf = ByteArray(len)
                    var off = 0
                    while (off < len) {
                        val n = i.read(buf, off, len - off)
                        if (n < 0) return null
                        off += n
                    }
                    return buf
                }
            }
        }
    }

    private suspend fun sendFrame(payload: ByteArray) {
        withContext(Dispatchers.IO) {
            writeLock.withLock {
                val o = out ?: return@withLock
                o.write(0x94); o.write(0xC3); o.write((payload.size shr 8) and 0xFF); o.write(payload.size and 0xFF)
                o.write(payload); o.flush()
            }
        }
    }

    // ---------------- BLE ----------------
    private val svcUuid = UUID.fromString("6ba1b218-15a8-461f-9fa8-5dcae273eafd")
    private val toRadioUuid = UUID.fromString("f75c76d2-129e-4dad-a1dd-7866844310e0")
    private val fromRadioUuid = UUID.fromString("2c55e69e-4993-11ed-b878-0242ac120002")
    private val fromNumUuid = UUID.fromString("ed9da18c-a800-4f66-a670-aa7547e34453")
    private val cccd = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val gattCb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.requestMtu(512)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connected.value = false
                bleReady?.complete(false)
            }
        }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { g.discoverServices() }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(svcUuid)
            toRadio = svc?.getCharacteristic(toRadioUuid)
            fromRadio = svc?.getCharacteristic(fromRadioUuid)
            val fromNum = svc?.getCharacteristic(fromNumUuid)
            if (toRadio == null || fromRadio == null) { bleReady?.complete(false); return }
            if (fromNum != null) {
                g.setCharacteristicNotification(fromNum, true)
                fromNum.getDescriptor(cccd)?.let {
                    @Suppress("DEPRECATION")
                    it.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    @Suppress("DEPRECATION")
                    g.writeDescriptor(it)
                }
            }
            bleReady?.complete(true)
        }
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingRead?.complete(if (status == BluetoothGatt.GATT_SUCCESS) c.value else null)
        }
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            pendingRead?.complete(if (status == BluetoothGatt.GATT_SUCCESS) value else null)
        }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) { pump() }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) { pump() }
    }

    private fun pump() {
        scope.launch {
            pumpLock.withLock {
                var guard = 0
                while (guard++ < 200) {
                    val g = gatt ?: break
                    val ch = fromRadio ?: break
                    val d = CompletableDeferred<ByteArray?>()
                    pendingRead = d
                    if (!g.readCharacteristic(ch)) break
                    val b = withTimeoutOrNull(4000) { d.await() } ?: break
                    if (b.isEmpty()) break
                    handleFromRadio(b)
                }
            }
        }
    }

    private suspend fun bleWrite(payload: ByteArray): Boolean {
        val g = gatt ?: return false
        val ch = toRadio ?: return false
        val d = CompletableDeferred<Boolean>()
        pendingWrite = d
        @Suppress("DEPRECATION")
        ch.value = payload
        ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        @Suppress("DEPRECATION")
        if (!g.writeCharacteristic(ch)) return false
        return withTimeoutOrNull(4000) { d.await() } ?: false
    }

    private suspend fun runBle(addr: String) {
        if (!Perms.bleConnect(context)) error("falta permiso de Bluetooth")
        val ad: BluetoothAdapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            ?: error("sin Bluetooth")
        if (!ad.isEnabled) error("Bluetooth apagado")
        router.setStatus(name, "Conectando BLE a $addr…")
        val dev = ad.getRemoteDevice(addr)
        bleReady = CompletableDeferred()
        gatt = dev.connectGatt(context, false, gattCb)
        val ok = withTimeoutOrNull(25_000L) { bleReady!!.await() } ?: false
        if (!ok) { try { gatt?.close() } catch (_: Exception) { }; gatt = null; error("no se pudo enlazar con el nodo BLE") }
        bleWrite(PbWriter().varint(3, Random.nextLong(1, 0xFFFFFF)).toByteArray())
        connected.value = true
        router.setStatus(name, "Conectado (BLE $addr)")
        pump()
        while (running && connected.value) delay(2_000L)
        try { gatt?.close() } catch (_: Exception) { }
        gatt = null
        throw IllegalStateException("enlace BLE perdido")
    }

    // ---------------- protocolo ----------------
    private fun handleFromRadio(b: ByteArray) {
        val r = PbReader(b)
        while (r.next()) {
            when (r.field) {
                2 -> if (r.wire == 2) handlePacket(r.data)
                3 -> if (r.wire == 2) { // MyNodeInfo
                    val m = PbReader(r.data)
                    while (m.next()) if (m.field == 1 && m.wire == 0) myNum = m.num
                }
                4 -> if (r.wire == 2) handleNodeInfo(r.data)
            }
        }
    }

    private fun handleNodeInfo(b: ByteArray) {
        val r = PbReader(b)
        var num = 0L; var name = ""; var lat = Double.NaN; var lon = Double.NaN; var heard = 0L
        while (r.next()) {
            when (r.field) {
                1 -> if (r.wire == 0) num = r.num
                2 -> if (r.wire == 2) {
                    val u = PbReader(r.data)
                    while (u.next()) if (u.field == 2 && u.wire == 2) name = String(u.data, Charsets.UTF_8)
                }
                3 -> if (r.wire == 2) {
                    val p = PbReader(r.data)
                    while (p.next()) {
                        if (p.field == 1 && p.wire == 5) lat = p.num.toInt() / 1e7
                        if (p.field == 2 && p.wire == 5) lon = p.num.toInt() / 1e7
                    }
                }
                5 -> if (r.wire == 5) heard = r.num and 0xFFFFFFFFL
            }
        }
        if (num != 0L) mtNodes.value = mtNodes.value + (num to MtNode(num, name, lat, lon, heard))
    }

    private fun handlePacket(b: ByteArray) {
        val r = PbReader(b)
        var from = 0L
        var id = 0L
        var port = 0
        var payload = ByteArray(0)
        while (r.next()) {
            when (r.field) {
                1 -> if (r.wire == 5) from = r.num and 0xFFFFFFFFL
                6 -> if (r.wire == 5) id = r.num and 0xFFFFFFFFL
                4 -> if (r.wire == 2) {
                    val d = PbReader(r.data)
                    while (d.next()) {
                        if (d.field == 1 && d.wire == 0) port = d.num.toInt()
                        if (d.field == 2 && d.wire == 2) payload = d.data
                    }
                }
            }
        }
        if (from == 0L || from == myNum) return
        when (port) {
            1 -> { // TEXT_MESSAGE_APP
                val text = String(payload, Charsets.UTF_8)
                val m = parseText(from, id, text)
                router.onIncoming(m, name, 0)
            }
            3 -> { // POSITION_APP
                val p = PbReader(payload)
                var la = Double.NaN; var lo = Double.NaN
                while (p.next()) {
                    if (p.field == 1 && p.wire == 5) la = p.num.toInt() / 1e7
                    if (p.field == 2 && p.wire == 5) lo = p.num.toInt() / 1e7
                }
                if (!la.isNaN() && !lo.isNaN()) {
                    val cur = mtNodes.value[from]
                    mtNodes.value = mtNodes.value + (from to MtNode(from, cur?.name ?: "", la, lo, System.currentTimeMillis() / 1000))
                    router.onIncoming(
                        MeshMessage(MsgType.POS, from.toInt(), (id and 0xFF).toInt(), 0, la, lo, -1, 0, "", cur?.name ?: ""),
                        name, 0
                    )
                }
            }
        }
    }

    /** Los SOS de Day0 viajan como texto con prefijo "SOS" y coordenadas "@lat,lon". */
    private fun parseText(from: Long, id: Long, text: String): MeshMessage {
        val isSos = text.startsWith("SOS") || text.startsWith("🆘")
        var lat = Double.NaN; var lon = Double.NaN
        val at = text.indexOf('@')
        var clean = text
        if (at >= 0) {
            val coords = text.substring(at + 1).trim().split(Regex("[,\\s]+"))
            if (coords.size >= 2) {
                lat = coords[0].toDoubleOrNull() ?: Double.NaN
                lon = coords[1].toDoubleOrNull() ?: Double.NaN
                clean = text.substring(0, at).trim()
            }
        }
        val nm = mtNodes.value[from]?.name ?: ""
        return MeshMessage(
            if (isSos) MsgType.SOS else MsgType.MSG, from.toInt(), (id and 0xFF).toInt(), 2,
            lat, lon, -1, 0, clean, nm
        )
    }

    override suspend fun send(msg: MeshMessage) {
        if (!connected.value) return
        val text = buildString {
            if (msg.type == MsgType.SOS) append("SOS ")
            append(msg.display())
            if (msg.hasPos) append(String.format(java.util.Locale.US, " @%.5f,%.5f", msg.lat, msg.lon))
        }
        val data = PbWriter().varint(1, 1).bytes(2, text.toByteArray(Charsets.UTF_8))
        val packet = PbWriter()
            .fixed32(2, -1) // to = broadcast 0xFFFFFFFF
            .message(4, data)
            .fixed32(6, Random.nextInt())
            .varint(9, 3)
        val toRadioMsg = PbWriter().message(1, packet).toByteArray()
        if (out != null) sendFrame(toRadioMsg) else bleWrite(toRadioMsg)
    }
}
