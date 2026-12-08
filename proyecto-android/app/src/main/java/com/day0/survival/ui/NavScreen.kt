package com.day0.survival.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.core.Astro
import com.day0.survival.core.Fmt
import com.day0.survival.core.Geo
import com.day0.survival.data.Track
import com.day0.survival.data.TrackPoint
import com.day0.survival.data.Waypoint
import com.day0.survival.sensors.SensorProfile
import com.day0.survival.vm.MainViewModel
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CompassDial(headingDeg: Float, targetRelDeg: Float?, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onSurface
    val gray = MaterialTheme.colorScheme.outline
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = minOf(size.width, size.height) / 2 - 12f
        drawCircle(gray, r, c, style = Stroke(3f))
        rotate(-headingDeg, c) {
            for (i in 0 until 72) {
                val a = Math.toRadians(i * 5.0)
                val len = if (i % 9 == 0) 28f else if (i % 3 == 0) 16f else 9f
                drawLine(
                    if (i == 0) Color.Red else ink,
                    Offset(c.x + (r - len) * sin(a).toFloat(), c.y - (r - len) * cos(a).toFloat()),
                    Offset(c.x + r * sin(a).toFloat(), c.y - r * cos(a).toFloat()), 3f
                )
            }
            val p = android.graphics.Paint().apply { textSize = 44f; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true }
            listOf("N" to 0.0, "E" to 90.0, "S" to 180.0, "O" to 270.0).forEach { (t, deg) ->
                val a = Math.toRadians(deg)
                p.color = if (t == "N") android.graphics.Color.RED else ink.toArgb()
                val rr = r - 62f
                drawContext.canvas.nativeCanvas.drawText(t, c.x + rr * sin(a).toFloat(), c.y - rr * cos(a).toFloat() + 15f, p)
            }
        }
        // marca fija "rumbo" arriba
        drawLine(primary, Offset(c.x, c.y - r - 8f), Offset(c.x, c.y - r + 40f), 8f)
        if (targetRelDeg != null) {
            rotate(targetRelDeg, c) {
                drawLine(Color(0xFF4CAF50), c, Offset(c.x, c.y - r + 70f), 10f)
                drawCircle(Color(0xFF4CAF50), 14f, Offset(c.x, c.y - r + 70f))
            }
        }
        drawCircle(primary, 8f, c)
    }
}

