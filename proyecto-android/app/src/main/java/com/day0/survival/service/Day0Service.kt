package com.day0.survival.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.day0.survival.Day0App
import com.day0.survival.comms.MeshMessage
import com.day0.survival.comms.MsgType
import com.day0.survival.comms.SosState
import com.day0.survival.core.AlertEngine
import com.day0.survival.core.Fmt
import com.day0.survival.core.Geo
import com.day0.survival.core.Mode
import com.day0.survival.core.Notifier
import com.day0.survival.core.Perms
import com.day0.survival.data.JournalEntry
import com.day0.survival.data.Track
import com.day0.survival.data.TrackPoint
import com.day0.survival.sensors.FallDetector
import com.day0.survival.sensors.SensorProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Servicio en primer plano: mantiene vivos sensores, GPS, malla, señal fantasma y alertas. */
class Day0Service : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var app: Day0App
    private var loops: Job? = null
    private var wake: PowerManager.WakeLock? = null
    private var fall: FallDetector? = null
    private var lastHello = 0L
    private var lastPrefsSave = 0L
    private var lastTrackLat = Double.NaN
    private var lastTrackLon = Double.NaN
    private var inactivityFired = false
    private var lastNotifText = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as Day0App
        running = true
    }

    private fun pendingAction(action: String): PendingIntent =
        PendingIntent.getService(
            this, action.hashCode(), Intent(this, Day0Service::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun goForeground(text: String) {
        val n = Notifier.serviceNotification(this, text, app.sos.state.value == SosState.ACTIVE, pendingAction(ACTION_SOS), pendingAction(ACTION_STOP))
        var type = 0
        if (Build.VERSION.SDK_INT >= 29) {
            if (Perms.location(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            if (Perms.bleScan(this) || Perms.bleConnect(this)) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        }
        if (Build.VERSION.SDK_INT >= 34) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        try {
            ServiceCompat.startForeground(this, Notifier.ID_SERVICE, n, type)
        } catch (e: Exception) {
            // Desde el arranque del sistema el tipo "location" no se permite: reintento sin él
            try {
                var t2 = 0
                if (Build.VERSION.SDK_INT >= 34) t2 = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                else if (Build.VERSION.SDK_INT >= 29) t2 = ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                ServiceCompat.startForeground(this, Notifier.ID_SERVICE, n, t2)
            } catch (_: Exception) { stopSelf() }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        goForeground("Iniciando…")
        when (intent?.action) {
            ACTION_STOP -> { shutdown(); return START_NOT_STICKY }
            ACTION_SOS -> app.sos.startCountdown("Botón SOS de la notificación", 5)
        }
        if (loops == null) startLoops()
        return START_STICKY
    }

    private fun startLoops() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "day0:service").also { it.setReferenceCounted(false) }
        } catch (_: Exception) { }

        fall = FallDetector { onFall() }
        val consumer: (Long, Float) -> Unit = { t, m -> fall?.onSample(t, m) }
        app.sensors.addAccelConsumer(consumer)
        app.power.start()
        app.navigator.start()
        app.altitude.start()
        app.ghost.start()

        // Reacciona a cambios de ajustes
        scope.launch {
            app.settings.collect { s ->
                val m = s.mode
                if (Perms.location(this@Day0Service)) app.location.request("service", m.gpsIntervalMs, m.gpsMinDistM)
                app.sensors.request("service", sensorProfile(s.mode, s.fallDetect))
                if (s.bleMesh) app.ble.start() else app.ble.stop()
                if (s.lanMesh) app.lan.start() else app.lan.stop()
                if (s.meshtasticHost.isNotBlank() || s.meshtasticBleAddr.isNotBlank()) app.lora.start() else app.lora.stop()
                app.router.configure(m, app.sos.state.value == SosState.ACTIVE)
                app.navigator.drEnabled = true
            }
        }
        // Mostrar notificación al entrar en cuenta atrás de SOS
        scope.launch {
            app.sos.state.collect { st ->
                when (st) {
                    SosState.COUNTDOWN -> Notifier.post(
                        this@Day0Service, Notifier.CH_SOS, Notifier.ID_SOS,
                        "¿Estás bien?", "${app.sos.reason.value}. Se activará el SOS si no cancelas.", "sos"
                    )
                    SosState.ACTIVE -> updateNotification(true)
                    SosState.IDLE -> { updateNotification(true); }
                }
            }
        }
        // SOS recibidos por la malla
        scope.launch {
            app.router.sosIncoming.collect { m ->
                val where = if (m.hasPos) " · " + Geo.dd(m.lat, m.lon) else ""
                Notifier.post(
                    this@Day0Service, Notifier.CH_SOS, 3000 + (m.nodeId and 0xFF),
                    "🆘 SOS de ${if (m.name.isNotBlank()) m.name else m.nodeHex()}", m.display() + where, "comms"
                )
            }
        }
        loops = scope.launch {
            var tick = 0
            while (isActive) {
                try { minuteTick(tick++) } catch (_: Exception) { }
                delay(60_000L)
            }
        }
    }

    private fun sensorProfile(mode: Mode, fallDetect: Boolean): SensorProfile = when (mode) {
        Mode.SENDERISMO -> SensorProfile(accelPeriodUs = 40_000, rotationPeriodUs = 100_000, pressure = app.sensors.hasPressure)
        Mode.NORMAL -> SensorProfile(accelPeriodUs = if (fallDetect) 60_000 else 200_000, pressure = app.sensors.hasPressure)
        Mode.CRISIS -> SensorProfile(accelPeriodUs = if (fallDetect) 100_000 else 500_000)
        Mode.LARGO_PLAZO -> SensorProfile(accelPeriodUs = if (fallDetect) 200_000 else 0)
    }

    private fun onFall() {
        if (!app.settings.value.fallDetect) return
        app.sos.startCountdown("Posible caída detectada", 30)
    }

    private suspend fun minuteTick(tick: Int) {
        val s = app.settings.value
        val now = System.currentTimeMillis()
        app.power.sample(s.mode)
        val pos = app.navigator.pos.value

        // Lectura de presión (si hay barómetro) cada 30 min para tendencias offline
        if (tick % 30 == 5 && app.sensors.hasPressure) {
            val pr = app.sensors.pressureHpa.value
            if (!pr.isNaN()) app.db.weather().insert(com.day0.survival.data.WeatherObs(source = "SENSOR", pressureHpa = pr.toDouble()))
        }

        // Guardar última posición para workers y reinicios
        if (pos != null && now - lastPrefsSave > 5 * 60_000L) {
            lastPrefsSave = now
            app.prefs.update { it.copy(lastLat = pos.lat, lastLon = pos.lon, lastFixTime = pos.t) }
            if (s.startLat.isNaN()) app.prefs.update { it.copy(startLat = pos.lat, startLon = pos.lon) }
        }

        // Track
        if (s.trackRecording && pos != null && s.currentTrackId > 0) recordTrackPoint(s.currentTrackId, pos.lat, pos.lon, pos.accM, pos.source)

        // Inactividad (solo senderismo)
        val stillMin = (now - app.sensors.lastMotionMs.value) / 60_000L
        if (s.mode == Mode.SENDERISMO) {
            if (stillMin >= s.inactivityMin && !inactivityFired && app.sos.state.value == SosState.IDLE) {
                inactivityFired = true
                app.sos.startCountdown("Sin movimiento durante $stillMin min", 60)
            }
            if (stillMin < 2) inactivityFired = false
        } else inactivityFired = false

        // Mensaje de presencia periódico por la malla
        val helloEvery = when (s.mode) { Mode.SENDERISMO -> 10; Mode.NORMAL -> 30; Mode.CRISIS -> 20; Mode.LARGO_PLAZO -> 60 } * 60_000L
        if (now - lastHello > helloEvery && app.router.anyRunning() && pos != null && (s.bleMesh || s.lanMesh)) {
            lastHello = now
            app.router.broadcast(
                MeshMessage(MsgType.POS, s.nodeId, app.router.nextSeq(), 0, pos.lat, pos.lon, app.power.battery.value.pct, 0, "", s.nodeName)
            )
        }

        // Alertas
        val gpsAge = if (app.location.lastGoodFixAt == 0L) Long.MAX_VALUE / 4 else now - app.location.lastGoodFixAt
        val list = app.alertEngine.evaluate(
            AlertEngine.Input(
                s, pos?.lat ?: Double.NaN, pos?.lon ?: Double.NaN, pos?.accM ?: 0f, gpsAge,
                app.power.battery.value.pct, app.power.battery.value.charging, stillMin,
                app.sos.state.value == SosState.ACTIVE
            )
        )
        app.alertEngine.fresh(list.filter { it.key != "sos" }).forEach {
            Notifier.post(this, Notifier.CH_ALERT, null, it.title, it.text)
        }
        updateNotification(false)
    }

    private suspend fun recordTrackPoint(trackId: Long, lat: Double, lon: Double, acc: Float, src: String) {
        if (!lastTrackLat.isNaN() && Geo.distanceM(lastTrackLat, lastTrackLon, lat, lon) < 8.0) return
        val alt = app.altitude.state.value.altM
        app.db.tracks().insertPoint(TrackPoint(trackId = trackId, lat = lat, lon = lon, alt = if (alt.isNaN()) 0.0 else alt, t = System.currentTimeMillis(), acc = acc, source = src))
        if (!lastTrackLat.isNaN()) {
            app.db.tracks().track(trackId)?.let {
                app.db.tracks().updateTrack(it.copy(distanceM = it.distanceM + Geo.distanceM(lastTrackLat, lastTrackLon, lat, lon),
                    gainM = app.altitude.state.value.gainM, lossM = app.altitude.state.value.lossM, endedAt = System.currentTimeMillis()))
            }
        }
        lastTrackLat = lat; lastTrackLon = lon
    }

    private fun updateNotification(force: Boolean) {
        val s = app.settings.value
        val b = app.power.battery.value
        val pos = app.navigator.pos.value
        val text = "${s.mode.emoji} ${s.mode.label} · 🔋${b.pct}% · " +
            (if (pos != null) "📍${pos.source} ±${pos.accM.toInt()}m" else "📍sin fix") +
            " · malla ${listOf(app.ble, app.lan, app.lora).count { it.running }}/3"
        if (!force && text == lastNotifText) return
        lastNotifText = text
        try {
            val n = Notifier.serviceNotification(this, text, app.sos.state.value == SosState.ACTIVE, pendingAction(ACTION_SOS), pendingAction(ACTION_STOP))
            (getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).notify(Notifier.ID_SERVICE, n)
        } catch (_: Exception) { }
    }

    private fun shutdown() {
        loops?.cancel(); loops = null
        app.ble.stop(); app.lan.stop(); app.lora.stop(); app.ghost.stop()
        app.location.release("service"); app.sensors.release("service")
        try { wake?.release() } catch (_: Exception) { }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_SOS = "com.day0.survival.SOS"
        const val ACTION_STOP = "com.day0.survival.STOP"
        @Volatile var running = false

        fun start(ctx: Context) {
            try { ContextCompat.startForegroundService(ctx, Intent(ctx, Day0Service::class.java)) } catch (_: Exception) { }
        }

        fun stop(ctx: Context) {
            ctx.startService(Intent(ctx, Day0Service::class.java).setAction(ACTION_STOP))
        }
    }
}
