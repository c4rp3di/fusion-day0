package com.day0.survival.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.day0.survival.core.Perms
import com.day0.survival.service.Day0Service
import com.day0.survival.vm.MainViewModel

@Composable
fun OnboardScreen(vm: MainViewModel, nav: NavState) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(vm.settings.value.nodeName) }
    var people by remember { mutableStateOf(vm.settings.value.people.toString()) }
    val basics = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }
    val extras = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    Page("Bienvenido a Day0", null) {
        Panel("Qué es") {
            Text("Day0 es una plataforma de conciencia situacional y supervivencia que funciona sin conexión: sensores, navegación, guías, IA local, inventario, salud y comunicaciones de emergencia por malla.")
            Hint("No sustituye a los servicios de emergencia ni a la formación. Úsala como apoyo.")
        }
        Panel("Tus datos básicos") {
            Field(name, { name = it }, "Tu nombre o indicativo (visible en la malla)")
            Field(people, { people = it.filter { c -> c.isDigit() }.take(2) }, "Personas a tu cargo (incluido tú)", number = true)
        }
        Panel("Permisos") {
            Text("Day0 necesita ubicación, Bluetooth y notificaciones para vigilar y comunicar. Cámara, micrófono y SMS son opcionales (visión, voz, aviso a contactos).")
            Big("Conceder permisos principales") { basics.launch(Perms.runtimeBasics()) }
            Small("Permisos opcionales (cámara, micrófono, SMS)") { extras.launch(Perms.runtimeExtras()) }
            Hint("Para vigilancia continua, en Ajustes puedes conceder ubicación «todo el tiempo» y excluir la app del ahorro de batería. En Xiaomi/HyperOS activa también «Inicio automático».")
        }
        Big("Empezar") {
            vm.update { it.copy(nodeName = name.ifBlank { "Day0" }.take(16), people = people.toIntOrNull()?.coerceAtLeast(1) ?: 1, onboarded = true) }
            if (Perms.location(ctx)) Day0Service.start(ctx)
            nav.go(Dest.HOME)
        }
    }
}
