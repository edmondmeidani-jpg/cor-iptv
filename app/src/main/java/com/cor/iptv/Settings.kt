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
    var v by remember { mutableStateOf(0) }
    @Suppress("UNUSED_EXPRESSION") v
    val p = state.activePortal
    val kind = when (p?.kind) { PortalKind.MAC -> "MAC Portal"; PortalKind.XTREAM -> "Xtream Codes"; PortalKind.M3U -> "M3U"; null -> "—" }
    val exp = state.account?.expires.orEmpty()
    val tabs = listOf(state.s("account"), state.s("videoPlayer"), state.s("langSubs"), state.s("parental"), state.s("diagnostics"), state.s("aboutApp"))
    val ctxS = androidx.compose.ui.platform.LocalContext.current
    val tiles: List<Tile> = when (tab) {
        0 -> listOf(
            Tile(state.s("deviceMac"), p?.mac?.ifBlank { null } ?: state.store.deviceMac, wide = true),
            Tile(state.s("portals"), state.portals.size.toString() + " ›") { state.go(Screen.PORTALS) },
            Tile(state.s("activePortal"), if (p == null) "—" else kind + " • " + p.name + (if (exp.isNotBlank()) " • " + exp else ""), wide = true) { state.go(Screen.PORTALS) },
            Tile(state.s("refreshList"), "↻") { state.reload(); state.toast = state.s("refresh") },
        )
        1 -> {
            val st = state.store
            fun onOff(b: Boolean) = if (b) state.s("on") else state.s("off")
            val resNames = mapOf(0 to "Auto", 2160 to "4K · 2160p", 1080 to "1080p", 720 to "720p", 480 to "480p")
            val bufNames = listOf(state.s("bufSmall"), state.s("bufNormal"), state.s("bufLarge"), "Smart (auto)", "Minimal ⚡")
            val fmtNames = listOf("Auto", "MPEG-TS", "HLS")
            val extNames = mapOf("" to state.s("extInternal"), "vlc" to "VLC", "mx" to "MX Player", "ask" to state.s("extAsk"))
            val aSteps = listOf(0, 100, 200, 300, 500, -100, -200, -300, -500)
            val sSteps = listOf(0, 250, 500, 1000, 2000, 3000, 5000)
            val pipOk = (androidx.compose.ui.platform.LocalContext.current as? android.app.Activity)?.let { Pip.supported(it) } ?: false
            listOf(
                Tile(state.s("resolution"), resNames[st.maxRes] ?: "Auto", wide = true) {
                    val order = listOf(0, 2160, 1080, 720, 480); st.maxRes = order[(order.indexOf(st.maxRes) + 1) % order.size]; v++
                },
                Tile("Auto Frame Rate", onOff(st.afr), valueColor = if (st.afr) C.green else C.dim) { st.afr = !st.afr; v++ },
                Tile(state.s("aspect"), aspectNames(state)[st.aspect.coerceIn(0, 4)], wide = true) { st.aspect = (st.aspect + 1) % 5; v++ },
                Tile("Buffer", bufNames[st.buffer.coerceIn(0, 4)], valueColor = if (st.buffer >= 3) C.green else null) { st.buffer = (st.buffer + 1) % 5; v++; state.toast = "↻ " + state.s("restartApp") },
                Tile("Stream format", fmtNames[st.streamFmt.coerceIn(0, 2)], wide = true) { st.streamFmt = (st.streamFmt + 1) % 3; v++ },
                Tile("Tunneling (TV)", onOff(st.tunnel), valueColor = if (st.tunnel) C.green else C.dim) { st.tunnel = !st.tunnel; v++; state.toast = "↻ " + state.s("restartApp") },
                Tile(state.s("reconnect"), onOff(st.autoReconnect), wide = true, valueColor = if (st.autoReconnect) C.green else C.dim) { st.autoReconnect = !st.autoReconnect; v++ },
                Tile("Picture in Picture", if (pipOk) onOff(st.pipAuto) else state.s("notSupported"), valueColor = if (pipOk && st.pipAuto) C.green else C.dim) { if (pipOk) { st.pipAuto = !st.pipAuto; v++ } },
                Tile(state.s("audioDelay"), (if (st.audioDelay > 0) "+" else "") + st.audioDelay + " ms", wide = true) {
                    st.audioDelay = aSteps[(aSteps.indexOf(st.audioDelay).coerceAtLeast(0) + 1) % aSteps.size]; v++
                },
                Tile(state.s("subDelay"), "+" + st.subDelay + " ms") { st.subDelay = sSteps[(sSteps.indexOf(st.subDelay).coerceAtLeast(0) + 1) % sSteps.size]; v++ },
                Tile(state.s("extPlayer"), extNames[st.extPlayer] ?: st.extPlayer, wide = true) {
                    val order = listOf("", "vlc", "mx", "ask"); st.extPlayer = order[(order.indexOf(st.extPlayer).coerceAtLeast(0) + 1) % order.size]; v++
                },
                Tile(state.s("decoder"), state.s("decoderV")),
            )
        }
        2 -> {
            val st = state.store
            val langs = listOf("", "sq", "en", "fr", "de", "it", "tr", "es")
            fun lname(c: String) = if (c.isBlank()) "Auto" else java.util.Locale(c).getDisplayLanguage(java.util.Locale(state.lang.ifBlank { "en" })).replaceFirstChar { it.uppercase() }
            val subOpts = listOf("", "off") + langs.drop(1)
            listOf(
                Tile(state.s("language"), I18n.langName(state.lang) + " ›", wide = true) { state.go(Screen.LANG) },
                Tile(state.s("audioLang"), lname(st.audioLang)) { st.audioLang = langs[(langs.indexOf(st.audioLang).coerceAtLeast(0) + 1) % langs.size]; v++ },
                Tile(state.s("subs"), if (st.subLang == "off") state.s("subsOff") else lname(st.subLang), wide = true) {
                    st.subLang = subOpts[(subOpts.indexOf(st.subLang).coerceAtLeast(0) + 1) % subOpts.size]; v++
                },
                Tile(state.s("subDelay"), "+" + st.subDelay + " ms") {
                    val sSteps = listOf(0, 250, 500, 1000, 2000, 3000, 5000); st.subDelay = sSteps[(sSteps.indexOf(st.subDelay).coerceAtLeast(0) + 1) % sSteps.size]; v++
                },
            )
        }
        3 -> listOf(
            Tile(state.s("parental"), if (parental) state.s("on") else state.s("off"), wide = true, valueColor = if (parental) C.green else C.dim) {
                state.requirePin { parental = !parental; state.store.parental = parental; state.unlocked.clear() }
            },
            Tile(state.s("changePin"), "••••") { state.requirePin { newPin = true } },
        )
        4 -> {
            val st = state.store
            listOf(
                Tile("Smart Auto Optimization", if (st.smartOpt) state.s("on") else state.s("off"), wide = true, valueColor = if (st.smartOpt) C.green else C.dim) { st.smartOpt = !st.smartOpt; v++ },
                Tile(state.s("deviceAnalysis"), "›") {
                    info = state.s("deviceAnalysis") to SmartOptimizer.analyze(ctxS, st, force = true).lines.joinToString("\n")
                },
                Tile(state.s("startupTime"), "App ${Diag.firstScreenMs} ms · " + state.s("channel") + " ${Diag.lastStartup} / ⌀ ${Diag.avgStartup} ms", wide = true),
                Tile("Buffering", "${Diag.stalls} × · ${Diag.stallMs / 1000} s"),
                Tile(state.s("droppedFrames"), Diag.dropped.toString(), wide = true),
                Tile(state.s("netDecErrors"), "${Diag.netErrors} / ${Diag.decoderErrors}"),
                Tile(state.s("freezeCause"), listOf("INTERNET" to "causeInternet", "SERVER" to "causeServer", "DECODER" to "causeDecoder", "STREAM" to "causeStream")
                    .joinToString(" · ") { (k, n) -> state.s(n) + " " + (Diag.causes[k] ?: 0) }, wide = true),
                Tile("Memory Manager", "${MemoryManager.cleans} × · " + "${MemoryManager.lastFreedMb} MB · heap ${MemoryManager.heapPct}%", wide = true),
                Tile("Channel / EPG Engine", "${ChannelEngine.hits} · ${EpgEngine.size}"),
                Tile(state.s("crashReports"), Diag.crashCount().toString(), wide = true, valueColor = if (Diag.crashCount() > 0) Color(0xFFE0485A) else C.green),
                Tile(state.s("performance"), "RAM ${Diag.appMemoryMb()} MB · ${Diag.plays} " + state.s("plays")),
                Tile(state.s("exportDiag"), "›", wide = true) { Diag.share(ctxS, Diag.report(ctxS, SmartOptimizer.analyze(ctxS, st))); state.toast = state.s("exportDiag") },
                Tile(state.s("clearDiag"), "🗑") {
                    Diag.clear(); st.preferSoftware = false; st.decoderErrors = 0; v++; state.toast = state.s("clearDiag")
                },
            )
        }
        else -> listOf(
            Tile("COR IPTV PREMIUM", state.s("version") + " 2.6.3", wide = true),
            Tile(state.s("about"), "ⓘ") { info = state.s("about") to state.s("aboutTxt") },
            Tile(state.s("privacy"), "ⓘ", wide = true) { info = state.s("privacy") to state.s("privacyTxt") },
            Tile(state.s("exit"), "›", valueColor = Color(0xFFE0485A)) { state.exitAsk = true },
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
                    Column(Modifier.weight(1f).fillMaxHeight().glassPanel(30.dp).verticalScroll(rememberScrollState()).padding(28.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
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
            Column(Modifier.glassPanel(22.dp).background(Color(0xE6151114)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
            Modifier.glassPanel(24.dp).background(Color(0xE6151114)).padding(22.dp),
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
            Modifier.glassPanel(24.dp).background(Color(0xE6151114)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            BrandLogo(84.dp)
            GoldTitle("COR IPTV PREMIUM", 22)
            Text(state.s("exitQ"), color = C.text, fontSize = 18.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill(state.s("exitYes"), onClick = onExit, color = Color(0xFFE0485A))
                Pill(state.s("cancel"), onClick = { state.exitAsk = false }, primary = true)
            }
        }
    }
}
