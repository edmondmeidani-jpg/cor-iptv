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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer

@Composable
fun PortalsScreen(state: AppState) {
    var editing by remember { mutableStateOf<Portal?>(null) }
    var deleting by remember { mutableStateOf<Portal?>(null) }
    var qr by remember { mutableStateOf(false) }
    val fr = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    fun add(kind: PortalKind) {
        editing = Portal(0L, "", kind, "http://", mac = if (kind == PortalKind.MAC) state.store.deviceMac else "")
    }
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Column(Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.verticalScroll(rememberScrollState()))) {
            // top bar with the device MAC
            Header(state, title = if (wide) null else state.s("portals"), showBack = state.portals.isNotEmpty())
            if (wide) {
                Row(Modifier.fillMaxWidth().padding(end = 40.dp, top = 6.dp), horizontalArrangement = Arrangement.End) {
                    Column(
                        Modifier.background(C.glassFill, RoundedCornerShape(18.dp)).border(1.2.dp, C.rim, RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        Text("Device MAC: " + state.store.deviceMac, color = C.text, fontSize = 16.sp)
                        if (state.portals.isNotEmpty()) Text(state.s("saved") + ": " + state.portals.size, color = C.dim, fontSize = 14.sp)
                    }
                }
            } else {
                Text("Device MAC: " + state.store.deviceMac, color = C.text, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            val types = listOf(
                Triple(PortalKind.MAC, PIcon.GLOBE, Triple(state.s("macPortal"), state.s("macPortalSub"), listOf(Color(0xFF9DB6FF), Color(0xFF3A52C8), Color(0xFFC98F4A)))),
                Triple(PortalKind.XTREAM, PIcon.KEY, Triple(state.s("xtream"), state.s("xtreamSub"), listOf(Color(0xFFF6D29A), Color(0xFF9A6A34), Color(0xFFB8344A)))),
                Triple(PortalKind.M3U, PIcon.DOC, Triple(state.s("m3u"), state.s("m3uSub"), listOf(Color(0xFFF2D7A6), Color(0xFF17958C), Color(0xFFD9A863)))),
            )
            val cardH = if (wide) (if (state.portals.isEmpty()) 260.dp else 190.dp) else 118.dp
            @Composable
            fun typeCard(i: Int, mod: Modifier) {
                val (kind, icon, t) = types[i]
                val (title, sub, cols) = t
                TypeCard(title, sub, icon, cols[0], cols[1], cols[2], cardH, wide, if (i == 0) mod.focusRequester(fr) else mod) { add(kind) }
            }
            if (wide) {
                if (state.portals.isEmpty()) Spacer(Modifier.weight(0.5f)) else Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 110.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    for (i in types.indices) typeCard(i, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (i in types.indices) typeCard(i, Modifier.fillMaxWidth())
                }
            }
            if (state.portals.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(state.s("saved"), color = C.gold, fontSize = if (wide) 24.sp else 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = if (wide) 52.dp else 18.dp))
                Spacer(Modifier.height(8.dp))
                val savedRow: @Composable () -> Unit = {
                    state.portals.forEach { p -> SavedPortal(state, p, wide, onEdit = { editing = p }, onDelete = { deleting = p }) }
                }
                if (wide) {
                    androidx.compose.foundation.lazy.LazyRow(Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 48.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        items(state.portals, key = { it.id }) { p -> SavedPortal(state, p, wide, onEdit = { editing = p }, onDelete = { deleting = p }) }
                    }
                } else {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { savedRow() }
                }
            }
            if (wide) Spacer(Modifier.weight(1f)) else Spacer(Modifier.height(14.dp))
            // "Scan with phone" only makes sense on the TV: on a phone the portal is typed right here.
            val pills = (if (wide) listOf<Pair<String, () -> Unit>>(state.s("scanPhone") to { qr = true }) else emptyList()) + listOf<Pair<String, () -> Unit>>(
                state.s("settings") to { state.go(Screen.SETTINGS) },
                state.s("language") + ": " + state.lang.uppercase() to { state.go(Screen.LANG) },
                state.s("exit") to { state.exitAsk = true },
            )
            if (wide) {
                Row(Modifier.fillMaxWidth().padding(start = 40.dp, end = 40.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    pills.forEach { (t, f) -> GlossPill(t, f, Modifier.weight(1f), big = true) }
                }
            } else {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    pills.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { (t, f) -> GlossPill(t, f, Modifier.weight(1f)) } } }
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
            Column(Modifier.glassPanel(24.dp).background(Color(0xE6151114)).padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Title(state.s("confirmDel"), 22)
                Dim("„" + d.name + "“ · " + state.s("confirmTxt"), 16, lines = 4)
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
private fun TypeCard(title: String, sub: String, icon: PIcon, light: Color, dark: Color, tint: Color, h: androidx.compose.ui.unit.Dp, wide: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    val sc by androidx.compose.animation.core.animateFloatAsState(if (focused) 1.05f else 1f, label = "type")
    val outer = RoundedCornerShape(30.dp)
    val inner = RoundedCornerShape(24.dp)
    Box(
        modifier.height(h)
            .graphicsLayer { scaleX = sc; scaleY = sc; shadowElevation = if (focused) 44f else 10f; shape = outer; ambientShadowColor = tint; spotShadowColor = tint }
            .clip(outer)
            .background(Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF))), outer)
            .border(1.5.dp, if (focused) tint else Color(0x55FFFFFF), outer)
            .clickable(interactionSource = src, indication = null, onClick = onClick)
            .padding(10.dp),
    ) {
        Box(
            Modifier.fillMaxSize().clip(inner)
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.4f), dark.copy(alpha = 0.5f), Color(0xCC1A1518))), inner)
                .border(if (focused) 4.dp else 2.5.dp, Brush.verticalGradient(listOf(Color(0xFFFFF1D6), tint, Color(0xFFE9C48A), tint)), inner),
        ) {
            Box(Modifier.fillMaxWidth().height(h / 2.4f).background(Brush.verticalGradient(listOf(Color(0x40FFFFFF), Color(0x00FFFFFF))), inner))
            if (wide) {
                Column(Modifier.fillMaxSize().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    PremiumIcon(icon, Modifier.size(h * 0.3f), light, dark)
                    Spacer(Modifier.height(h * 0.07f))
                    GoldTitle(title, if (h > 220.dp) 30 else 25)
                    Text(sub, color = C.white, fontSize = if (h > 220.dp) 18.sp else 15.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            } else {
                Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    PremiumIcon(icon, Modifier.size(54.dp), light, dark)
                    Spacer(Modifier.width(18.dp))
                    Column {
                        GoldTitle(title, 20)
                        Text(sub, color = C.white, fontSize = 15.sp, maxLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedPortal(state: AppState, p: Portal, wide: Boolean, onEdit: () -> Unit, onDelete: () -> Unit) {
    val active = p.id == state.activePortal?.id
    Column(
        (if (wide) Modifier.width(460.dp) else Modifier.fillMaxWidth()).glassPanel(22.dp)
            .then(if (active) Modifier.border(2.dp, C.gold, RoundedCornerShape(22.dp)) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val badge = when (p.kind) { PortalKind.MAC -> "MAC"; PortalKind.XTREAM -> "XT"; PortalKind.M3U -> "M3U" }
            Box(Modifier.size(48.dp).background(C.goldBrush, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                Text(badge, color = C.white, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Title(p.name, 20)
                    if (active) Text("  ● " + state.s("active"), color = C.green, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Dim(p.url, 14)
                if (active) Dim(state.s("exp") + ": " + (state.account?.expires?.ifBlank { "—" } ?: "…"), 14, C.green)
            }
        }
        RowGap(8.dp) {
            Pill(state.s("use"), onClick = { state.usePortal(p.id); state.home() }, primary = true)
            Pill("✎ " + state.s("edit"), onClick = onEdit)
            Pill("🗑 " + state.s("del"), onClick = onDelete, color = Color(0xFFE0485A))
        }
    }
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
                .background(Brush.verticalGradient(listOf(Color(0xF2342A2E), Color(0xF21A1518))), RoundedCornerShape(26.dp))
                .border(1.5.dp, C.rim, RoundedCornerShape(26.dp))
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BrandLogo(44.dp)
                Spacer(Modifier.width(12.dp))
                Title(if (start.id == 0L) state.s("addP") else state.s("editTitle"), 22)
            }
            RowGap(8.dp) {
                listOf(PortalKind.MAC to state.s("macPortal"), PortalKind.XTREAM to "Xtream", PortalKind.M3U to "M3U").forEach { (k, n) ->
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
            Modifier.widthIn(max = 820.dp).fillMaxWidth(0.94f).background(Brush.verticalGradient(listOf(Color(0xF2342A2E), Color(0xF21A1518))), RoundedCornerShape(24.dp)).border(1.5.dp, C.rim, RoundedCornerShape(24.dp)).padding(24.dp),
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
