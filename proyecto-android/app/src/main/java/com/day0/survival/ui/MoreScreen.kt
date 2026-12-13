package com.day0.survival.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.day0.survival.vm.MainViewModel

@Composable
fun MoreScreen(vm: MainViewModel, nav: NavState) {
    val groups = listOf(
        "Salud" to listOf(Dest.FIRSTAID, Dest.HEALTH, Dest.HEART),
        "Orientación" to listOf(Dest.ALTWX, Dest.VISION, Dest.CATALOG, Dest.SCANNER),
        "Supervivencia prolongada" to listOf(Dest.LIBRARY, Dest.RESOURCES, Dest.GARDEN, Dest.TOOLS, Dest.ENERGY),
        "Comunicación y personas" to listOf(Dest.COMMS, Dest.PLAN, Dest.SOS),
        "Registro y seguridad" to listOf(Dest.JOURNAL, Dest.VAULT, Dest.SETTINGS)
    )
    Page("Todas las funciones", null) {
        groups.forEach { (title, items) ->
            Panel(title) {
                items.forEach { d ->
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.go(d) }.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(d.emoji, fontSize = 24.sp)
                        Text(d.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}
