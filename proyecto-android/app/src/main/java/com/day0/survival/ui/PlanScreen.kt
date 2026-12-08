package com.day0.survival.ui

import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.platform.LocalContext
import com.day0.survival.data.Contact
import com.day0.survival.data.Presets
import com.day0.survival.vm.MainViewModel
import android.content.Intent
import android.net.Uri

@Composable
fun PlanScreen(vm: MainViewModel, nav: NavState) {
    val ctx = LocalContext.current
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    var tab by remember { mutableStateOf("Contactos") }
    var editId by remember { mutableStateOf(0L) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var rel by remember { mutableStateOf("") }
    var sos by remember { mutableStateOf(true) }
    var note by remember { mutableStateOf("") }
    var meetA by remember { mutableStateOf("") }
    var meetB by remember { mutableStateOf("") }
    var outContact by remember { mutableStateOf("") }
    var planNotes by remember { mutableStateOf("") }

    Page("Contactos y plan", { nav.back() }) {
        Chips(listOf("Contactos", "Plan familiar", "Números útiles"), tab) { tab = it }

        if (tab == "Contactos") {
            Panel(if (editId == 0L) "Nuevo contacto" else "Editar contacto") {
                Field(name, { name = it }, "Nombre")
                Field(phone, { phone = it }, "Teléfono (con prefijo +34…)")
                Field(rel, { rel = it }, "Relación")
                Field(note, { note = it }, "Notas (alergias, llaves, dónde vive…)")
                RowSpace { Text("Avisar por SMS en SOS / señal fantasma", Modifier.weight(1f)); Switch(sos, { sos = it }) }
                Big("Guardar contacto") {
                    if (name.isNotBlank() && phone.isNotBlank()) {
                        vm.saveContact(Contact(id = editId, name = name.trim(), phone = phone.trim(), relation = rel, notifyOnSos = sos, note = note))
                        editId = 0; name = ""; phone = ""; rel = ""; note = ""; sos = true
                    }
                }
            }
            contacts.forEach { c ->
                Panel(c.name) {
                    Kv("Teléfono", c.phone); if (c.relation.isNotBlank()) Kv("Relación", c.relation)
                    if (c.note.isNotBlank()) Hint(c.note)
                    Kv("Aviso SOS", if (c.notifyOnSos) "Sí" else "No")
                    RowSpace {
                        Small("📞") { try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + c.phone)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { } }
                        Small("Editar") { editId = c.id; name = c.name; phone = c.phone; rel = c.relation; sos = c.notifyOnSos; note = c.note }
                        Small("Borrar") { vm.deleteContact(c) }
                    }
                }
            }
            if (contacts.none { it.notifyOnSos }) Hint("⚠ Sin contactos con aviso SOS: la señal fantasma no podrá enviar SMS.")
        }

        if (tab == "Plan familiar") {
            Panel("Puntos de encuentro y reglas") {
                Field(meetA, { meetA = it }, "Punto de encuentro A (cerca de casa)", singleLine = false)
                Field(meetB, { meetB = it }, "Punto de encuentro B (fuera del barrio)", singleLine = false)
                Field(outContact, { outContact = it }, "Contacto fuera de la zona (nombre y teléfono)")
                Field(planNotes, { planNotes = it }, "Reglas, palabras clave, roles de cada persona", singleLine = false, minLines = 3)
                Small("Compartir plan") {
                    shareText(ctx, "Plan familiar Day0", "PLAN FAMILIAR\nA: $meetA\nB: $meetB\nContacto exterior: $outContact\n$planNotes")
                }
                Hint("Este texto no se guarda automáticamente: cópialo a la Bóveda o compártelo con tu familia. La lista «Plan familiar» está en Recursos → Listas.")
            }
            Small("Abrir lista de comprobación del plan", Modifier) { nav.go(Dest.RESOURCES) }
        }

        if (tab == "Números útiles") {
            Panel("Emergencias por país") { Presets.emergencyNumbers.forEach { (a, b) -> Kv(a, b) } }
            Hint("En muchos países el 112 funciona aunque no tengas saldo ni SIM, y desde cualquier red disponible.")
        }
        Gap(12)
    }
}
