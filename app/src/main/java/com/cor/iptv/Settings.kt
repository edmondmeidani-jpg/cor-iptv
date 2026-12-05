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
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.horizontalScroll

private class Tile(val label: String, val value: String, val wide: Boolean = false, val valueColor: Color? = null, val onClick: () -> Unit = {})

@Composable
private fun SettingTile(t: Tile, modifier: Modifier, big: Boolean) {
    FocusCard(onClick = t.onClick, modifier = modifier.height(if (big) 104.dp else 80.dp), shape = RoundedCornerShape(22.dp), focusScale = 1.03f,
        background = Brush.verticalGradient(listOf(Color(0x55606894), Color(0x33303A70)))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 22.dp), verticalArrangement = Arrangement.Center) {
            Text(t.label, color = C.text, fontSize = if (big) 24.sp else 18.sp, maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(shadow = androidx.compose.ui.graphics.Shadow(Color(0x99000000), androidx.compose.ui.geometry.Offset(0f, 2f), 4f)))
            Spacer(Modifier.height(4.dp))
            Text(t.value, color = t.valueColor ?: C.text, fontSize = if (big) 22.sp else 17.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SettingsScreen(state: AppState) {
    var parental by remember { mutableStateOf(state.store.parental) }
    var info by remember { mutableStateOf<Pair<String, String>?>(null) }
    var newPin by remember { mutableStateOf(false) }
    var tab by remember { mutableStateOf(0) }
    val p = state.activePortal
    val kind = when (p?.kind) { PortalKind.MAC -> "MAC Portal"; PortalKind.XTREAM -> "Xtream Codes"; PortalKind.M3U -> "M3U"; null -> "—" }
    val exp = state.account?.expires.orEmpty()
    val tabs = listOf(state.s("account"), state.s("videoPlayer"), state.s("langSubs"), state.s("parental"), state.s("aboutApp"))
    val tiles: List<Tile> = when (tab) {
        0 -> listOf(
            Tile(state.s("deviceMac"), p?.mac?.ifBlank { null } ?: state.store.deviceMac, wide = true),
            Tile(state.s("portals"), state.portals.size.toString() + " ›") { state.go(Screen.PORTALS) },
            Tile(state.s("activePortal"), if (p == null) "—" else kind + " • " + p.name + (if (exp.isNotBlank()) " • " + exp else ""), wide = true) { state.go(Screen.PORTALS) },
            Tile(state.s("refreshList"), "↻") { state.reload(); state.toast = state.s("refresh") },
        )
        1 -> listOf(
            Tile(state.s("decoder"), state.s("decoderV"), wide = true),
            Tile(state.s("format"), state.s("formatV")),
            Tile(state.s("clearCache"), "★ " + state.favs.size) {
                state.favs = emptySet(); state.store.favorites = emptySet(); state.toast = state.s("clearCache")
            },
        )
        2 -> listOf(
            Tile(state.s("language"), I18n.langName(state.lang) + " ›", wide = true) { state.go(Screen.LANG) },
            Tile(state.s("subs"), state.s("audioSubs") + " · Player"),
        )
        3 -> listOf(
            Tile(state.s("parental"), if (parental) state.s("on") else state.s("off"), wide = true, valueColor = if (parental) C.green else C.dim) {
                state.requirePin { parental = !parental; state.store.parental = parental; state.unlocked.clear() }
            },
            Tile(state.s("changePin"), "••••") { state.requirePin { newPin = true } },
        )
        else -> listOf(
            Tile("Cor IPTV Premium", state.s("version") + " 1.5.4", wide = true),
            Tile(state.s("about"), "ⓘ") { info = state.s("about") to state.s("aboutTxt") },
            Tile(state.s("privacy"), "ⓘ", wide = true) { info = state.s("privacy") to state.s("privacyTxt") },
            Tile(state.s("exit"), "⏻", valueColor = Color(0xFFFF8A96)) { state.exitAsk = true },
        )
    }
    Column(Modifier.fillMaxSize()) {
        Header(state, title = state.s("settings"), showBack = true)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > 700.dp
            if (wide) {
                Row(Modifier.fillMaxSize().padding(start = 40.dp, end = 40.dp, top = 40.dp, bottom = 40.dp)) {
                    Column(Modifier.width(440.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        tabs.forEachIndexed { i, t -> GlossPill(t, { tab = i }, Modifier.fillMaxWidth(), big = true, gold = i == tab) }
                    }
                    Spacer(Modifier.width(44.dp))
                    Column(Modifier.weight(1f).fillMaxHeight().glassPanel(30.dp).padding(28.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                        var i = 0
                        while (i < tiles.size) {
                            val a = tiles[i]
                            val b = tiles.getOrNull(i + 1)
                            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                                SettingTile(a, Modifier.weight(if (a.wide) 1.5f else 1f), true)
                                if (b != null) SettingTile(b, Modifier.weight(if (b.wide) 1.5f else 1f), true) else Spacer(Modifier.weight(1f))
                            }
                            i += 2
                        }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        tabs.forEachIndexed { i, t -> GlossPill(t, { tab = i }, Modifier.width(190.dp), gold = i == tab) }
                    }
                    Spacer(Modifier.height(4.dp))
                    tiles.forEach { SettingTile(it, Modifier.fillMaxWidth(), false) }
                }
            }
        }
    }
    info?.let { (t, txt) ->
        Dialog(onDismissRequest = { info = null }) {
            Column(Modifier.glassPanel(22.dp).background(Color(0xE60E1640)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Title(t, 22)
                Text(txt, color = C.text, fontSize = 16.sp)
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
            Modifier.glassPanel(24.dp).background(Color(0xE60E1640)).padding(22.dp),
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
            Modifier.glassPanel(24.dp).background(Color(0xE60E1640)).padding(24.dp),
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
