package com.cor.iptv

import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import fi.iki.elonen.NanoHTTPD
import java.net.Inet4Address
import java.net.NetworkInterface

object Qr {
    fun bitmap(text: String, size: Int = 512): Bitmap {
        val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) for (y in 0 until size) bmp.setPixel(x, y, if (m.get(x, y)) Color.BLACK else Color.WHITE)
        return bmp
    }

    fun localIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }?.hostAddress
    }.getOrNull()
}

/**
 * Small web server on the TV. The phone scans the QR code, opens this page on the same Wi-Fi
 * and sends the portal details, which are added to the TV automatically.
 */
class QrServer(
    port: Int,
    private val lang: () -> String,
    private val defaultMac: String,
    private val onPortal: (Portal) -> Unit,
) : NanoHTTPD(port) {

    private fun s(k: String) = I18n.t(lang(), k)
    private fun esc(v: String) = v.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

    override fun serve(session: NanoHTTPD.IHTTPSession): NanoHTTPD.Response {
        if (session.method == NanoHTTPD.Method.POST) {
            val files = HashMap<String, String>()
            runCatching { session.parseBody(files) }
            @Suppress("DEPRECATION")
            val prm = session.parms
            val kind = when (prm["kind"]) { "mac" -> PortalKind.MAC; "xt" -> PortalKind.XTREAM; else -> PortalKind.M3U }
            val url = prm["url"].orEmpty().trim()
            if (url.isNotEmpty()) {
                onPortal(
                    Portal(
                        id = 0L,
                        name = prm["name"].orEmpty().trim().ifBlank { "Portal" },
                        kind = kind,
                        url = url,
                        user = prm["user"].orEmpty().trim(),
                        pass = prm["pass"].orEmpty().trim(),
                        mac = prm["mac"].orEmpty().trim(),
                    )
                )
                return page("<div class='ok'>✓</div><h2>" + esc(s("sentOk")) + "</h2><a class='btn' href='/'>+ " + esc(s("addP")) + "</a>")
            }
        }
        val form = """
            <h2>${esc(s("qrTitle"))}</h2>
            <div class='con'>● ${esc(s("connected"))}</div>
            <form method='post' action='/'>
              <div class='tabs'>
                <label><input type='radio' name='kind' value='mac' checked onclick='k()'> MAC</label>
                <label><input type='radio' name='kind' value='xt' onclick='k()'> Xtream</label>
                <label><input type='radio' name='kind' value='m3u' onclick='k()'> M3U</label>
              </div>
              <label>${esc(s("pName"))}<input name='name' placeholder='Portal'></label>
              <label>${esc(s("pUrl"))}<input name='url' placeholder='http://' required></label>
              <label class='mac'>MAC<input name='mac' value='${esc(defaultMac)}'></label>
              <label class='xt'>${esc(s("user"))}<input name='user' autocomplete='off'></label>
              <label class='xt'>${esc(s("pass"))}<input name='pass' type='password'></label>
              <button type='submit'>📺 ${esc(s("sendToTv"))}</button>
            </form>
            <script>function k(){var v=document.querySelector("input[name=kind]:checked").value;
            document.querySelectorAll('.mac').forEach(function(e){e.style.display=v=='mac'?'flex':'none'});
            document.querySelectorAll('.xt').forEach(function(e){e.style.display=v=='xt'?'flex':'none'});}k();</script>
        """.trimIndent()
        return page(form)
    }

    private fun page(body: String): NanoHTTPD.Response {
        val html = """<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'>
            <title>COR IPTV PREMIUM</title><style>
            body{margin:0;font-family:sans-serif;background:radial-gradient(80% 40% at 50% 0%,#3a1890,#170a45 60%,#0b0626);color:#f4f1ff;min-height:100vh;padding:20px;box-sizing:border-box}
            h1{font-size:22px}h1 b{color:#f0c48c}h2{font-size:22px}.con{padding:10px;border:1.5px solid #4fe0a5;border-radius:12px;color:#a8f5d6;margin-bottom:14px}
            form{display:flex;flex-direction:column;gap:12px}label{display:flex;flex-direction:column;gap:6px;font-size:13px;color:#c9c0f0}
            input{height:46px;border-radius:12px;border:1.5px solid rgba(220,200,255,.3);background:rgba(255,255,255,.07);color:#fff;font-size:16px;padding:0 12px}
            .tabs{display:flex;gap:6px}.tabs label{flex:1;flex-direction:row;align-items:center;justify-content:center;background:rgba(255,255,255,.07);border-radius:10px;height:42px;color:#fff;font-weight:bold}
            .tabs input{height:auto}button,.btn{display:block;text-align:center;text-decoration:none;height:54px;line-height:54px;border:0;border-radius:14px;background:linear-gradient(#ffd76a,#f0a92e);color:#1a1033;font-size:17px;font-weight:bold}
            .ok{font-size:80px;text-align:center;color:#4fe0a5}
            </style></head><body><h1><b>cor</b> iptv</h1>$body</body></html>"""
        return NanoHTTPD.newFixedLengthResponse(NanoHTTPD.Response.Status.OK, "text/html; charset=utf-8", html)
    }
}
