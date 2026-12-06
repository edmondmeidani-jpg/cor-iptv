package com.cor.iptv

import org.json.JSONArray
import org.json.JSONObject

enum class PortalKind { MAC, XTREAM, M3U }

data class Portal(
    val id: Long,
    val name: String,
    val kind: PortalKind,
    val url: String,
    val user: String = "",
    val pass: String = "",
    val mac: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("kind", kind.name).put("url", url)
        .put("user", user).put("pass", pass).put("mac", mac)

    companion object {
        fun fromJson(o: JSONObject) = Portal(
            id = o.optLong("id"),
            name = o.optString("name"),
            kind = runCatching { PortalKind.valueOf(o.optString("kind")) }.getOrDefault(PortalKind.M3U),
            url = o.optString("url"),
            user = o.optString("user"),
            pass = o.optString("pass"),
            mac = o.optString("mac"),
        )
    }
}

enum class Section { LIVE, MOVIES, SERIES }

data class Category(val id: String, val name: String) {
    val isAdult: Boolean
        get() {
            val n = name.lowercase()
            return n.contains("adult") || n.contains("xxx") || n.contains("18+") || n.contains("porn") || n.contains("+18")
        }
}

/** A playable or browsable entry: a live channel, a movie or a series. */
data class Item(
    val id: String,
    val name: String,
    val section: Section,
    val categoryId: String = "",
    val logo: String = "",
    val number: Int = 0,
    val url: String = "",
    val extension: String = "",
    val rating: String = "",
    val plot: String = "",
    val epgId: String = "",
    val cmd: String = "",
    val year: String = "",
    /** days of recorded programmes the portal keeps for this channel (catch-up / replay); 0 = none */
    val archive: Int = 0,
) {
    val key: String get() = section.name + ":" + id
    val isReplay: Boolean get() = id.startsWith("replay:")
}

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val url: String = "",
    val extension: String = "",
    val cmd: String = "",
)

data class EpgEntry(val start: String, val title: String, val end: String = "", val startMs: Long = 0L, val endMs: Long = 0L, val id: String = "", val archive: Boolean = false)

/** Formats a unix time (seconds) as HH:mm in this device's time zone. */
fun epgClock(sec: Long): String = if (sec <= 0) "" else java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(sec * 1000))

data class AccountInfo(val expires: String = "", val status: String = "", val activeCons: String = "", val maxCons: String = "")

object Json {
    fun portalsToString(list: List<Portal>): String = JSONArray().apply { list.forEach { put(it.toJson()) } }.toString()
    fun portalsFromString(s: String?): List<Portal> {
        if (s.isNullOrBlank()) return emptyList()
        return runCatching {
            val a = JSONArray(s)
            (0 until a.length()).map { Portal.fromJson(a.getJSONObject(it)) }
        }.getOrDefault(emptyList())
    }
}
