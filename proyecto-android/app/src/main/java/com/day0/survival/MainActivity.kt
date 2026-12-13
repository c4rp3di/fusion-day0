package com.day0.survival

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.day0.survival.comms.SosState
import com.day0.survival.service.Day0Service
import com.day0.survival.service.Workers
import com.day0.survival.ui.*
import com.day0.survival.vm.MainViewModel

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private val nav = NavState()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        Workers.schedule(this)
        handleIntent(intent)
        setContent {
            val s by vm.settings.collectAsStateWithLifecycle()
            Day0Theme(red = s.redTheme) { Root(vm, nav) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        when (i?.getStringExtra("open")) {
            "sos" -> nav.go(Dest.SOS)
            "comms" -> nav.go(Dest.COMMS)
            "resources" -> nav.go(Dest.RESOURCES)
        }
    }

    override fun onStart() {
        super.onStart()
        val app = application as Day0App
        if (app.settings.value.autoStartService && !Day0Service.running &&
            com.day0.survival.core.Perms.location(this)) Day0Service.start(this)
    }
}

@Composable
fun Root(vm: MainViewModel, nav: NavState) {
    val app = vm.app
    val s by vm.settings.collectAsStateWithLifecycle()
    val sos by app.sosState.collectAsStateWithLifecycle()
    val cd by app.sos.countdown.collectAsStateWithLifecycle()

    LaunchedEffect(s.onboarded) {
        if (!s.onboarded && nav.current != Dest.ONBOARD) nav.go(Dest.ONBOARD)
    }
    BackHandler(enabled = nav.stack.size > 1) { nav.back() }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f)) {
                when (nav.current) {
                    Dest.HOME -> HomeScreen(vm, nav)
                    Dest.NAV -> NavScreen(vm, nav)
                    Dest.AI -> AiScreen(vm, nav)
                    Dest.GUIDES -> GuidesScreen(vm, nav)
                    Dest.MORE -> MoreScreen(vm, nav)
                    Dest.SOS -> SosScreen(vm, nav)
                    Dest.ALTWX -> AltWxScreen(vm, nav)
                    Dest.FIRSTAID -> FirstAidScreen(vm, nav)
                    Dest.HEALTH -> HealthScreen(vm, nav)
                    Dest.RESOURCES -> ResourcesScreen(vm, nav)
                    Dest.SCANNER -> ScannerScreen(vm, nav)
                    Dest.VISION -> VisionScreen(vm, nav)
                    Dest.HEART -> HeartScreen(vm, nav)
                    Dest.COMMS -> CommsScreen(vm, nav)
                    Dest.PLAN -> PlanScreen(vm, nav)
                    Dest.ENERGY -> EnergyScreen(vm, nav)
                    Dest.VAULT -> VaultScreen(vm, nav)
                    Dest.JOURNAL -> JournalScreen(vm, nav)
                    Dest.TOOLS -> ToolsScreen(vm, nav)
                    Dest.GARDEN -> GardenScreen(vm, nav)
                    Dest.SETTINGS -> SettingsScreen(vm, nav)
                    Dest.GUIDE -> GuideReaderScreen(vm, nav)
                    Dest.CATALOG -> CatalogScreen(vm, nav)
                    Dest.LIBRARY -> LibraryScreen(vm, nav)
                    Dest.PDF -> PdfViewerScreen(vm, nav)
                    Dest.SPECIES -> SpeciesScreen(vm, nav)
                    Dest.ONBOARD -> OnboardScreen(vm, nav)
                }
                if (nav.current != Dest.SOS && nav.current != Dest.ONBOARD) {
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 10.dp)
                            .background(if (sos == SosState.ACTIVE) Color(0xFFFF1744) else Color(0xFFB71C1C), RoundedCornerShape(20.dp))
                            .clickable { nav.go(Dest.SOS) }.padding(horizontal = 14.dp, vertical = 8.dp)
                    ) { Text(if (sos == SosState.ACTIVE) "SOS ●" else "SOS", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                }
            }
            if (nav.current.top) BottomBar(nav)
        }

        if (sos == SosState.COUNTDOWN) {
            Column(
                Modifier.fillMaxSize().background(Color(0xF2B71C1C)).padding(24.dp),
                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("¿ESTÁS BIEN?", fontSize = 34.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(app.sos.reason.value, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(8.dp))
                Text("$cd", fontSize = 96.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text("Se enviará un SOS automático al llegar a 0", color = Color.White, fontSize = 14.sp)
                Box(Modifier.padding(top = 24.dp).fillMaxWidth()) {
                    Big("ESTOY BIEN · CANCELAR", Color.White) { app.sos.cancel() }
                }
                Box(Modifier.padding(top = 12.dp).fillMaxWidth()) {
                    Big("NECESITO AYUDA YA", Color(0xFFFFEB3B)) { app.sos.trigger(app.sos.reason.value) }
                }
            }
        }
    }
}

@Composable
fun BottomBar(nav: NavState) {
    Row(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        listOf(Dest.HOME, Dest.NAV, Dest.AI, Dest.GUIDES, Dest.MORE).forEach { d ->
            val sel = nav.current == d
            Column(
                Modifier.clickable { nav.go(d) }.padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(d.emoji, fontSize = 22.sp)
                Text(d.title, fontSize = 11.sp, color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
