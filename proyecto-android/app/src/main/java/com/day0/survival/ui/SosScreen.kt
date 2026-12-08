package com.day0.survival.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.comms.MeshMessage
import com.day0.survival.comms.MsgType
import com.day0.survival.comms.QuickCodes
import com.day0.survival.comms.SosState
import com.day0.survival.core.Geo
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.delay

@Composable
fun SosScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val s by vm.settings.collectAsStateWithLifecycle()
    val st by app.sosState.collectAsStateWithLifecycle()
    val acks by app.sos.ackedBy.collectAsStateWithLifecycle()
    val sent by app.sos.sentCount.collectAsStateWithLifecycle()
    val pos by app.navigator.pos.collectAsStateWithLifecycle()
    val strobing by app.signals.strobing.collectAsStateWithLifecycle()
    val sound by app.signals.sirening.collectAsStateWithLifecycle()
    val flash by app.signals.screenFlash.collectAsStateWithLifecycle()
    val status by app.router.status.collectAsStateWithLifecycle()
    var confirmCancel by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    UseLocation("sos", 2000L, 0f)

    LaunchedEffect(holding) {
        if (holding) {
            val t0 = System.currentTimeMillis()
            while (holding) {
                progress = ((System.currentTimeMillis() - t0) / 2500f).coerceAtMost(1f)
                if (progress >= 1f) { app.sos.trigger("Botón SOS manual"); holding = false; break }
                delay(40)
            }
        } else progress = 0f
    }

    Box(Modifier.fillMaxSize()) {
        if (flash) Box(Modifier.fillMaxSize().background(Color.White))
        Page("SOS", { nav.back() }) {
            if (st == SosState.ACTIVE) {
                Panel("🆘 SOS ACTIVO", Color(0xFFFF1744)) {
                    Text("Difundiendo tu posición por todas las vías. Mensajes enviados: $sent", fontWeight = FontWeight.Bold)
                    if (acks.isNotEmpty()) Text("✅ Acuse de recibo de: ${acks.joinToString()}", color = Color(0xFF4CAF50))
                    else Hint("Aún sin acuse de recibo. Sigue difundiendo.")
                    Small("Cancelar SOS") { confirmCancel = true }
                }
            } else {
                Panel("Activar SOS") {
                    Text("Mantén pulsado 2,5 segundos. Envía tu posición por BLE, red local, LoRa (si hay nodo), SMS a tus contactos y aviso web en cuanto haya cobertura.", fontSize = 13.sp)
                    Box(
                        Modifier.fillMaxWidth().height(120.dp).background(Color(0xFFD32F2F), RoundedCornerShape(20.dp))
                            .pointerInput(Unit) { detectTapGestures(onPress = { holding = true; tryAwaitRelease(); holding = false }) },
                        contentAlignment = Alignment.Center
                    ) { Text("MANTÉN PARA SOS", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center) }
                    if (progress > 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Color.Red)
                }
            }

            Panel("Tu posición para dictar") {
                if (pos != null) {
                    Text(Geo.dd(pos!!.lat, pos!!.lon), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(Geo.dms(pos!!.lat, pos!!.lon), fontSize = 13.sp)
                    Text("UTM " + Geo.utm(pos!!.lat, pos!!.lon), fontSize = 13.sp)
                    Hint("Precisión ±${pos!!.accM.toInt()} m · ${pos!!.source}")
                } else Text("Sin posición. Busca cielo abierto.")
            }

            Panel("Señales físicas") {
                RowSpace {
                    Text("Linterna SOS (Morse)", modifier = Modifier.weight(1f))
                    Switch(checked = strobing, onCheckedChange = { if (it) app.signals.startStrobe() else app.signals.stopStrobe() })
                }
                RowSpace {
                    Text("Sirena (volumen máximo)", modifier = Modifier.weight(1f))
                    Switch(checked = sound, onCheckedChange = { if (it) app.signals.startSound("sirena") else app.signals.stopSound() })
                }
                RowSpace {
                    Small("Silbato ×3") { app.signals.stopSound(); app.signals.startSound("silbato") }
                    Small("Parar todo") { app.signals.stopAll() }
                }
                if (!app.signals.hasTorch) Hint("Este dispositivo no expone linterna: usa el flash de pantalla.")
                Hint("Señal internacional: 3 destellos/silbidos, pausa de 1 min, repetir.")
            }

            Panel("Mensaje rápido por la malla") {
                Hint("Se difunde por BLE, red local y LoRa (los transportes activos).")
                QuickCodes.map.forEach { (code, text) ->
                    Small(text, Modifier.fillMaxWidth()) {
                        vm.io {
                            val p = app.navigator.pos.value
                            app.router.broadcast(
                                MeshMessage(MsgType.MSG, s.nodeId, app.router.nextSeq(), 4, p?.lat ?: Double.NaN, p?.lon ?: Double.NaN,
                                    app.power.battery.value.pct, code, "", s.nodeName)
                            )
                        }
                    }
                }
            }

            Panel("Estado de canales") {
                status.forEach { (k, v) -> Kv(k, v) }
                if (status.isEmpty()) Hint("La vigilancia en segundo plano está parada: actívala en el Panel.")
            }

            Panel("Texto del SOS") {
                Field(s.sosMessage, { v -> vm.update { it.copy(sosMessage = v.take(60)) } }, "Mensaje (máx. 60)")
                RowSpace { Text("Usar linterna", Modifier.weight(1f)); Switch(s.sosStrobe, { v -> vm.update { it.copy(sosStrobe = v) } }) }
                RowSpace { Text("Usar sirena", Modifier.weight(1f)); Switch(s.sosSiren, { v -> vm.update { it.copy(sosSiren = v) } }) }
            }
            Gap(20)
        }
    }
    if (confirmCancel) Confirm("Cancelar SOS", "¿Seguro? Se avisará por la malla de que estás bien.", {
        confirmCancel = false; app.sos.cancel()
    }, { confirmCancel = false })
}
