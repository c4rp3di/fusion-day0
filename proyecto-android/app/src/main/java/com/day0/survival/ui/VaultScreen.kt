package com.day0.survival.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.day0.survival.core.Fmt
import com.day0.survival.core.VaultCrypto
import com.day0.survival.data.VaultNote
import com.day0.survival.vm.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.crypto.SecretKey

@Composable
private fun PinField(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
    )
}

@Composable
fun VaultScreen(vm: MainViewModel, nav: NavState) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val notes by vm.vault.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var key by remember { mutableStateOf<SecretKey?>(null) }
    var pin by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<VaultNote?>(null) }
    var opened by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    DisposableEffect(Unit) { onDispose { key = null } }

    Page("Bóveda cifrada", { nav.back() }) {
        if (s.vaultSalt.isBlank()) {
            Panel("Crear bóveda") {
                Text("Guarda claves, códigos, números de cuenta o instrucciones. Se cifran con AES-256-GCM y una clave derivada de tu PIN. Si olvidas el PIN, NO hay recuperación.", fontSize = 13.sp)
                PinField(pin, { pin = it }, "PIN o frase (mín. 6)")
                PinField(pin2, { pin2 = it }, "Repite el PIN")
                Big(if (busy) "Creando…" else "Crear bóveda") {
                    if (pin.length < 6) msg = "Mínimo 6 caracteres." else if (pin != pin2) msg = "No coinciden." else if (!busy) {
                        busy = true
                        scope.launch {
                            val (salt, check, k) = withContext(Dispatchers.Default) {
                                val salt = VaultCrypto.newSalt(); val k = VaultCrypto.derive(pin, salt)
                                Triple(salt, VaultCrypto.makeCheck(k), k)
                            }
                            vm.update { it.copy(vaultSalt = salt, vaultCheck = check) }
                            key = k; pin = ""; pin2 = ""; busy = false; msg = ""
                        }
                    }
                }
                if (msg.isNotEmpty()) Hint(msg)
            }
        } else if (key == null) {
            Panel("Desbloquear") {
                PinField(pin, { pin = it }, "PIN")
                Big(if (busy) "Comprobando…" else "Abrir") {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            val k = withContext(Dispatchers.Default) { VaultCrypto.derive(pin, s.vaultSalt) }
                            if (VaultCrypto.verify(k, s.vaultCheck)) { key = k; pin = ""; msg = "" } else msg = "PIN incorrecto."
                            busy = false
                        }
                    }
                }
                if (msg.isNotEmpty()) Hint(msg)
            }
        } else {
            val k = key!!
            Panel(if (editing == null) "Nueva nota" else "Editando") {
                Field(title, { title = it }, "Título")
                Field(body, { body = it }, "Contenido", singleLine = false, minLines = 4)
                Big("Guardar cifrada") {
                    if (title.isNotBlank()) {
                        val (iv, c) = VaultCrypto.encrypt(k, body)
                        val e = editing
                        vm.io {
                            if (e == null) vm.app.db.vault().insert(VaultNote(title = title.trim(), iv = iv, cipher = c))
                            else vm.app.db.vault().update(e.copy(title = title.trim(), iv = iv, cipher = c, updatedAt = System.currentTimeMillis()))
                        }
                        title = ""; body = ""; editing = null
                    }
                }
                Small("Bloquear bóveda") { key = null; opened = emptyMap() }
            }
            notes.forEach { n ->
                Panel(n.title) {
                    val shown = opened[n.id]
                    if (shown != null) Text(shown, fontSize = 14.sp) else Hint("Actualizada " + Fmt.dateTime(n.updatedAt))
                    RowSpace {
                        Small(if (shown == null) "Ver" else "Ocultar") {
                            opened = if (shown == null) opened + (n.id to (VaultCrypto.decrypt(k, n.iv, n.cipher) ?: "(error al descifrar)")) else opened - n.id
                        }
                        Small("Editar") { editing = n; title = n.title; body = VaultCrypto.decrypt(k, n.iv, n.cipher) ?: "" }
                        Small("Borrar") { vm.io { vm.app.db.vault().delete(n) } }
                    }
                }
            }
            if (notes.isEmpty()) Hint("Sin notas todavía.")
        }
        Gap(12)
    }
}
