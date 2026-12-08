package com.day0.survival.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.comms.MeshMessage
import com.day0.survival.comms.MsgType
import com.day0.survival.comms.QuickCodes
import com.day0.survival.core.Fmt
import com.day0.survival.core.Geo
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID

@SuppressLint("MissingPermission")
private fun scanMeshtastic(ctx: Context, onFound: (String, String) -> Unit): (() -> Unit)? {
    return try {
        val ad = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return null
        val sc = ad.bluetoothLeScanner ?: return null
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                onFound(result.device.address, result.device.name ?: "Nodo")
            }
        }
        val f = ScanFilter.Builder().setServiceUuid(ParcelUuid(UUID.fromString("6ba1b218-15a8-461f-9fa8-5dcae273eafd"))).build()
        sc.startScan(listOf(f), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        val stop: () -> Unit = { try { sc.stopScan(cb) } catch (_: Exception) { } }
        stop
    } catch (_: Exception) { null }
}

@Composable
fun CommsScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val status by app.router.status.collectAsStateWithLifecycle()
    val msgs by vm.messages.collectAsStateWithLifecycle()
    val nodes by vm.nodes.collectAsStateWithLifecycle()
    val pos by app.navigator.pos.collectAsStateWithLifecycle()
    val ghostLog by app.ghost.log.collectAsStateWithLifecycle()
    val lastWin by app.ghost.lastWindow.collectAsStateWithLifecycle()
    val mtConnected by app.lora.connected.collectAsStateWithLifecycle()
    val mtNodes by app.lora.mtNodes.collectAsStateWithLifecycle()
    val now by rememberNow(5000L)
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf("Estado") }
    var host by remember { mutableStateOf(s.meshtasticHost) }
    var webhook by remember { mutableStateOf(s.webhookUrl) }
    var text by remember { mutableStateOf("") }
    var found by remember { mutableStateOf(listOf<Pair<String, String>>()) }
    var scanning by remember { mutableStateOf(false) }

    Page("Comunicaciones", { nav.back() }) {
        Chips(listOf("Estado", "Mensajes", "Nodos", "LoRa", "Señal fantasma"), tab) { tab = it }

        if (tab == "Estado") {
            Panel("Transportes de malla") {
                status.forEach { (k, v) -> Kv(k, v) }
                if (status.isEmpty()) Hint("Vigilancia detenida: actívala desde el Panel.")
                RowSpace { Text("BLE (30-100 m, sin emparejar)", Modifier.weight(1f)); Switch(s.bleMesh, { v -> vm.update { it.copy(bleMesh = v) } }) }
                RowSpace { Text("Red local Wi-Fi/hotspot (UDP)", Modifier.weight(1f)); Switch(s.lanMesh, { v -> vm.update { it.copy(lanMesh = v) } }) }
                Hint("Cada móvil con Day0 actúa de repetidor para SOS y mensajes (hasta 5 saltos). Para Wi-Fi Direct/hotspot, conecta los móviles a la misma red o a un punto de acceso: la malla UDP funcionará sobre ella.")
            }
            Panel("Tu identidad en la malla") {
                Field(s.nodeName, { v -> vm.update { it.copy(nodeName = v.take(16)) } }, "Nombre visible")
                Kv("ID de nodo", String.format(java.util.Locale.US, "%08x", s.nodeId))
            }
        }

        if (tab == "Mensajes") {
            Panel("Enviar") {
                Hint("BLE solo transporta 7 caracteres + un código rápido; LAN y LoRa envían el texto completo.")
                Field(text, { text = it.take(120) }, "Mensaje")
                Big("Difundir mensaje") {
                    if (text.isNotBlank()) {
                        val t = text
                        text = ""
                        scope.launch {
                            val p = app.navigator.pos.value
                            app.router.broadcast(MeshMessage(MsgType.MSG, s.nodeId, app.router.nextSeq(), 4, p?.lat ?: Double.NaN, p?.lon ?: Double.NaN,
                                app.power.battery.value.pct, 0, t, s.nodeName))
                        }
                    }
                }
                Chips(QuickCodes.map.values.toList(), "") { sel ->
                    val code = QuickCodes.map.entries.first { it.value == sel }.key
                    scope.launch {
                        val p = app.navigator.pos.value
                        app.router.broadcast(MeshMessage(MsgType.MSG, s.nodeId, app.router.nextSeq(), 4, p?.lat ?: Double.NaN, p?.lon ?: Double.NaN,
                            app.power.battery.value.pct, code, "", s.nodeName))
                    }
                }
            }
            msgs.take(60).forEach { m ->
                Panel((if (m.direction == "IN") "⬇ " else "⬆ ") + m.channel + " · " + m.type + " · " + m.peer,
                    if (m.type == "SOS") Color(0xFFFF5252) else null) {
                    Text(m.text, fontSize = 14.sp)
                    if (!m.lat.isNaN()) {
                        Hint(Geo.dd(m.lat, m.lon) + (pos?.let { " · a " + Geo.fmtDist(Geo.distanceM(it.lat, it.lon, m.lat, m.lon)) } ?: ""))
                    }
                    Hint(Fmt.ago(m.ts, now) + " · " + m.status)
                    if (m.direction == "IN" && m.type == "SOS") Small("Enviar acuse de recibo") {
                        scope.launch { app.router.broadcast(MeshMessage(MsgType.ACK, s.nodeId, app.router.nextSeq(), 3, Double.NaN, Double.NaN, -1, 0, "ACK", s.nodeName)) }
                    }
                }
            }
            if (msgs.isEmpty()) Hint("Sin mensajes todavía.")
        }

        if (tab == "Nodos") {
            val self = pos
            Panel("Nodos de malla vistos (${nodes.size})") {
                nodes.forEach { n ->
                    Text((if (n.name.isNotBlank()) n.name else String.format(java.util.Locale.US, "%08x", n.nodeId)) + "  ·  " + n.channel, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    val extra = ArrayList<String>()
                    extra.add(Fmt.ago(n.lastSeen, now))
                    if (n.battery >= 0) extra.add("🔋${n.battery}%")
                    if (n.rssi != 0) extra.add("${n.rssi} dBm")
                    if (self != null && !n.lat.isNaN()) extra.add(Geo.fmtDist(Geo.distanceM(self.lat, self.lon, n.lat, n.lon)) + " " + Geo.cardinal(Geo.bearingDeg(self.lat, self.lon, n.lat, n.lon)))
                    Hint(extra.joinToString(" · "))
                }
                if (nodes.isEmpty()) Hint("Ningún otro nodo visto.")
            }
        }

        if (tab == "LoRa") {
            Panel("Puente Meshtastic (LoRa, km de alcance)") {
                Kv("Estado", if (mtConnected) "Conectado" else (status["LORA"] ?: "Sin configurar"), if (mtConnected) Color(0xFF4CAF50) else Color.Unspecified)
                Text("Day0 se conecta a un nodo Meshtastic por Wi-Fi/TCP o por Bluetooth, y envía/recibe mensajes de texto y SOS por la red LoRa.", fontSize = 13.sp)
                Field(host, { host = it }, "Nodo por TCP: IP o IP:puerto (ej. 192.168.4.1)")
                Small("Guardar y usar TCP") { vm.update { it.copy(meshtasticHost = host.trim(), meshtasticBleAddr = "") } }
                Small(if (scanning) "Buscando nodos BLE…" else "Buscar nodos por Bluetooth") {
                    if (!scanning) {
                        found = emptyList(); scanning = true
                        val stop = scanMeshtastic(ctx) { addr, name -> if (found.none { it.first == addr }) found = found + (addr to name) }
                        scope.launch { delay(9000); stop?.invoke(); scanning = false }
                    }
                }
                found.forEach { (addr, name) ->
                    Small("$name · $addr", Modifier.fillMaxWidth()) { vm.update { it.copy(meshtasticBleAddr = addr, meshtasticHost = "") } }
                }
                if (s.meshtasticBleAddr.isNotBlank()) Kv("Nodo BLE elegido", s.meshtasticBleAddr)
                Small("Desvincular nodo") { vm.update { it.copy(meshtasticBleAddr = "", meshtasticHost = "") }; host = "" }
                Hint("BLE: Android pedirá emparejar (PIN por defecto 123456). Un nodo solo admite un cliente BLE a la vez: cierra la app oficial de Meshtastic.")
            }
            if (mtNodes.isNotEmpty()) Panel("Nodos LoRa (${mtNodes.size})") {
                mtNodes.values.sortedByDescending { it.lastHeard }.take(30).forEach { n ->
                    Text((if (n.name.isNotBlank()) n.name else java.lang.Long.toHexString(n.num)), fontSize = 14.sp)
                    if (!n.lat.isNaN()) Hint(Geo.dd(n.lat, n.lon))
                }
            }
        }

        if (tab == "Señal fantasma") {
            Panel("Señal fantasma") {
                Text("Vigila pasivamente cualquier atisbo de cobertura (celular, Wi-Fi) y, si coincide con una emergencia, un modo de crisis o una larga ausencia de red, envía tu última posición y estado a tus contactos SOS (SMS) y a un aviso web opcional.", fontSize = 13.sp)
                RowSpace { Text("Activada", Modifier.weight(1f)); Switch(s.ghostEnabled, { v -> vm.update { it.copy(ghostEnabled = v) } }) }
                Kv("Última ventana de señal", Fmt.ago(lastWin, now))
                Field(webhook, { webhook = it }, "Aviso web (https://ntfy.sh/tu-tema, opcional)")
                Small("Guardar aviso web") { vm.update { it.copy(webhookUrl = webhook.trim()) } }
                Small("Probar ahora (enviará SMS a contactos SOS)") { scope.launch { app.ghost.attempt("prueba manual", force = true) } }
                Hint("Necesita permiso de SMS y de estado del teléfono, y contactos con «avisar en SOS» en Contactos y plan. El SMS solo requiere un instante de cobertura de voz.")
            }
            Panel("Registro") {
                ghostLog.take(15).forEach { Hint(it) }
                if (ghostLog.isEmpty()) Hint("Sin eventos.")
            }
        }
        Gap(12)
    }
}
