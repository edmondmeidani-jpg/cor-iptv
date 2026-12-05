package com.cor.iptv

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * COR SMART STABILITY ENGINE
 *
 * Watches the internet, the buffer, the memory, the video decoder and the stream errors,
 * picks the buffer for this device and network, and lowers the picture quality by itself
 * when the device or the connection can't keep up. Reconnecting is done by StreamController.
 */
class SmartEngine(private val ctx: Context) {
    /** Live readings for the status panel. */
    var network by mutableStateOf("—")
    var bandwidthKbps by mutableLongStateOf(0L)
    var bufferMs by mutableLongStateOf(0L)
    var ramFreeMb by mutableLongStateOf(0L)
    var ramTotalMb by mutableLongStateOf(0L)
    var decoder by mutableStateOf("—")
    var dropped by mutableIntStateOf(0)
    var rebuffers by mutableIntStateOf(0)
    var reconnects by mutableIntStateOf(0)
    var errors by mutableIntStateOf(0)
    var capHeight by mutableIntStateOf(0)
    var lastAction by mutableStateOf("")

    private val recentDrops = ArrayDeque<Pair<Long, Int>>()
    private val recentStalls = ArrayDeque<Long>()

    /** Buffer profile chosen from the device memory and the kind of connection. */
    data class Profile(val minMs: Int, val maxMs: Int, val startMs: Int, val afterStallMs: Int, val bytes: Int, val label: String)

    fun profile(): Profile {
        readMemory()
        readNetwork()
        val totalGb = ramTotalMb / 1024.0
        val lowRam = (ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
        var p = when {
            lowRam || totalGb in 0.01..1.6 -> Profile(10_000, 30_000, 500, 4_000, 32 * 1024 * 1024, "RAM ≤ 1.5 GB")
            totalGb < 3.0 -> Profile(15_000, 60_000, 500, 5_000, 64 * 1024 * 1024, "RAM ≤ 3 GB")
            else -> Profile(25_000, 90_000, 500, 5_000, 128 * 1024 * 1024, "RAM > 3 GB")
        }
        // Mobile data or a weak Wi-Fi: keep more in reserve and refill a bit more after a stall.
        if (network.startsWith("Mobile") || (bandwidthKbps in 1..8_000)) {
            p = p.copy(minMs = p.minMs + 10_000, maxMs = p.maxMs + 20_000, afterStallMs = p.afterStallMs + 1_500, label = p.label + " · " + network)
        } else {
            p = p.copy(label = p.label + " · " + network)
        }
        return p
    }

    fun readMemory() {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        ramFreeMb = mi.availMem / (1024 * 1024)
        ramTotalMb = mi.totalMem / (1024 * 1024)
    }

    fun readNetwork() {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        if (android.os.Build.VERSION.SDK_INT < 23) { network = "—"; return }
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        network = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile"
            else -> "Internet"
        }
        if (bandwidthKbps == 0L && caps != null) bandwidthKbps = caps.linkDownstreamBandwidthKbps.toLong()
    }

    /** Many dropped frames in 10 s = the decoder can't keep up: lower the quality one step. Returns the new cap or 0. */
    fun onDropped(count: Int, currentHeight: Int): Int {
        dropped += count
        val now = android.os.SystemClock.elapsedRealtime()
        recentDrops.addLast(now to count)
        while (recentDrops.isNotEmpty() && now - recentDrops.first().first > 10_000) recentDrops.removeFirst()
        if (recentDrops.sumOf { it.second } >= 60 && currentHeight > 720) {
            recentDrops.clear()
            return stepDown(currentHeight, "decoder")
        }
        return 0
    }

    /** Three stalls in two minutes = the connection is too slow for this quality: lower it one step. */
    fun onStall(currentHeight: Int): Int {
        rebuffers++
        val now = android.os.SystemClock.elapsedRealtime()
        recentStalls.addLast(now)
        while (recentStalls.isNotEmpty() && now - recentStalls.first() > 120_000) recentStalls.removeFirst()
        if (recentStalls.size >= 3 && currentHeight > 480) {
            recentStalls.clear()
            return stepDown(currentHeight, "network")
        }
        return 0
    }

    /** One quality step lower, for the Freeze Doctor. */
    fun lower(h: Int, why: String): Int = stepDown(h, why)

    private fun stepDown(h: Int, why: String): Int {
        val next = when {
            h > 1080 -> 1080
            h > 720 -> 720
            else -> 480
        }
        capHeight = next
        lastAction = "${h}p → ${next}p ($why)"
        return next
    }
}
