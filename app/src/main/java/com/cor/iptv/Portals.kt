package com.cor.iptv

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.DialogProperties

@Composable
fun PortalsScreen(state: AppState) {
    var editing by remember { mutableStateOf<Portal?>(null) }
    var deleting by remember { mutableStateOf<Portal?>(null) }
    var qr by remember { mutableStateOf(false) }

    FancyBackground(Modifier.fillMaxSize())
    Column(Modifier.fillMaxSize()) {
        Header(state, title = state.s("portals"), showBack = true)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("+ " + state.s("addP"), onClick = {
                editing = Portal(0L, "", PortalKind.MAC, "http://", mac = state.store.deviceMac)
            }, primary = true)
            Pill("▦ QR · " + state.s("qrTitleTv"), onClick = { qr = true })
        }
        Spacer(Modifier.height(14.dp))
        if (state.portals.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF))), RoundedCornerShape(32.dp))
                        .border(1.5.dp, Brush.linearGradient(listOf(Color(0xFFFFC970), Color(0xFF8A5CFF), Color(0xFF4F86FF))), RoundedCornerShape(32.dp))
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Image(painterResource(R.drawable.logo), null, Modifier.size(130.dp))
                    Text(state.s("welcome"), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                    Dim(state.s("noP"), 16, Color(0xDDFFFFFF), lines = 2)
                    Pill("+ " + state.s("addP"), onClick = { editing = Portal(0L, "", PortalKind.MAC, "http://", mac = state.store.deviceMac) }, primary = true)
                    Pill("▦ QR · " + state.s("qrTitleTv"), onClick = { qr = true })
                }
            }
        } else {
            LazyColumn(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(state.portals, key = { it.id }) { p ->
                    val active = p.id == state.activePortal?.id
                    Column(
                        Modifier.fillMaxWidth()
                            .background(if (active) Color(0x14FFC94D) else C.glass, RoundedCornerShape(18.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val badge = when (p.kind) { PortalKind.MAC -> "MAC"; PortalKind.XTREAM -> "XT"; PortalKind.M3U -> "M3U" }
                            Box(Modifier.size(48.dp).background(Color(0xFF5B3DF0), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                                Text(badge, color = Color.White, fontWeight = FontWeight.Black, fontSize = 13.sp)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Title(p.name, 18)
                                    if (active) Text("  ● " + state.s("active"), color = C.green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Dim(p.url, 13)
                                if (active) Dim(state.s("exp") + ": " + (state.account?.expires?.ifBlank { "—" } ?: "…"), 13, C.green)
                            }
                        }
                        RowGap(8.dp) {
                            Pill(state.s("use"), onClick = { state.usePortal(p.id); state.home() }, color = C.green)
                            Pill("✎ " + state.s("edit"), onClick = { editing = p })
                            Pill("🗑 " + state.s("del"), onClick = { deleting = p }, color = Color(0xFFFF8A96))
                        }
                    }
                }
            }
        }
    }

    editing?.let { e ->
        PortalEditor(state, e, onDismiss = { editing = null }) { saved ->
            if (saved.id == 0L) state.addPortal(saved) else {
                state.savePortals(state.portals.map { if (it.id == saved.id) saved else it })
                if (saved.id == state.activePortal?.id) state.reload()
            }
            editing = null
        }
    }
    deleting?.let { d ->
        Dialog(onDismissRequest = { deleting = null }) {
            Column(Modifier.background(Color(0xFF1E0F55), RoundedCornerShape(22.dp)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Title(state.s("confirmDel"), 20)
                Dim("„" + d.name + "“ · " + state.s("confirmTxt"), 14, lines = 4)
                RowGap {
                    Pill(state.s("yes"), onClick = { state.savePortals(state.portals.filter { it.id != d.id }); deleting = null }, color = C.red)
                    Pill(state.s("cancel"), onClick = { deleting = null })
                }
            }
        }
    }
    if (qr) QrDialog(state) { qr = false }
}

@Composable
private fun Field(label: String, value: String, onChange: (String) -> Unit, password: Boolean = false, number: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else if (number) KeyboardType.Number else KeyboardType.Uri),
        colors = OutlinedTextFieldDefaults.colors(focusedTextColor = C.text, unfocusedTextColor = C.text, focusedBorderColor = C.gold, unfocusedBorderColor = C.glassBorder, focusedLabelColor = C.gold, unfocusedLabelColor = C.dim),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun PortalEditor(state: AppState, start: Portal, onDismiss: () -> Unit, onSave: (Portal) -> Unit) {
    var kind by remember { mutableStateOf(start.kind) }
    var name by remember { mutableStateOf(start.name) }
    var url by remember { mutableStateOf(start.url) }
    var user by remember { mutableStateOf(start.user) }
    var pass by remember { mutableStateOf(start.pass) }
    var mac by remember { mutableStateOf(start.mac.ifBlank { state.store.deviceMac }) }
    var err by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth(0.94f)
                .background(Brush.verticalGradient(listOf(Color(0xFF2A1670), Color(0xFF170A45))), RoundedCornerShape(26.dp))
                .border(1.5.dp, Brush.linearGradient(listOf(Color(0xFFFFC970), Color(0xFF8A5CFF), Color(0xFF4F86FF))), RoundedCornerShape(26.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.logo), null, Modifier.size(44.dp))
                Spacer(Modifier.width(12.dp))
                Title(if (start.id == 0L) state.s("addP") else state.s("editTitle"), 22)
            }
            RowGap(8.dp) {
                listOf(PortalKind.MAC to "Portal MAC", PortalKind.XTREAM to "Xtream", PortalKind.M3U to "M3U").forEach { (k, n) ->
                    FocusCard(onClick = { kind = k }, shape = RoundedCornerShape(50), selected = k == kind) {
                        Text(n, color = C.text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp))
                    }
                }
            }
            Field(state.s("pName"), name, { name = it })
            Field(state.s("pUrl"), url, { url = it; err = false })
            if (kind == PortalKind.MAC) Field("MAC", mac, { mac = it.uppercase() })
            if (kind == PortalKind.XTREAM) {
                Field(state.s("user"), user, { user = it })
                Field(state.s("pass"), pass, { pass = it }, password = true)
            }
            if (err) Text(state.s("errMac"), color = C.red, fontSize = 13.sp)
            RowGap {
                Pill(state.s("save"), primary = true, onClick = {
                    val u = url.trim()
                    val macOk = kind != PortalKind.MAC || Regex("^([0-9A-F]{2}:){5}[0-9A-F]{2}$").matches(mac.trim())
                    if (u.length < 10 || !macOk) {
                        err = true
                    } else {
                        onSave(start.copy(name = name.trim().ifBlank { "Portal" }, kind = kind, url = u, user = user.trim(), pass = pass.trim(), mac = if (kind == PortalKind.MAC) mac.trim() else ""))
                    }
                })
                Pill(state.s("cancel"), onClick = onDismiss)
            }
        }
    }
}

