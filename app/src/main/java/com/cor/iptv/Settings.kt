package com.cor.iptv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable
private fun SettingRow(label: String, value: String, onClick: () -> Unit, valueColor: Color = C.gold) {
    FocusCard(onClick = onClick, modifier = Modifier.fillMaxWidth().height(60.dp), focusScale = 1.02f) {
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun SettingsScreen(state: AppState) {
    var parental by remember { mutableStateOf(state.store.parental) }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    var newPin by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Header(state, title = state.s("settings"), showBack = true)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingRow(state.s("language"), I18n.langName(state.lang) + " ›", { state.go(Screen.LANG) })
            SettingRow(state.s("portals"), state.portals.size.toString() + " ›", { state.go(Screen.PORTALS) })
            SettingRow(state.s("parental"), if (parental) state.s("on") else state.s("off"), {
                state.requirePin {
                    parental = !parental
                    state.store.parental = parental
                    state.unlocked.clear()
                }
            }, if (parental) C.green else C.dim)
            SettingRow(state.s("changePin"), "••••", { state.requirePin { newPin = true } })
            SettingRow(state.s("refresh"), "↻", { state.reload(); state.toast = state.s("refresh") })
            SettingRow(state.s("clearCache"), "★ 0", {
                state.favs = emptySet()
                state.store.favorites = emptySet()
                state.toast = state.s("clearCache")
            })
            SettingRow("MAC", state.activePortal?.mac?.ifBlank { null } ?: state.store.deviceMac, {}, C.dim)
            SettingRow(state.s("version"), "1.0.0 (100)", {}, C.dim)
            SettingRow(state.s("about"), "ⓘ", { info = state.s("about") to state.s("aboutTxt") })
            SettingRow(state.s("privacy"), "ⓘ", { info = state.s("privacy") to state.s("privacyTxt") })
            SettingRow(state.s("exit"), "⏻", { state.exitAsk = true }, Color(0xFFFF8A96))
            Spacer(Modifier.height(20.dp))
        }
    }
    info?.let { (t, txt) ->
        Dialog(onDismissRequest = { info = null }) {
            Column(Modifier.background(Color(0xFF1E0F55), RoundedCornerShape(22.dp)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Title(t, 20)
                Text(txt, color = C.text, fontSize = 15.sp)
                Pill(state.s("ok"), onClick = { info = null }, primary = true)
            }
        }
    }
    if (newPin) NewPinDialog(state) { newPin = false }
}

@Composable
fun Keypad(onKey: (String) -> Unit) {
    val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "✕", "0", "⌫")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        keys.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { k ->
                    FocusCard(onClick = { onKey(k) }, modifier = Modifier.size(width = 76.dp, height = 56.dp), focusScale = 1.08f) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(k, color = C.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinBox(title: String, sub: String, subColor: Color, pin: String, onKey: (String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.background(Color(0xFF1E0F55), RoundedCornerShape(24.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Title(title, 20)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                repeat(4) { i ->
                    Box(Modifier.size(18.dp).background(if (i < pin.length) C.gold else Color(0x33FFFFFF), RoundedCornerShape(50)))
                }
            }
            Text(sub, color = subColor, fontSize = 13.sp)
            Keypad(onKey)
        }
    }
}

@Composable
fun PinDialog(state: AppState) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    PinBox(state.s("enterPin"), if (wrong) state.s("wrongPin") else state.s("pinHint"), if (wrong) C.red else C.dim, pin, onKey = { k ->
        when (k) {
            "✕" -> { state.pinAction = null }
            "⌫" -> { pin = pin.dropLast(1); wrong = false }
            else -> {
                val v = (pin + k).take(4)
                if (v.length < 4) {
                    pin = v
                    wrong = false
                } else if (v == state.store.pin) {
                    val a = state.pinAction
                    state.pinAction = null
                    a?.invoke()
                } else {
                    pin = ""
                    wrong = true
                }
            }
        }
    }, onDismiss = { state.pinAction = null })
}

@Composable
fun NewPinDialog(state: AppState, onDone: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    PinBox(state.s("changePin"), "", C.dim, pin, onKey = { k ->
        when (k) {
            "✕" -> onDone()
            "⌫" -> { pin = pin.dropLast(1) }
            else -> {
                val v = (pin + k).take(4)
                pin = v
                if (v.length == 4) {
                    state.store.pin = v
                    state.toast = state.s("changePin") + " ✓"
                    onDone()
                }
            }
        }
    }, onDismiss = onDone)
}

@Composable
fun ExitDialog(state: AppState, onExit: () -> Unit) {
    Dialog(onDismissRequest = { state.exitAsk = false }) {
        Column(
            Modifier.background(Color(0xFF1E0F55), RoundedCornerShape(24.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("⏻", fontSize = 40.sp, color = Color(0xFFFF8A96))
            Title(state.s("exitQ"), 20)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill(state.s("exitYes"), onClick = onExit, color = Color(0xFFFF8A96))
                Pill(state.s("cancel"), onClick = { state.exitAsk = false }, primary = true)
            }
        }
    }
}
