package com.day0.survival.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.day0.survival.Day0App
import com.day0.survival.core.Perms
import com.day0.survival.sensors.SensorProfile
import kotlinx.coroutines.delay

@Composable
fun UseLocation(owner: String, ms: Long = 3000L, dist: Float = 0f) {
    val ctx = LocalContext.current
    DisposableEffect(owner) {
        val app = Day0App.instance
        if (Perms.location(ctx)) app.location.request(owner, ms, dist)
        onDispose { app.location.release(owner) }
    }
}

@Composable
fun UseSensors(owner: String, profile: SensorProfile) {
    DisposableEffect(owner) {
        val app = Day0App.instance
        app.sensors.request(owner, profile)
        onDispose { app.sensors.release(owner) }
    }
}

/** Reloj que se actualiza cada [periodMs]. */
@Composable
fun rememberNow(periodMs: Long = 5000L): State<Long> {
    val st = remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(periodMs) {
        while (true) { delay(periodMs); st.value = System.currentTimeMillis() }
    }
    return st
}

fun shareText(ctx: android.content.Context, title: String, text: String) {
    try {
        val i = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_SUBJECT, title)
            putExtra(android.content.Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(android.content.Intent.createChooser(i, title).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) { }
}

fun parseLatLon(s: String): Pair<Double, Double>? {
    val parts = s.trim().replace(";", ",").split(Regex("[,\\s]+")).filter { it.isNotEmpty() }
    if (parts.size != 2) return null
    val la = parts[0].toDoubleOrNull() ?: return null
    val lo = parts[1].toDoubleOrNull() ?: return null
    if (la !in -90.0..90.0 || lo !in -180.0..180.0) return null
    return Pair(la, lo)
}
