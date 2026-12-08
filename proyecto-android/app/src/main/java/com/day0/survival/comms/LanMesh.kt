package com.day0.survival.comms

import android.content.Context
import android.net.wifi.WifiManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Malla por red local: UDP broadcast en cualquier Wi-Fi compartida, punto de acceso (hotspot)
 * o grupo Wi-Fi Direct. Sin internet. Permite texto completo y coordenadas con más detalle que BLE.
 */
class LanMesh(private val context: Context, private val router: MeshRouter, private val myName: () -> String) : Transport {
    override val name = "LAN"
    override var running = false
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var socket: DatagramSocket? = null
    private var job: Job? = null
    private var lock: WifiManager.MulticastLock? = null

    override fun start() {
        if (running) return
        running = true
        router.setStatus(name, "Escuchando en UDP $PORT")
        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            lock = wm?.createMulticastLock("day0-lan")?.also { it.setReferenceCounted(false); it.acquire() }
        } catch (_: Exception) { }
        job = scope.launch {
            while (isActive) {
                try {
                    val s = DatagramSocket(null)
                    s.reuseAddress = true
                    s.broadcast = true
                    s.soTimeout = 3000
                    s.bind(java.net.InetSocketAddress(PORT))
                    socket = s
                    val buf = ByteArray(2048)
                    while (isActive && running) {
                        try {
                            val p = DatagramPacket(buf, buf.size)
                            s.receive(p)
                            parse(String(p.data, 0, p.length, Charsets.UTF_8))?.let { router.onIncoming(it, name, 0) }
                        } catch (_: java.net.SocketTimeoutException) { }
                    }
                    s.close()
                } catch (e: Exception) {
                    router.setStatus(name, "Sin red local (${e.javaClass.simpleName})")
                    delay(10_000L)
                }
            }
        }
    }

    override fun stop() {
        if (!running) return
        running = false
        job?.cancel()
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        try { lock?.release() } catch (_: Exception) { }
        router.setStatus(name, "Detenido")
    }

    override suspend fun send(msg: MeshMessage) {
        val json = JSONObject().apply {
            put("v", 1); put("t", msg.type); put("id", msg.nodeId); put("s", msg.seq); put("ttl", msg.ttl)
            if (msg.hasPos) { put("la", msg.lat); put("lo", msg.lon) }
            put("b", msg.battery); put("c", msg.code); put("x", msg.text)
            put("n", if (msg.name.isNotBlank()) msg.name else myName())
        }.toString().toByteArray(Charsets.UTF_8)
        withContext(Dispatchers.IO) {
            val targets = HashSet<InetAddress>()
            try { targets.add(InetAddress.getByName("255.255.255.255")) } catch (_: Exception) { }
            try {
                val ifs = NetworkInterface.getNetworkInterfaces()
                while (ifs != null && ifs.hasMoreElements()) {
                    val ni = ifs.nextElement()
                    if (!ni.isUp || ni.isLoopback) continue
                    for (ia in ni.interfaceAddresses) ia.broadcast?.let { targets.add(it) }
                }
            } catch (_: Exception) { }
            val s = socket ?: DatagramSocket().also { it.broadcast = true }
            for (t in targets) {
                try { s.send(DatagramPacket(json, json.size, t, PORT)) } catch (_: Exception) { }
            }
            if (socket == null) s.close()
        }
    }

    private fun parse(text: String): MeshMessage? = try {
        val j = JSONObject(text)
        if (j.optInt("v") != 1) null else MeshMessage(
            type = j.optInt("t"), nodeId = j.optInt("id"), seq = j.optInt("s"), ttl = j.optInt("ttl"),
            lat = if (j.has("la")) j.optDouble("la") else Double.NaN,
            lon = if (j.has("lo")) j.optDouble("lo") else Double.NaN,
            battery = j.optInt("b", -1), code = j.optInt("c"), text = j.optString("x"), name = j.optString("n")
        )
    } catch (_: Exception) { null }

    companion object { const val PORT = 47474 }
}