@Composable
fun NavScreen(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val pos by app.navigator.pos.collectAsStateWithLifecycle()
    val hMag by app.sensors.heading.collectAsStateWithLifecycle()
    val decl by app.navigator.declination.collectAsStateWithLifecycle()
    val magAcc by app.sensors.magAccuracy.collectAsStateWithLifecycle()
    val magStr by app.sensors.magStrengthUt.collectAsStateWithLifecycle()
    val steps by app.sensors.stepCount.collectAsStateWithLifecycle()
    val drDist by app.navigator.drDistanceM.collectAsStateWithLifecycle()
    val wps by vm.waypoints.collectAsStateWithLifecycle()
    val tracks by vm.tracks.collectAsStateWithLifecycle()
    val now by rememberNow(2000L)
    var tab by remember { mutableStateOf("Brújula") }
    var target by remember { mutableStateOf<Waypoint?>(null) }
    var wpName by remember { mutableStateOf("") }
    var wpCoords by remember { mutableStateOf("") }
    var calibMeters by remember { mutableStateOf("20") }
    var calibStart by remember { mutableStateOf(-1L) }
    var backTrack by remember { mutableStateOf<List<TrackPoint>>(emptyList()) }

    UseLocation("nav", 1500L, 0f)
    UseSensors("nav", SensorProfile(accelPeriodUs = 40_000, rotationPeriodUs = 50_000, magnetometer = true))

    val trueH: Float = if (hMag.isNaN()) Float.NaN else (hMag + decl + 360f) % 360f

    // objetivo efectivo: waypoint elegido o miga de pan más cercana hacia atrás
    var tLat = Double.NaN; var tLon = Double.NaN; var tName = ""
    if (target != null) { tLat = target!!.lat; tLon = target!!.lon; tName = target!!.name }
    else if (backTrack.isNotEmpty() && pos != null) {
        val p = pos!!
        var bi = 0; var bd = Double.MAX_VALUE
        backTrack.forEachIndexed { i, q -> val d = Geo.distanceM(p.lat, p.lon, q.lat, q.lon); if (d < bd) { bd = d; bi = i } }
        val ti = if (bd < 15.0) maxOf(0, bi - 4) else bi
        tLat = backTrack[ti].lat; tLon = backTrack[ti].lon
        tName = "Camino de vuelta (${backTrack.size - ti} puntos restantes)"
    }

    Page("Navegación", null) {
        Chips(listOf("Brújula", "Puntos", "Tracks", "Cielo", "Inercial"), tab) { tab = it }

        if (tab == "Brújula") {
            Panel {
                Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                    val rel = if (!trueH.isNaN() && !tLat.isNaN() && pos != null)
                        (Geo.bearingDeg(pos!!.lat, pos!!.lon, tLat, tLon).toFloat() - trueH) else null
                    CompassDial(if (trueH.isNaN()) 0f else trueH, rel, Modifier.fillMaxWidth().height(300.dp))
                }
                if (trueH.isNaN()) Text("Sin sensor de orientación disponible.")
                else {
                    Text("${trueH.toInt()}° ${Geo.cardinal(trueH.toDouble())}  (verdadero)", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Kv("Magnético", "${hMag.toInt()}°   declinación ${String.format(java.util.Locale.US, "%.1f", decl)}°")
                    Kv("Campo magnético", "${magStr.toInt()} µT" + if (magStr > 75 || (magStr in 1f..25f)) "  ⚠ interferencia" else "")
                    if (magAcc <= 1) Text("⚠ Calibra la brújula: dibuja un 8 en el aire con el móvil, lejos de metal e imanes.", color = Color(0xFFFFB300), fontSize = 13.sp)
                }
            }
            if (tLat.isNaN()) Hint("Elige un destino en «Puntos» o activa la vuelta en «Tracks».")
            else if (pos != null) Panel("Destino: $tName") {
                val d = Geo.distanceM(pos!!.lat, pos!!.lon, tLat, tLon)
                val b = Geo.bearingDeg(pos!!.lat, pos!!.lon, tLat, tLon)
                Kv("Distancia", Geo.fmtDist(d))
                Kv("Rumbo", "${b.toInt()}° ${Geo.cardinal(b)}")
                Kv("Caminando (4 km/h)", Fmt.hours(d / 4000.0))
                Small("Quitar destino") { target = null; backTrack = emptyList() }
            }
            Panel("Mi posición") {
                if (pos == null) Text("Sin posición.") else {
                    val p = pos!!
                    Kv("Decimal", Geo.dd(p.lat, p.lon))
                    Kv("Grados/min/seg", Geo.dms(p.lat, p.lon))
                    Kv("UTM", Geo.utm(p.lat, p.lon))
                    Kv("Maidenhead", Geo.maidenhead(p.lat, p.lon))
                    Kv("Fuente", "${p.source} ±${p.accM.toInt()} m")
                    Small("Compartir posición") { shareText(ctx, "Mi posición", Geo.dd(p.lat, p.lon) + "\n" + Geo.mapsLink(p.lat, p.lon)) }
                }
            }
        }

        if (tab == "Puntos") {
            Panel("Nuevo punto") {
                Field(wpName, { wpName = it }, "Nombre (agua, refugio, coche…)")
                Big("Guardar posición actual") {
                    pos?.let { p ->
                        vm.addWaypoint(Waypoint(name = wpName.ifBlank { "Punto " + Fmt.time(now) }, lat = p.lat, lon = p.lon, alt = app.altitude.state.value.altM))
                        wpName = ""
                    }
                }
                Field(wpCoords, { wpCoords = it }, "…o coordenadas «lat, lon»")
                Small("Añadir coordenadas manuales") {
                    parseLatLon(wpCoords)?.let { (la, lo) ->
                        vm.addWaypoint(Waypoint(name = wpName.ifBlank { "Punto manual" }, lat = la, lon = lo)); wpCoords = ""; wpName = ""
                    }
                }
            }
            wps.forEach { w ->
                Panel(w.name) {
                    if (pos != null) Kv("A", Geo.fmtDist(Geo.distanceM(pos!!.lat, pos!!.lon, w.lat, w.lon)) + " · " +
                        Geo.cardinal(Geo.bearingDeg(pos!!.lat, pos!!.lon, w.lat, w.lon)))
                    Kv("Coordenadas", Geo.dd(w.lat, w.lon))
                    RowSpace {
                        Small("Ir allí") { target = w; backTrack = emptyList(); tab = "Brújula" }
                        Small("Compartir") { shareText(ctx, w.name, w.name + " " + Geo.dd(w.lat, w.lon) + " " + Geo.mapsLink(w.lat, w.lon)) }
                        Small("Borrar") { vm.deleteWaypoint(w); if (target?.id == w.id) target = null }
                    }
                }
            }
            if (wps.isEmpty()) Hint("Aún no hay puntos.")
        }

        if (tab == "Tracks") {
            Panel("Grabación de ruta") {
                RowSpace {
                    Text(if (s.trackRecording) "● Grabando" else "Parado", Modifier.weight(1f))
                    Switch(checked = s.trackRecording, onCheckedChange = { on ->
                        if (on) vm.io {
                            val id = app.db.tracks().insertTrack(Track(name = "Ruta " + Fmt.dateTime(System.currentTimeMillis())))
                            app.prefs.update { it.copy(trackRecording = true, currentTrackId = id) }
                        } else vm.update { it.copy(trackRecording = false) }
                    })
                }
                Hint("La ruta se graba desde el servicio en segundo plano (punto cada ~8 m).")
            }
            tracks.forEach { t ->
                Panel(t.name) {
                    Kv("Distancia", Geo.fmtDist(t.distanceM))
                    Kv("Desnivel", "+${t.gainM.toInt()} / -${t.lossM.toInt()} m")
                    RowSpace {
                        Small("Volver por aquí") {
                            vm.io { backTrack = app.db.tracks().points(t.id); target = null }
                            tab = "Brújula"
                        }
                        Small("GPX") { vm.io { shareText(ctx, t.name, gpx(t, app.db.tracks().points(t.id))) } }
                        Small("Borrar") { vm.io { app.db.tracks().deleteTrack(t.id); app.db.tracks().deletePoints(t.id) } }
                    }
                }
            }
        }

        if (tab == "Cielo") {
            val p = pos
            if (p == null) Text("Necesito tu posición para calcular el cielo.") else {
                val sun = Astro.sunTimes(p.lat, p.lon, now)
                val civil = Astro.sunTimes(p.lat, p.lon, now, -6.0)
                val (elev, az) = Astro.sunPosition(p.lat, p.lon, now)
                val moon = Astro.moon(now)
                Panel("Sol") {
                    if (sun != null) { Kv("Orto", Fmt.time(sun.first)); Kv("Ocaso", Fmt.time(sun.second)); Kv("Luz útil restante", Fmt.hours(((sun.second - now) / 3_600_000.0).coerceAtLeast(0.0))) }
                    if (civil != null) Kv("Crepúsculo civil", Fmt.time(civil.first) + " – " + Fmt.time(civil.second))
                    Kv("Altura ahora", String.format(java.util.Locale.US, "%.1f°", elev))
                    Kv("Acimut ahora", "${az.toInt()}° ${Geo.cardinal(az)}")
                    Hint("Con el sol a ${az.toInt()}° sabes tu orientación sin brújula: el sol está al ${Geo.cardinal(az)}.")
                }
                Panel("Luna") {
                    Kv("Fase", moon.emoji + " " + moon.name)
                    Kv("Iluminación", "${(moon.illumination * 100).toInt()}%")
                    Kv("Edad", String.format(java.util.Locale.US, "%.1f días", moon.ageDays))
                }
                Panel("Orientarse sin brújula") {
                    Text("• Palo y sombra: clava un palo, marca la punta de la sombra, espera 15 min y marca otra: la línea entre marcas va de Oeste a Este.\n• Reloj analógico (hemisferio norte): apunta la aguja horaria al sol; el Sur está a mitad entre ella y las 12.\n• Noche (norte): la Estrella Polar está en la prolongación de las dos estrellas del borde del 'carro' de la Osa Mayor.\n• Cruz del Sur (sur): prolonga 4,5 veces el eje largo de la cruz.", fontSize = 13.sp)
                }
            }
        }

        if (tab == "Inercial") {
            Panel("Navegación inercial (sin GPS)") {
                Text("Cuando el GPS se pierde o es impreciso, Day0 avanza tu posición paso a paso usando el rumbo de la brújula y tu longitud de paso.", fontSize = 13.sp)
                Kv("Pasos detectados", steps.toString())
                Kv("Estimado desde último GPS", Geo.fmtDist(drDist))
                Kv("Fuente actual", pos?.source ?: "—")
                Kv("Longitud de paso", String.format(java.util.Locale.US, "%.2f m", s.stepLengthM))
            }
            Panel("Calibrar longitud de paso") {
                Field(calibMeters, { calibMeters = it }, "Distancia que vas a caminar (m)", number = true)
                if (calibStart < 0) Big("Empezar (pulsa y camina en línea recta)") { app.sensors.resetSteps(); calibStart = steps }
                else Big("Terminar y calcular", Color(0xFF4CAF50)) {
                    val m = calibMeters.toDoubleOrNull() ?: 20.0
                    val n = app.sensors.stepCount.value
                    if (n > 5) vm.update { it.copy(stepLengthM = (m / n).toFloat().coerceIn(0.3f, 1.4f)) }
                    calibStart = -1
                }
            }
        }
        Gap(12)
    }
}

private fun gpx(t: Track, pts: List<TrackPoint>): String {
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<gpx version=\"1.1\" creator=\"Day0\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n<trk><name>")
    sb.append(t.name.replace("&", "&amp;").replace("<", "&lt;")).append("</name><trkseg>\n")
    val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    for (p in pts) {
        sb.append(String.format(java.util.Locale.US, "<trkpt lat=\"%.6f\" lon=\"%.6f\"><ele>%.1f</ele><time>%s</time></trkpt>\n", p.lat, p.lon, p.alt, f.format(java.util.Date(p.t))))
    }
    sb.append("</trkseg></trk></gpx>")
    return sb.toString()
}