@Composable
fun QrDialog(state: AppState, onDismiss: () -> Unit) {
    val ip = remember { Qr.localIp() }
    val port = 8789
    val url = if (ip != null) "http://$ip:$port/" else null
    var received by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        val main = Handler(Looper.getMainLooper())
        val server = QrServer(port, { state.lang }, state.store.deviceMac) { p ->
            main.post {
                state.addPortal(p)
                received = p.name
            }
        }
        runCatching { server.start() }
        onDispose { runCatching { server.stop() } }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Row(
            Modifier.widthIn(max = 820.dp).fillMaxWidth(0.94f).background(Color(0xFF1E0F55), RoundedCornerShape(24.dp)).padding(24.dp),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(230.dp).background(Color.White, RoundedCornerShape(16.dp)).padding(10.dp), contentAlignment = Alignment.Center) {
                if (url != null) {
                    val bmp = remember(url) { Qr.bitmap(url, 420).asImageBitmap() }
                    Image(bmp, null, Modifier.fillMaxSize())
                } else Text("Wi-Fi ?", color = Color.Black)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Title(state.s("qrTitleTv"), 22)
                Dim("1. " + state.s("qrScan"), 15, lines = 2)
                Dim("2. " + state.s("qrPick"), 15, lines = 2)
                Dim("3. " + state.s("qrSend"), 15, lines = 2)
                if (url != null) Text(url, color = C.gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                val r = received
                if (r != null) Text("✓ " + state.s("sentOk") + " (" + r + ")", color = C.green, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                else Dim(state.s("qrWait"), 14, C.orange)
                Pill(if (r != null) state.s("ok") else state.s("cancel"), onClick = onDismiss, primary = r != null)
            }
        }
    }
}
