package com.day0.survival

import android.app.Application
import com.day0.survival.ai.AiAssistant
import com.day0.survival.ai.ModelStore
import com.day0.survival.comms.BleMesh
import com.day0.survival.comms.GhostSignal
import com.day0.survival.comms.LanMesh
import com.day0.survival.comms.MeshRouter
import com.day0.survival.comms.MeshtasticBridge
import com.day0.survival.comms.Signals
import com.day0.survival.comms.Snapshot
import com.day0.survival.comms.SosManager
import com.day0.survival.comms.SosState
import com.day0.survival.core.AlertEngine
import com.day0.survival.core.Notifier
import com.day0.survival.core.Prefs
import com.day0.survival.core.Settings
import com.day0.survival.data.ChecklistItem
import com.day0.survival.data.Day0Db
import com.day0.survival.data.Kb
import com.day0.survival.data.Presets
import com.day0.survival.sensors.AltitudeFusion
import com.day0.survival.sensors.LocationHub
import com.day0.survival.sensors.Navigator
import com.day0.survival.sensors.PowerMonitor
import com.day0.survival.sensors.SensorHub
import com.day0.survival.voice.Metronome
import com.day0.survival.voice.Speaker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Contenedor de dependencias manual (sin Hilt): todo vive mientras vive el proceso. */
class Day0App : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    lateinit var db: Day0Db
    lateinit var prefs: Prefs
    lateinit var sensors: SensorHub
    lateinit var location: LocationHub
    lateinit var navigator: Navigator
    lateinit var altitude: AltitudeFusion
    lateinit var power: PowerMonitor
    lateinit var models: ModelStore
    lateinit var ai: AiAssistant
    lateinit var router: MeshRouter
    lateinit var ble: BleMesh
    lateinit var lan: LanMesh
    lateinit var lora: MeshtasticBridge
    lateinit var ghost: GhostSignal
    lateinit var signals: Signals
    lateinit var sos: SosManager
    lateinit var alertEngine: AlertEngine
    lateinit var speaker: Speaker
    lateinit var metronome: Metronome
    lateinit var catalog: com.day0.survival.data.CatalogStore
    lateinit var catalogBuilder: com.day0.survival.data.CatalogBuilder
    lateinit var duke: com.day0.survival.data.DukeStore
    lateinit var library: com.day0.survival.data.LibraryStore

    val settings = MutableStateFlow(Settings())
    val sosState = MutableStateFlow(SosState.IDLE)

    override fun onCreate() {
        super.onCreate()
        instance = this
        Notifier.createChannels(this)
        db = Day0Db.create(this)
        prefs = Prefs(this)
        sensors = SensorHub(this)
        location = LocationHub(this)
        navigator = Navigator(location, sensors) { settings.value.stepLengthM }
        altitude = AltitudeFusion(location, sensors)
        power = PowerMonitor(this, db)
        models = ModelStore(this)
        ai = AiAssistant(this, models)
        signals = Signals(this)
        speaker = Speaker(this)
        metronome = Metronome(this)
        alertEngine = AlertEngine(db)
        catalog = com.day0.survival.data.CatalogStore(this)
        catalogBuilder = com.day0.survival.data.CatalogBuilder(catalog, appScope)
        duke = com.day0.survival.data.DukeStore(this, catalog)
        library = com.day0.survival.data.LibraryStore(this)

        router = MeshRouter(db, appScope) { settings.value.nodeId }
        ble = BleMesh(this, router)
        lan = LanMesh(this, router) { settings.value.nodeName }
        lora = MeshtasticBridge(this, router, { settings.value.meshtasticHost }, { settings.value.meshtasticBleAddr }, { settings.value.nodeId })
        router.transports.addAll(listOf(ble, lan, lora))

        ghost = GhostSignal(this, db, prefs) { snapshot() }
        sos = SosManager(db, prefs, router, ghost, signals, { snapshot() }, { settings.value.nodeId }) { st ->
            sosState.value = st
        }

        Kb.load(this)
        appScope.launch {
            prefs.ensureNodeId()
            prefs.settings.collect { settings.value = it }
        }
        appScope.launch { seedChecklists() }
        power.start()
        navigator.start()
        altitude.start()
    }

    fun snapshot(): Snapshot {
        val p = navigator.pos.value
        val s = settings.value
        val batt = power.battery.value.pct
        val last = location.lastGoodFixAt
        return Snapshot(
            lat = p?.lat ?: s.lastLat, lon = p?.lon ?: s.lastLon, accM = p?.accM ?: 0f,
            fixAgeMs = if (p != null) System.currentTimeMillis() - p.t else if (s.lastFixTime > 0) System.currentTimeMillis() - s.lastFixTime else 0L,
            battery = batt, sosActive = sos.state.value == SosState.ACTIVE, mode = s.mode, name = s.nodeName
        ).let { if (last == 0L && p == null && s.lastLat.isNaN()) it.copy(lat = Double.NaN, lon = Double.NaN) else it }
    }

    private suspend fun seedChecklists() {
        for ((id, items) in Presets.checklists) {
            if (db.checklist().count(id) == 0) {
                db.checklist().insertAll(items.mapIndexed { idx, t -> ChecklistItem(listId = id, text = t, sort = idx) })
            }
        }
    }

    companion object {
        lateinit var instance: Day0App
            private set
    }
}
