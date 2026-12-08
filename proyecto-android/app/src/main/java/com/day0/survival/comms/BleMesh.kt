package com.day0.survival.comms

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import com.day0.survival.core.Mode
import com.day0.survival.core.Perms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Malla BLE sin conexión: cada mensaje viaja como publicidad BLE de 24 bytes (no hace falta emparejar).
 * Alcance típico 30-100 m en exterior; con reenvío (TTL) se encadena de móvil a móvil.
 */
@SuppressLint("MissingPermission")
class BleMesh(private val context: Context, private val router: MeshRouter) : Transport {
    override val name = "BLE"
    override var running = false
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val adapter: BluetoothAdapter? = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null
    private var scanJob: Job? = null
    private var advJob: Job? = null

    private data class Item(val msg: MeshMessage, var left: Int)
    private val outbox = ArrayList<Item>()
    private var rr = 0
    private var onMs = 4_000L
    private var offMs = 8_000L

    private val advCb = object : AdvertiseCallback() {
        override fun onStartFailure(errorCode: Int) { router.setStatus(name, "Error de publicidad ($errorCode)") }
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val data = result.scanRecord?.getManufacturerSpecificData(BleCodec.COMPANY_ID) ?: return
            val m = BleCodec.decode(data) ?: return
            router.onIncoming(m, name, result.rssi)
        }
    }

    override fun configure(mode: Mode, sosActive: Boolean) {
        if (sosActive) { onMs = 10_000L; offMs = 1_000L } else { onMs = mode.bleScanOnMs; offMs = mode.bleScanOffMs }
    }

    override fun start() {
        if (running) return
        val ad = adapter
        if (ad == null || !ad.isEnabled) { router.setStatus(name, "Bluetooth apagado o no disponible"); return }
        if (!Perms.bleScan(context)) { router.setStatus(name, "Falta permiso de Bluetooth"); return }
        running = true
        advertiser = if (Perms.bleAdvertise(context)) ad.bluetoothLeAdvertiser else null
        scanner = ad.bluetoothLeScanner
        router.setStatus(name, "Activo")
        scanJob = scope.launch {
            while (isActive) {
                startScan()
                delay(onMs)
                stopScan()
                delay(offMs)
            }
        }
        advJob = scope.launch {
            while (isActive) {
                val item = synchronized(outbox) {
                    if (outbox.isEmpty()) null else {
                        if (rr >= outbox.size) rr = 0
                        val it = outbox[rr]
                        it.left -= 1
                        if (it.left <= 0) outbox.removeAt(rr) else rr++
                        it
                    }
                }
                if (item != null) advertiseOnce(item.msg) else stopAdv()
                delay(if (item != null) 2_200L else 1_500L)
            }
        }
    }

    private fun startScan() {
        try {
            val filter = ScanFilter.Builder()
                .setManufacturerData(BleCodec.COMPANY_ID, byteArrayOf(BleCodec.MAGIC.toByte()), byteArrayOf(0xFF.toByte()))
                .build()
            val st = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_BALANCED).build()
            scanner?.startScan(listOf(filter), st, scanCb)
        } catch (_: Exception) { }
    }

    private fun stopScan() {
        try { scanner?.stopScan(scanCb) } catch (_: Exception) { }
    }

    private fun advertiseOnce(m: MeshMessage) {
        val adv = advertiser ?: return
        try {
            adv.stopAdvertising(advCb)
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(false)
                .setTimeout(0)
                .build()
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addManufacturerData(BleCodec.COMPANY_ID, BleCodec.encode(m))
                .build()
            adv.startAdvertising(settings, data, advCb)
        } catch (_: Exception) { }
    }

    private fun stopAdv() {
        try { advertiser?.stopAdvertising(advCb) } catch (_: Exception) { }
    }

    override fun stop() {
        if (!running) return
        running = false
        scanJob?.cancel(); advJob?.cancel()
        stopScan(); stopAdv()
        synchronized(outbox) { outbox.clear() }
        router.setStatus(name, "Detenido")
    }

    override suspend fun send(msg: MeshMessage) {
        if (advertiser == null) return
        // SOS se repite más veces: la publicidad BLE no tiene confirmación de entrega
        val repeats = when (msg.type) { MsgType.SOS -> 8; MsgType.MSG -> 6; else -> 2 }
        synchronized(outbox) {
            outbox.removeAll { it.msg.nodeId == msg.nodeId && it.msg.type == msg.type && msg.type != MsgType.MSG }
            outbox.add(Item(msg, repeats))
            if (outbox.size > 12) outbox.removeAt(0)
        }
    }
}
