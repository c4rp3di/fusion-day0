package com.day0.survival.comms

import android.annotation.SuppressLint
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.day0.survival.core.Mode
import com.day0.survival.core.Perms
import com.day0.survival.core.Prefs
import com.day0.survival.data.Day0Db
import com.day0.survival.data.MessageEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class Snapshot(
    val lat: Double, val lon: Double, val accM: Float, val fixAgeMs: Long,
    val battery: Int, val sosActive: Boolean, val mode: Mode, val name: String
)

/**
 * "Señal fantasma": vigila de forma pasiva cualquier atisbo de cobertura (celular, Wi-Fi abierta, etc.)
 * y, en cuanto aparece, intenta enviar posición y estado: SMS a contactos (no necesita datos, solo
 * un instante de cobertura de voz/SMS) y/o un aviso HTTPS a una URL propia (p. ej. un tema de ntfy.sh).
 */
@SuppressLint("MissingPermission")
class GhostSignal(
    private val context: Context,
    private val db: Day0Db,
    private val prefs: Prefs,
    private val snapshot: () -> Snapshot
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    private val gate = Mutex()
    private var lastAttempt = 0L
    private var lastSeen = System.currentTimeMillis()
    private var started = false
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private var telCb: Any? = null

    val log = MutableStateFlow<List<String>>(emptyList())
    val lastWindow = MutableStateFlow(0L)

    private fun note(s: String) {
        val t = java.text.SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(java.util.Date())
        log.value = (listOf("$t  $s") + log.value).take(40)
    }

    fun start() {
        if (started) return
        started = true
        try {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { window("red disponible") }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {}
                override fun onLost(network: Network) { lastSeen = System.currentTimeMillis() }
            }
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
            netCb = cb
        } catch (_: Exception) { }
        try {
            val t = tm
            if (t != null && Perms.phoneState(context)) {
                if (Build.VERSION.SDK_INT >= 31) {
                    val cb = object : TelephonyCallback(), TelephonyCallback.ServiceStateListener {
                        override fun onServiceStateChanged(serviceState: ServiceState) {
                            if (serviceState.state == ServiceState.STATE_IN_SERVICE) window("cobertura celular")
                        }
                    }
                    t.registerTelephonyCallback(ContextCompat.getMainExecutor(context), cb)
                    telCb = cb
                } else {
                    @Suppress("DEPRECATION")
                    val l = object : PhoneStateListener() {
                        @Deprecated("legacy")
                        override fun onServiceStateChanged(serviceState: ServiceState?) {
                            if (serviceState?.state == ServiceState.STATE_IN_SERVICE) window("cobertura celular")
                        }
                    }
                    @Suppress("DEPRECATION")
                    t.listen(l, PhoneStateListener.LISTEN_SERVICE_STATE)
                    telCb = l
                }
            }
        } catch (_: Exception) { }
        note("Vigilancia de señal activada")
    }

    fun stop() {
        if (!started) return
        started = false
        try { netCb?.let { cm.unregisterNetworkCallback(it) } } catch (_: Exception) { }
        try {
            val t = tm
            val c = telCb
            if (t != null && c != null) {
                if (Build.VERSION.SDK_INT >= 31 && c is TelephonyCallback) t.unregisterTelephonyCallback(c)
                else if (c is PhoneStateListener) {
                    @Suppress("DEPRECATION")
                    t.listen(c, PhoneStateListener.LISTEN_NONE)
                }
            }
        } catch (_: Exception) { }
        netCb = null; telCb = null
    }

    /** Se invoca al detectar cualquier ventana de comunicación. */
    private fun window(reason: String) {
        val now = System.currentTimeMillis()
        val gap = now - lastSeen
        lastSeen = now
        lastWindow.value = now
        scope.launch {
            val s = prefs.current()
            if (!s.ghostEnabled) return@launch
            val snap = snapshot()
            val shouldSend = snap.sosActive ||
                (snap.mode == Mode.CRISIS || snap.mode == Mode.LARGO_PLAZO) && gap > 10 * 60_000L ||
                snap.mode == Mode.SENDERISMO && gap > 45 * 60_000L
            val hasPending = db.messages().pending("SMS").isNotEmpty()
            if (shouldSend || hasPending) attempt(reason, snap.sosActive)
        }
    }

    suspend fun attempt(reason: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!gate.tryLock()) return
        try {
            if (!force && now - lastAttempt < 120_000L) return
            lastAttempt = now
            val s = prefs.current()
            val snap = snapshot()
            note("Ventana detectada ($reason): enviando…")
            val text = buildMessage(snap, s.sosMessage)

            // 1) SMS a contactos con aviso SOS activo
            val contacts = db.contacts().sosContacts()
            var okSms = 0
            for (c in contacts) {
                val ok = SmsSender.send(context, c.phone, text)
                db.messages().insert(
                    MessageEntity(
                        direction = "OUT", channel = "SMS", type = if (snap.sosActive) "SOS" else "ESTADO",
                        peer = c.name, text = text, lat = snap.lat, lon = snap.lon,
                        status = if (ok) "SENT" else "PENDING"
                    )
                )
                if (ok) okSms++
            }
            if (contacts.isNotEmpty()) note("SMS: $okSms/${contacts.size} enviados")

            // 2) reintento de SMS pendientes antiguos (solo si este intento tuvo éxito)
            if (okSms > 0) {
                db.messages().pending("SMS").forEach { m ->
                    if (now - m.ts > 60_000L) db.messages().update(m.copy(status = "FAILED"))
                }
            }

            // 3) aviso HTTP/ntfy
            val url = s.webhookUrl.trim()
            if (url.startsWith("https://") || url.startsWith("http://")) {
                val ok = postWebhook(url, snap, text)
                db.messages().insert(
                    MessageEntity(direction = "OUT", channel = "WEBHOOK", type = "ESTADO", peer = url, text = text,
                        lat = snap.lat, lon = snap.lon, status = if (ok) "SENT" else "FAILED")
                )
                note(if (ok) "Webhook enviado" else "Webhook falló")
            }
        } catch (e: Exception) {
            note("Error: ${e.message}")
        } finally {
            gate.unlock()
        }
    }

    fun buildMessage(s: Snapshot, custom: String): String {
        val pos = if (s.lat.isNaN()) "posicion desconocida" else
            String.format(Locale.US, "%.5f,%.5f (+-%dm, hace %dmin) https://maps.google.com/?q=%.5f,%.5f",
                s.lat, s.lon, s.accM.toInt(), s.fixAgeMs / 60000L, s.lat, s.lon)
        val head = if (s.sosActive) "SOS Day0 ${s.name}" else "Day0 ${s.name} estado"
        val extra = if (s.sosActive) " ${custom.take(40)}" else ""
        return "$head:$extra $pos bat ${s.battery}%"
    }

    private fun postWebhook(url: String, s: Snapshot, text: String): Boolean = try {
        val j = JSONObject().apply {
            put("app", "Day0"); put("name", s.name); put("sos", s.sosActive); put("battery", s.battery)
            if (!s.lat.isNaN()) { put("lat", s.lat); put("lon", s.lon); put("acc", s.accM.toDouble()) }
            put("fixAgeMin", s.fixAgeMs / 60000L); put("ts", System.currentTimeMillis()); put("message", text)
        }
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 8000; c.readTimeout = 8000
        c.doOutput = true
        c.setRequestProperty("Content-Type", "application/json")
        c.setRequestProperty("Title", if (s.sosActive) "SOS Day0" else "Day0")
        c.setRequestProperty("Priority", if (s.sosActive) "urgent" else "default")
        c.outputStream.use { it.write(j.toString().toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        c.disconnect()
        code in 200..299
    } catch (_: Exception) { false }
}
