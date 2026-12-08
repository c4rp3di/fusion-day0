package com.day0.survival.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Backup
import com.day0.survival.core.Perms
import com.day0.survival.service.Day0Service
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun SettingsScreen(vm: MainViewModel, nav: NavState) {
    val ctx = LocalContext.current
    val app = vm.app
    val s by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) }
    var msg by remember { mutableStateOf("") }

    val basics = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val extras = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val bg = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            try {
                val json = Backup.export(app.db)
                withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } }
                msg = "Copia guardada."
            } catch (e: Exception) { msg = "Error: ${e.message}" }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            try {
                val json = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "" }
                val n = Backup.importJson(app.db, json)
                msg = "Importados $n elementos."
            } catch (e: Exception) { msg = "Error: ${e.message}" }
        }
    }

    val tickRead = tick
    fun st(ok: Boolean): String = if (ok && tickRead >= 0) "✅" else "❌"

    Page("Ajustes", { nav.back() }) {
        Panel("Permisos") {
            Kv("Ubicación", st(Perms.location(ctx)))
            Kv("Ubicación en segundo plano", st(Perms.backgroundLocation(ctx)))
            Kv("Bluetooth (malla)", st(Perms.bleScan(ctx) && Perms.bleAdvertise(ctx) && Perms.bleConnect(ctx)))
            Kv("Notificaciones", st(Perms.notifications(ctx)))
            Kv("Cámara", st(Perms.camera(ctx)))
            Kv("Micrófono", st(Perms.mic(ctx)))
            Kv("SMS (señal fantasma)", st(Perms.sms(ctx)))
            Kv("Estado del teléfono", st(Perms.phoneState(ctx)))
            Small("Permisos principales", Modifier.fillMaxWidthCompat()) { basics.launch(Perms.runtimeBasics()) }
            Small("Cámara, micrófono, SMS y teléfono", Modifier.fillMaxWidthCompat()) { extras.launch(Perms.runtimeExtras()) }
            if (android.os.Build.VERSION.SDK_INT >= 29) Small("Ubicación «todo el tiempo»", Modifier.fillMaxWidthCompat()) {
                if (Perms.location(ctx)) bg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                else basics.launch(Perms.runtimeBasics())
            }
            Small("Ajustes de la aplicación", Modifier.fillMaxWidthCompat()) {
                try { ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
            }
        }

        Panel("General") {
            RowSpace { Text("Vigilancia al iniciar y tras reiniciar", Modifier.weight(1f)); Switch(s.autoStartService, { v -> vm.update { it.copy(autoStartService = v) } }) }
            RowSpace { Text("Tema rojo nocturno", Modifier.weight(1f)); Switch(s.redTheme, { v -> vm.update { it.copy(redTheme = v) } }) }
            RowSpace { Text("Voz en guías", Modifier.weight(1f)); Switch(s.ttsEnabled, { v -> vm.update { it.copy(ttsEnabled = v) } }) }
            RowSpace { Text("Detección de caídas", Modifier.weight(1f)); Switch(s.fallDetect, { v -> vm.update { it.copy(fallDetect = v) } }) }
            Text("Minutos sin moverse antes de preguntar (modo Senderismo)", fontSize = 13.sp)
            Chips(listOf("15", "30", "45", "60", "90"), s.inactivityMin.toString()) { v -> vm.update { it.copy(inactivityMin = v.toInt()) } }
            Field(String.format(Locale.US, "%.2f", s.stepLengthM), { v -> v.replace(',', '.').toFloatOrNull()?.let { f -> vm.update { it.copy(stepLengthM = f.coerceIn(0.3f, 1.4f)) } } }, "Longitud de paso (m)", number = true)
            Small("Restablecer punto de inicio") { vm.update { it.copy(startLat = Double.NaN, startLon = Double.NaN) } }
            RowSpace {
                Small("Iniciar servicio") { Day0Service.start(ctx) }
                Small("Detener servicio") { Day0Service.stop(ctx) }
            }
        }

        Panel("Copia de seguridad") {
            Hint("Inventario, contactos y puntos en JSON. La bóveda cifrada no se exporta.")
            Small("Exportar copia") { export.launch("day0-backup.json") }
            Small("Importar copia (suma a lo existente)") { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
            if (msg.isNotEmpty()) Hint(msg)
        }

        Panel("Acerca de") {
            Text("Day0 1.0 · plataforma offline de conciencia situacional y supervivencia.", fontSize = 13.sp)
            Text("Sensores, GPS+inercial, altímetro híbrido, guías offline con búsqueda, IA local (MediaPipe/llama.cpp), malla BLE/LAN/LoRa, señal fantasma, inventario y salud.", fontSize = 12.sp, color = Color(0xFF9AA5B1))
            Hint("No sustituye a los servicios de emergencia, a la formación ni al criterio profesional.")
        }
        Gap(16)
    }
}

private fun Modifier.fillMaxWidthCompat(): Modifier = this.then(Modifier.fillMaxWidth())
