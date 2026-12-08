package com.day0.survival.comms

import com.day0.survival.core.Prefs
import com.day0.survival.data.Day0Db
import com.day0.survival.data.JournalEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class SosState { IDLE, COUNTDOWN, ACTIVE }

/**
 * Orquesta una emergencia: cuenta atrás cancelable (caída/inactividad/botón), difusión por todas las
 * mallas con posición actualizada, SMS/webhook en cuanto haya ventana, y señales físicas.
 */
class SosManager(
    private val db: Day0Db,
    private val prefs: Prefs,
    private val router: MeshRouter,
    private val ghost: GhostSignal,
    private val signals: Signals,
    private val snapshot: () -> Snapshot,
    private val nodeId: () -> Int,
    private val onStateChange: (SosState) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val state = MutableStateFlow(SosState.IDLE)
    val countdown = MutableStateFlow(0)
    val reason = MutableStateFlow("")
    val ackedBy = MutableStateFlow<List<String>>(emptyList())
    val sentCount = MutableStateFlow(0)
    private var job: Job? = null

    init {
        scope.launch {
            router.incoming.collect { m ->
                if (m.type == MsgType.ACK && state.value == SosState.ACTIVE) {
                    val who = if (m.name.isNotBlank()) m.name else m.nodeHex()
                    if (who !in ackedBy.value) ackedBy.value = ackedBy.value + who
                }
            }
        }
    }

    fun startCountdown(why: String, seconds: Int = 20) {
        if (state.value != SosState.IDLE) return
        reason.value = why
        state.value = SosState.COUNTDOWN
        onStateChange(SosState.COUNTDOWN)
        job?.cancel()
        job = scope.launch {
            var left = seconds
            while (left > 0 && state.value == SosState.COUNTDOWN) {
                countdown.value = left
                delay(1000)
                left--
            }
            if (state.value == SosState.COUNTDOWN) trigger(why)
        }
    }

    fun trigger(why: String) {
        if (state.value == SosState.ACTIVE) return
        reason.value = why
        ackedBy.value = emptyList()
        sentCount.value = 0
        state.value = SosState.ACTIVE
        onStateChange(SosState.ACTIVE)
        job?.cancel()
        job = scope.launch {
            val s = prefs.current()
            db.journal().insert(JournalEntry(type = "SOS", text = "SOS activado: $why", lat = snapshot().lat, lon = snapshot().lon))
            if (s.sosStrobe && signals.hasTorch) signals.startStrobe()
            if (s.sosSiren) signals.startSound("sirena")
            router.configure(s.mode, true)
            var round = 0
            while (isActive && state.value == SosState.ACTIVE) {
                val snap = snapshot()
                router.broadcast(
                    MeshMessage(
                        MsgType.SOS, nodeId(), router.nextSeq(), 5, snap.lat, snap.lon, snap.battery, 0,
                        s.sosMessage.take(60), s.nodeName
                    )
                )
                sentCount.value = sentCount.value + 1
                if (round % 3 == 0) ghost.attempt("SOS activo", force = true)
                round++
                delay(30_000L)
            }
        }
    }

    fun cancel() {
        val was = state.value
        job?.cancel()
        signals.stopAll()
        state.value = SosState.IDLE
        countdown.value = 0
        onStateChange(SosState.IDLE)
        if (was == SosState.ACTIVE) {
            scope.launch {
                db.journal().insert(JournalEntry(type = "SOS", text = "SOS cancelado"))
                val s = prefs.current()
                router.configure(s.mode, false)
                val snap = snapshot()
                router.broadcast(
                    MeshMessage(MsgType.MSG, nodeId(), router.nextSeq(), 3, snap.lat, snap.lon, snap.battery, 3, "", s.nodeName)
                )
            }
        }
    }

    /** Responde a un SOS ajeno para que sepa que se ha recibido. */
    suspend fun acknowledge(target: MeshMessage) {
        val s = prefs.current()
        val snap = snapshot()
        router.broadcast(
            MeshMessage(MsgType.ACK, nodeId(), router.nextSeq(), 3, snap.lat, snap.lon, snap.battery, 0,
                "ACK " + target.nodeHex().takeLast(3), s.nodeName)
        )
    }
}
