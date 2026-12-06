package com.cor.iptv

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.async

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

interface Provider {
    suspend fun account(): AccountInfo
    suspend fun categories(section: Section): List<Category>
    /** categoryId = "*" loads every item of the section. */
    suspend fun items(section: Section, categoryId: String): List<Item>
    suspend fun episodes(series: Item): List<Episode>
    suspend fun streamUrls(item: Item): List<String>
    suspend fun episodeUrls(series: Item, ep: Episode): List<String>
    suspend fun epg(item: Item): List<EpgEntry>
    /** How many movies / series / channels the whole list has, fetched cheaply; null when unknown. */
    suspend fun count(section: Section): Int? = null
    /** Programmes of one day (local time, [dayStart, dayEnd) in ms) for replay; archive=true when it can be watched again. */
    suspend fun archiveEpg(item: Item, dayStart: Long, dayEnd: Long): List<EpgEntry> = emptyList()
    /** Log in ahead of time so the first channel does not wait for it. */
    suspend fun warmUp() {}
    /** Addresses to watch a past programme again. */
    suspend fun archiveUrls(item: Item, e: EpgEntry): List<String> = emptyList()
    /** HTTP headers the stream server expects from the player. */
    fun playHeaders(): Map<String, String> = mapOf("User-Agent" to Net.PLAYER_UA)
}

object Providers {
    /** Small persistent memory (e.g. which address of a MAC portal answers), set by AppState. */
    @Volatile var kv: android.content.SharedPreferences? = null
    /** The provider of the portal in use (set by AppState); background work of other providers stops. */
    @Volatile var alive: Provider? = null
    /** Channels read so far while a big M3U list loads (0 = not loading), shown on the loading screen. */
    val m3uLoaded = androidx.compose.runtime.mutableIntStateOf(0)

    fun create(p: Portal, mac: String): Provider = when (p.kind) {
        PortalKind.XTREAM -> XtreamProvider(p)
        PortalKind.MAC -> StalkerProvider(p, p.mac.ifBlank { mac })
        PortalKind.M3U -> xtreamLink(p)?.let { XtreamLinkProvider(it, M3uProvider(p)) } ?: M3uProvider(p)
    }

    /** An M3U link of an Xtream panel (get.php?username=…&password=…): the same account through its fast API. */
    private fun xtreamLink(p: Portal): Portal? {
        val u = p.url.trim()
        if (!u.contains("/get.php", true)) return null
        val q = u.substringAfter('?', "")
        fun param(n: String) = q.split('&').firstOrNull { it.startsWith("$n=", true) }?.substringAfter('=')
            ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }.orEmpty()
        val user = param("username"); val pass = param("password")
        if (user.isBlank() || pass.isBlank()) return null
        return p.copy(url = u.substringBefore("/get.php"), user = user, pass = pass)
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    /** The form of an address without anything personal (host, file type, names of the parameters), for diagnostics. */
    fun shape(u: String): String {
        val t = u.trim()
        if (t.isEmpty()) return "(empty)"
        val pre = t.substringBefore("http", "").trim()
        val url = t.substring(t.indexOf("http").coerceAtLeast(0))
        val host = Regex("^https?://([^/?]+)").find(url)?.groupValues?.get(1) ?: return (pre + " " + url.take(12)).trim() + "…"
        val path = url.substringAfter(host).substringBefore('?')
        val last = path.substringAfterLast('/')
        val ext = last.substringAfterLast('.', "").take(5)
        val segs = path.trim('/').split('/').filter { it.isNotEmpty() }.size
        val keys = url.substringAfter('?', "").split('&').filter { it.isNotEmpty() }.joinToString(",") { kv ->
            val k = kv.substringBefore('='); val v = kv.substringAfter('=', "")
            k + if (v.isEmpty()) "=∅" else ""
        }
        return (if (pre.isNotEmpty()) "$pre " else "") + host + " /" + segs + "seg" + (if (ext.isNotEmpty()) " .$ext" else "") +
            (if (path.contains("/ch/")) " ch/" else "") + (if (keys.isNotEmpty()) " ?$keys" else "")
    }

    /** A real rating ("7.4"), or "" for N/A, 0 and junk. */
    fun rating(s: String?): String {
        val v = s?.trim()?.replace(',', '.')?.toDoubleOrNull() ?: return ""
        if (v <= 0.0 || v > 10.0) return ""
        return if (v == Math.floor(v)) v.toInt().toString() else "%.1f".format(Locale.US, v)
    }

    /** The release year (1950–2035) from the first field that has one, else from the title ("Film (2024)"). */
    fun year(name: String, vararg fields: String?): String {
        val re = Regex("(19[5-9]\\d|20[0-3]\\d)")
        for (f in fields) {
            val m = f?.let { re.find(it) }
            if (m != null) return m.value
        }
        return Regex("[(\\[ .-](19[5-9]\\d|20[0-3]\\d)[)\\] ]?").findAll(name).lastOrNull()?.groupValues?.get(1) ?: ""
    }

    fun fmtDate(ms: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date(ms))

    fun sortByNumber(list: List<Item>): List<Item> =
        list.sortedWith(compareBy<Item>({ if (it.number > 0) it.number else Int.MAX_VALUE }, { it.name.lowercase() }))
}

/** Parses a list answer that some panels send as an array and others as an object (or empty/garbage). */
private fun safeArray(text: String): JSONArray {
    val t = text.trim()
    return when {
        t.startsWith("[") -> runCatching { JSONArray(t) }.getOrDefault(JSONArray())
        t.startsWith("{") -> runCatching {
            val o = JSONObject(t)
            val a = JSONArray()
            o.keys().forEach { k -> o.optJSONObject(k)?.let { a.put(it) } }
            a
        }.getOrDefault(JSONArray())
        else -> JSONArray()
    }
}

private fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optJSONObject(it) }
}

/* ---------------------------------------------------------------- Xtream Codes */

class XtreamProvider(private val p: Portal) : Provider {
    private val base: String = p.url.trim().trimEnd('/').let { u ->
        val withScheme = if (u.startsWith("http")) u else "http://$u"
        withScheme.substringBefore("/player_api.php").substringBefore("/get.php").trimEnd('/')
    }
    private val auth = "username=" + Providers.enc(p.user) + "&password=" + Providers.enc(p.pass)
    private fun api(action: String = "", extra: String = "") =
        "$base/player_api.php?$auth" + (if (action.isNotEmpty()) "&action=$action" else "") + extra

    /** Streaming host announced by the panel (often different from the API host behind Cloudflare). */
    private var serverBases: List<String>? = null
    /** time zone of the panel: replay addresses use the server's local time */
    @Volatile private var serverTz: String? = null

    override suspend fun account(): AccountInfo {
        val o = JSONObject(Net.get(api()))
        readServer(o)
        val ui = o.optJSONObject("user_info") ?: return AccountInfo()
        if (ui.optInt("auth", 1) == 0) throw IllegalStateException("auth")
        val exp = ui.optString("exp_date", "")
        val date = exp.toLongOrNull()?.let { Providers.fmtDate(it * 1000L) } ?: ""
        return AccountInfo(date, ui.optString("status", ""), ui.optString("active_cons", ""), ui.optString("max_connections", ""))
    }

    private fun readServer(o: JSONObject) {
        val si = o.optJSONObject("server_info") ?: run { serverBases = emptyList(); return }
        si.optString("timezone").takeIf { it.isNotBlank() }?.let { serverTz = it }
        val host = si.optString("url").trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val out = ArrayList<String>()
        if (host.isNotBlank()) {
            val port = si.optString("port").trim()
            val https = si.optString("https_port").trim()
            val proto = si.optString("server_protocol", "http").trim().ifBlank { "http" }
            if (proto == "https" && https.isNotBlank()) out += "https://$host:$https"
            if (port.isNotBlank()) out += "http://$host:$port"
            out += "http://$host"
        }
        serverBases = out.map { it.trimEnd('/') }.filter { it != base }.distinct()
    }

    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @Volatile private var basesLoading = false
    @Volatile private var patternsLoading = false

    /** The login address first; the server's other addresses are learned in the background, never before a channel starts. */
    private fun bases(): List<String> {
        if (serverBases == null && !basesLoading) {
            basesLoading = true
            bg.launch { runCatching { readServer(JSONObject(Net.get(api()))) }; basesLoading = false }
        }
        return listOf(base) + (serverBases ?: emptyList())
    }

    /** Address patterns from the provider's own list: fetched once in the background, used as extra fallbacks. */
    private fun cachedPatterns(): List<String> {
        m3uPatterns?.let { return it }
        if (!patternsLoading) {
            patternsLoading = true
            bg.launch { runCatching { m3uPatterns() }; patternsLoading = false }
        }
        return emptyList()
    }

    /** Stream address patterns taken from the provider's own M3U list (get.php). */
    private var m3uPatterns: List<String>? = null

    private suspend fun m3uPatterns(): List<String> {
        m3uPatterns?.let { return it }
        val out = ArrayList<String>()
        for (output in listOf("ts", "m3u8")) {
            runCatching {
                val txt = Net.head("$base/get.php?$auth&type=m3u_plus&output=$output", 48_000)
                txt.lineSequence().map { it.trim() }
                    .filter { it.startsWith("http") && !it.contains("/movie/") && !it.contains("/series/") }
                    .take(3)
                    .forEach { line ->
                        // turn ".../123456.ts" into a pattern with {id}
                        val m = Regex("^(.*/)(\\d+)(\\.[a-z0-9]+)?(\\?.*)?$").find(line)
                        if (m != null) out += m.groupValues[1] + "{id}" + m.groupValues[3] + m.groupValues[4]
                    }
            }
        }
        m3uPatterns = out.distinct()
        return m3uPatterns!!
    }

    override suspend fun categories(section: Section): List<Category> {
        val action = when (section) {
            Section.LIVE -> "get_live_categories"
            Section.MOVIES -> "get_vod_categories"
            Section.SERIES -> "get_series_categories"
        }
        return safeArray(Net.get(api(action))).objects().map {
            Category(it.optString("category_id"), it.optString("category_name"))
        }
    }

    override suspend fun items(section: Section, categoryId: String): List<Item> {
        val cat = if (categoryId == "*") "" else "&category_id=" + Providers.enc(categoryId)
        return when (section) {
            Section.LIVE -> Providers.sortByNumber(safeArray(Net.get(api("get_live_streams", cat))).objects().map {
                Item(
                    id = it.optString("stream_id"), name = it.optString("name"), section = section,
                    categoryId = it.optString("category_id"), logo = it.optString("stream_icon"),
                    number = it.optInt("num", 0), epgId = it.optString("epg_channel_id"),
                    archive = if (it.optInt("tv_archive", 0) == 1) it.optInt("tv_archive_duration", 7).coerceIn(1, 30) else 0,
                )
            })
            Section.MOVIES -> safeArray(Net.get(api("get_vod_streams", cat))).objects().map {
                Item(
                    id = it.optString("stream_id"), name = it.optString("name"), section = section,
                    categoryId = it.optString("category_id"), logo = it.optString("stream_icon"),
                    number = it.optInt("num", 0), rating = Providers.rating(it.optString("rating")),
                    extension = it.optString("container_extension", "mp4"),
                    year = Providers.year(it.optString("name"), it.optString("year"), it.optString("release_date"), it.optString("releasedate")),
                )
            }
            Section.SERIES -> safeArray(Net.get(api("get_series", cat))).objects().map {
                Item(
                    id = it.optString("series_id"), name = it.optString("name"), section = section,
                    categoryId = it.optString("category_id"), logo = it.optString("cover"),
                    number = it.optInt("num", 0), rating = Providers.rating(it.optString("rating")), plot = it.optString("plot"),
                    year = Providers.year(it.optString("name"), it.optString("year"), it.optString("releaseDate"), it.optString("release_date")),
                )
            }
        }
    }

    override suspend fun count(section: Section): Int? {
        val (action, needle) = when (section) {
            Section.LIVE -> "get_live_streams" to "\"stream_id\""
            Section.MOVIES -> "get_vod_streams" to "\"stream_id\""
            Section.SERIES -> "get_series" to "\"series_id\""
        }
        return Net.countOccurrences(api(action), needle)
    }

    override suspend fun episodes(series: Item): List<Episode> {
        val o = JSONObject(Net.get(api("get_series_info", "&series_id=" + Providers.enc(series.id))))
        val eps = o.optJSONObject("episodes") ?: return emptyList()
        val out = ArrayList<Episode>()
        eps.keys().forEach { season ->
            eps.optJSONArray(season).objects().forEach { e ->
                out += Episode(
                    id = e.optString("id"),
                    season = e.optInt("season", season.toIntOrNull() ?: 1),
                    number = e.optInt("episode_num", 0),
                    title = e.optString("title"),
                    extension = e.optString("container_extension", "mp4"),
                )
            }
        }
        return out.sortedWith(compareBy({ it.season }, { it.number }))
    }

    private fun u() = Providers.enc(p.user) + "/" + Providers.enc(p.pass)

    override suspend fun streamUrls(item: Item): List<String> {
        val direct = bases().flatMap { b ->
            when (item.section) {
                // Direct TS first: it starts fastest. HLS (.m3u8) is the fallback; the learned "recipe" keeps whichever works.
                Section.LIVE -> listOf("$b/live/${u()}/${item.id}.ts", "$b/live/${u()}/${item.id}.m3u8", "$b/${u()}/${item.id}")
                Section.MOVIES -> listOf("$b/movie/${u()}/${item.id}.${item.extension.ifBlank { "mp4" }}")
                Section.SERIES -> emptyList()
            }
        }
        // Direct addresses first (they start at once); the provider-list patterns are only extra fallbacks.
        val fromList = if (item.section == Section.LIVE) cachedPatterns().map { it.replace("{id}", item.id) } else emptyList()
        return (direct + fromList).distinct()
    }

    override suspend fun episodeUrls(series: Item, ep: Episode): List<String> =
        bases().map { b -> "$b/series/${u()}/${ep.id}.${ep.extension.ifBlank { "mp4" }}" }

    override suspend fun epg(item: Item): List<EpgEntry> {
        val o = JSONObject(Net.get(api("get_short_epg", "&stream_id=" + item.id + "&limit=10")))
        return o.optJSONArray("epg_listings").objects().map {
            val t = it.optString("title")
            val title = runCatching { String(Base64.decode(t, Base64.DEFAULT)) }.getOrDefault(t)
            val s = it.optString("start_timestamp").toLongOrNull() ?: 0L
            val e = it.optString("stop_timestamp").toLongOrNull() ?: 0L
            // times in this device's time zone when the portal gives timestamps
            val start = if (s > 0) epgClock(s) else it.optString("start").let { x -> if (x.length >= 16) x.substring(11, 16) else x }
            EpgEntry(start, title, epgClock(e), s * 1000, e * 1000)
        }
    }

    override suspend fun archiveEpg(item: Item, dayStart: Long, dayEnd: Long): List<EpgEntry> {
        val o = JSONObject(Net.get(api("get_simple_data_table", "&stream_id=" + item.id)))
        val now = System.currentTimeMillis()
        return o.optJSONArray("epg_listings").objects().mapNotNull {
            val s = (it.optString("start_timestamp").toLongOrNull() ?: 0L) * 1000
            val e = (it.optString("stop_timestamp").toLongOrNull() ?: 0L) * 1000
            if (s < dayStart || s >= dayEnd) return@mapNotNull null
            val t = it.optString("title")
            val title = runCatching { String(Base64.decode(t, Base64.DEFAULT)) }.getOrDefault(t)
            val arch = e in 1 until now && (it.optInt("has_archive", 0) == 1 || item.archive > 0)
            EpgEntry(epgClock(s / 1000), title, epgClock(e / 1000), s, e, it.optString("id"), arch)
        }.distinctBy { it.startMs }.sortedBy { it.startMs }
    }

    override suspend fun archiveUrls(item: Item, e: EpgEntry): List<String> {
        if (serverTz == null) runCatching { readServer(JSONObject(Net.get(api()))) }
        val tz = runCatching { java.util.TimeZone.getTimeZone(serverTz ?: "UTC") }.getOrDefault(java.util.TimeZone.getDefault())
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).apply { timeZone = tz }
        val start = fmt.format(java.util.Date(e.startMs))
        val dur = (((e.endMs - e.startMs) / 60_000L) + 1).coerceIn(1, 600)
        val u = Providers.enc(p.user); val pw = Providers.enc(p.pass)
        val out = ArrayList<String>()
        (listOf(base) + (serverBases ?: emptyList())).distinct().forEach { b ->
            out += "$b/timeshift/$u/$pw/$dur/$start/${item.id}.ts"
        }
        out += "$base/streaming/timeshift.php?username=$u&password=$pw&stream=${item.id}&start=$start&duration=$dur"
        return out
    }
}

/* ---------------------------------------------------------------- MAC / Stalker portal */

class StalkerProvider(private val p: Portal, private val mac: String) : Provider {
    private val root: String = p.url.trim().let { if (it.startsWith("http")) it else "http://$it" }.trimEnd('/')
    private val endpoints: List<String> = run {
        val origin = Regex("^(https?://[^/]+)").find(root)?.value ?: root
        val list = ArrayList<String>()
        if (root.contains("stalker_portal")) list += root.substringBefore("stalker_portal") + "stalker_portal/server/load.php"
        if (root.endsWith(".php")) list += root
        list += root.removeSuffix("/c") + "/portal.php"
        list += "$origin/portal.php"
        list += "$origin/stalker_portal/server/load.php"
        list += "$origin/c/portal.php"
        list.distinct()
    }
    @Volatile private var endpoint: String? = null
    @Volatile private var token: String = ""
    private val authMutex = kotlinx.coroutines.sync.Mutex()
    private var liveAll: List<Item>? = null
    private val tmpLink = java.util.concurrent.ConcurrentHashMap<String, Boolean>()
    private val liveMutex = kotlinx.coroutines.sync.Mutex()

    override fun playHeaders(): Map<String, String> = headers() - "Authorization"

    private fun headers(): Map<String, String> {
        val h = HashMap<String, String>()
        h["User-Agent"] = "Mozilla/5.0 (QtEmbedded; U; Linux; C) AppleWebKit/533.3 (KHTML, like Gecko) MAG200 stbapp ver: 2 rev: 250 Safari/533.3"
        h["X-User-Agent"] = "Model: MAG250; Link: WiFi"
        h["Cookie"] = "mac=" + Providers.enc(mac) + "; stb_lang=en; timezone=Europe%2FParis"
        h["Referer"] = "$root/"
        if (token.isNotEmpty()) h["Authorization"] = "Bearer $token"
        return h
    }

    private suspend fun call(query: String): JSONObject {
        ensureAuth()
        startWatchdog()
        val first = runCatching { Net.get(endpoint + "?" + query + "&JsHttpRequest=1-xml", headers()) }
        val txt = first.getOrNull()
        // The portal session expires after a while (other apps simply log in again): then the answer is
        // "Authorization failed" / an HTTP error / no "js" at all, and every link it gives is refused (444).
        val ok = txt != null && !txt.contains("Authorization failed", true) && runCatching { JSONObject(txt).has("js") }.getOrDefault(false)
        if (ok) return JSONObject(txt!!)
        token = ""
        ensureAuth()
        return JSONObject(Net.get(endpoint + "?" + query + "&JsHttpRequest=1-xml", headers()))
    }

    private suspend fun ensureAuth() {
        if (endpoint != null && token.isNotEmpty()) return
        authMutex.withLock {
            if (endpoint != null && token.isNotEmpty()) return
            // Always the portal addresses in their fixed order (like before 2.6.3). A remembered address could be a
            // secondary one that answers the login but gives links the stream server does not accept.
            Providers.kv?.edit()?.remove("ep_" + root)?.apply()
            val order = endpoints
            var lastError: Exception? = null
            for (e in order) {
                try {
                    val txt = Net.get("$e?type=stb&action=handshake&token=&JsHttpRequest=1-xml", headers())
                    val js = JSONObject(txt).optJSONObject("js") ?: continue
                    val tk = js.optString("token")
                    if (tk.isBlank()) continue
                    endpoint = e
                    token = tk
                    // second step of the login (the profile of the box); a slow answer must not undo the login
                    try {
                        Net.get(
                            "$e?type=stb&action=get_profile&hd=1&ver=ImageDescription%3A+0.2.18-r23-250&num_banks=2&stb_type=MAG250&image_version=218&video_out=hdmi&auth_second_step=1&hw_version=1.7-BD-00&not_valid_token=0&JsHttpRequest=1-xml",
                            headers(),
                        )
                    } catch (ex: Exception) {
                        if (ex is kotlinx.coroutines.CancellationException) throw ex
                    }
                    return
                } catch (ex: Exception) {
                    if (ex is kotlinx.coroutines.CancellationException) throw ex
                    lastError = ex
                }
            }
            throw lastError ?: IllegalStateException("portal")
        }
    }

    override suspend fun warmUp() { runCatching { ensureAuth() } }

    // Like a real MAG box / StbEmu: tell the portal every minute that the box is still on (watchdog). Without it
    // the portal marks the session as gone after some minutes and the links it gives are then refused - channels
    // open for a while and then stop opening. Only a ping: it never logs in again by itself (that replaced the
    // session while a channel was starting); a gone session is renewed by the next portal call (call()).
    private val bg = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @Volatile private var watchdog: kotlinx.coroutines.Job? = null
    @Volatile private var lastUse = 0L
    private fun startWatchdog() {
        lastUse = System.currentTimeMillis()
        if (watchdog?.isActive == true) return
        watchdog = bg.launch {
            while (true) {
                kotlinx.coroutines.delay(60_000)
                // stop when another portal is in use or the app has not used this one for 30 minutes
                if (Providers.alive !== this@StalkerProvider || System.currentTimeMillis() - lastUse > 30 * 60_000L) break
                val ep = endpoint ?: continue
                if (token.isEmpty()) continue
                val t = runCatching {
                    Net.get("$ep?type=watchdog&action=get_events&cur_play_type=1&event_active_id=0&init=0&JsHttpRequest=1-xml", headers())
                }.getOrNull()
                if (t != null && t.contains("Authorization failed", true)) {
                    Diag.log("MAC watchdog: session gone, next call logs in again")
                    token = ""
                }
            }
        }
    }

    override suspend fun account(): AccountInfo {
        val js = call("type=account_info&action=get_main_info").optJSONObject("js") ?: return AccountInfo()
        val raw = js.optString("end_date").ifBlank { js.optString("phone") }.ifBlank { js.optString("expire_billing_date") }
        val m = Regex("(\\d{4})-(\\d{2})-(\\d{2})").find(raw)
        val date = if (m != null) "${m.groupValues[3]}.${m.groupValues[2]}.${m.groupValues[1]}" else raw
        return AccountInfo(date, "")
    }

    override suspend fun categories(section: Section): List<Category> {
        val q = when (section) {
            Section.LIVE -> "type=itv&action=get_genres"
            Section.MOVIES -> "type=vod&action=get_categories"
            Section.SERIES -> "type=series&action=get_categories"
        }
        return call(q).optJSONArray("js").objects()
            .filter { it.optString("id") != "*" }
            .map { Category(it.optString("id"), it.optString("title")) }
    }

    override suspend fun items(section: Section, categoryId: String): List<Item> {
        if (section == Section.LIVE) {
            // The full channel list is big (thousands of channels): download it ONCE and keep it;
            // every country / category afterwards is just a filter, so it opens at once.
            val all = liveMutex.withLock {
                liveAll ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val data = call("type=itv&action=get_all_channels").optJSONObject("js")?.optJSONArray("data").objects()
                    // MAG boxes ask the portal for a temporary link only when the channel says so
                    // (use_http_tmp_link / use_load_balancing); otherwise they play the channel's own address.
                    data.forEach { o ->
                        fun on(k: String) = o.optString(k) == "1" || o.optInt(k, 0) == 1
                        tmpLink[o.optString("id")] = on("use_http_tmp_link") || on("use_load_balancing")
                    }
                    Providers.sortByNumber(data.map {
                        Item(
                            id = it.optString("id"), name = it.optString("name"), section = section,
                            categoryId = it.optString("tv_genre_id"), logo = it.optString("logo"),
                            number = it.optInt("number", 0), cmd = it.optString("cmd"),
                            archive = if (it.optString("tv_archive") == "1" || it.optInt("tv_archive", 0) == 1)
                                it.optInt("tv_archive_duration", 168).let { d -> if (d > 30) d / 24 else d }.coerceIn(1, 30) else 0,
                        )
                    })
                }.also { liveAll = it }
            }
            return if (categoryId == "*") all else all.filter { it.categoryId == categoryId }
        }
        val type = if (section == Section.MOVIES) "vod" else "series"
        val cat = if (categoryId == "*") "*" else categoryId
        fun conv(o: JSONObject) = Item(
            id = o.optString("id"), name = o.optString("name"), section = section,
            categoryId = categoryId, logo = o.optString("screenshot_uri"),
            rating = Providers.rating(o.optString("rating_imdb")), plot = o.optString("description"), cmd = o.optString("cmd"),
            year = Providers.year(o.optString("name"), o.optString("year")),
        )
        fun q(page: Int) = "type=$type&action=get_ordered_list&category=" + Providers.enc(cat) + "&sortby=added&p=$page"
        // first page tells how many pages there are; the next ones are fetched all at the same time
        val first = call(q(1)).optJSONObject("js") ?: return emptyList()
        val out = ArrayList<Item>()
        first.optJSONArray("data").objects().forEach { out += conv(it) }
        val total = first.optInt("total_items", 0)
        val per = first.optInt("max_page_items", 14).coerceAtLeast(1)
        val pages = minOf(8, (total + per - 1) / per)
        if (pages > 1) {
            val rest = kotlinx.coroutines.coroutineScope {
                (2..pages).map { pg -> async { runCatching { call(q(pg)).optJSONObject("js")?.optJSONArray("data").objects() }.getOrDefault(emptyList()) } }.map { it.await() }
            }
            rest.forEach { l -> l.forEach { out += conv(it) } }
        }
        return out
    }

    override suspend fun count(section: Section): Int? {
        if (section == Section.LIVE) return null
        val type = if (section == Section.MOVIES) "vod" else "series"
        val js = call("type=$type&action=get_ordered_list&category=*&sortby=added&p=1").optJSONObject("js") ?: return null
        return js.optInt("total_items", -1).takeIf { it >= 0 }
    }

    override suspend fun episodes(series: Item): List<Episode> {
        val js = call("type=series&action=get_ordered_list&movie_id=" + Providers.enc(series.id) + "&season_id=0&episode_id=0")
            .optJSONObject("js") ?: return emptyList()
        val out = ArrayList<Episode>()
        js.optJSONArray("data").objects().forEachIndexed { si, season ->
            val sNum = Regex("(\\d+)").find(season.optString("name"))?.value?.toIntOrNull() ?: (si + 1)
            val eps = season.optJSONArray("series")
            val cmd = season.optString("cmd")
            if (eps != null) {
                for (i in 0 until eps.length()) {
                    val n = eps.optInt(i)
                    out += Episode(id = season.optString("id") + ":" + n, season = sNum, number = n, title = "E$n", cmd = cmd)
                }
            }
        }
        return out
    }

    private fun clean(c: String) = c.trim().removePrefix("ffmpeg ").removePrefix("auto ").removePrefix("ffrt ").trim()
    /** A real address the player can open (not empty, not a localhost placeholder, not missing the stream). */
    private fun playable(c: String) = c.startsWith("http") && !c.contains("localhost") && !c.endsWith("stream=") && !c.contains("stream=&")

    private suspend fun link(type: String, cmd: String, extra: String = "", relogin: Boolean = true): String {
        val q = "type=$type&action=create_link&cmd=" + Providers.enc(cmd) + "&series=" + extra.removePrefix("&series=") +
            "&forced_storage=undefined&disable_ad=0&download=0&force_ch_link_check=0"
        var c = clean(call(q).optJSONObject("js")?.optString("cmd").orEmpty())
        // no real address back (session gone or a placeholder like http://localhost/…): log in again and ask once more
        if (!playable(c) && relogin) {
            token = ""
            c = clean(call(q).optJSONObject("js")?.optString("cmd").orEmpty())
        }
        Diag.log("MAC link $type: " + Providers.shape(cmd) + " → " + Providers.shape(c))
        return c
    }

    /**
     * The addresses to open for one channel / film, like a MAG box: the channel's own address when the portal does
     * not ask for a temporary link, otherwise a fresh link from the portal; the other one is kept as a second way.
     */
    private suspend fun urlsFor(type: String, cmd: String, extra: String, live: Item?): List<String> {
        val direct = clean(cmd).takeIf { playable(it) }
        if (live != null && direct != null && tmpLink[live.id] == false) {
            // the box plays this address as it is; a portal link is kept only as the second way
            Diag.log("MAC $type: channel address first (" + Providers.shape(direct) + ")")
            val alt = runCatching { link(type, cmd, extra, relogin = false) }.getOrNull()?.takeIf { playable(it) && it != direct }
            return listOfNotNull(direct, alt)
        }
        val made = try { link(type, cmd, extra) } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (direct == null) throw e
            Diag.log("MAC link failed (" + (e.message ?: "?") + "), using the channel address")
            ""
        }
        return when {
            playable(made) && direct != null && made != direct -> listOf(made, direct)
            playable(made) -> listOf(made)
            direct != null -> listOf(direct)
            made.isNotBlank() -> listOf(made)
            else -> emptyList()
        }
    }

    override suspend fun streamUrls(item: Item): List<String> = when (item.section) {
        Section.LIVE -> urlsFor("itv", item.cmd, "", item)
        else -> urlsFor("vod", item.cmd, "", null)
    }

    override suspend fun episodeUrls(series: Item, ep: Episode): List<String> =
        urlsFor("vod", ep.cmd, "&series=" + ep.number, null)

    override suspend fun epg(item: Item): List<EpgEntry> {
        val arr = call("type=itv&action=get_short_epg&ch_id=" + Providers.enc(item.id) + "&size=10").optJSONArray("js")
        return arr.objects().map {
            val s = it.optLong("start_timestamp", 0L)
            val e = it.optLong("stop_timestamp", 0L)
            val t = if (s > 0) epgClock(s) else it.optString("t_time").ifBlank { it.optString("time").let { x -> if (x.length >= 16) x.substring(11, 16) else x } }
            val end = if (e > 0) epgClock(e) else it.optString("t_time_to")
            EpgEntry(t, it.optString("name"), end, s * 1000, e * 1000)
        }
    }

    override suspend fun archiveEpg(item: Item, dayStart: Long, dayEnd: Long): List<EpgEntry> {
        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(dayStart + 12 * 3_600_000L))
        val now = System.currentTimeMillis()
        val out = ArrayList<EpgEntry>()
        var page = 1
        while (page <= 12) {
            val js = call("type=itv&action=get_simple_data_table&ch_id=" + Providers.enc(item.id) + "&date=" + date + "&p=" + page).optJSONObject("js") ?: break
            val data = js.optJSONArray("data").objects()
            data.forEach {
                val s = it.optLong("start_timestamp", 0L) * 1000
                val e = it.optLong("stop_timestamp", 0L) * 1000
                if (s in dayStart until dayEnd) {
                    val arch = e in 1 until now && (it.optInt("mark_archive", 0) == 1 || item.archive > 0)
                    out += EpgEntry(epgClock(s / 1000), it.optString("name"), epgClock(e / 1000), s, e, it.optString("id"), arch)
                }
            }
            val total = js.optInt("total_items", 0)
            val per = js.optInt("max_page_items", 10).coerceAtLeast(1)
            if (data.isEmpty() || page * per >= total) break
            page++
        }
        return out.distinctBy { it.startMs }.sortedBy { it.startMs }
    }

    override suspend fun archiveUrls(item: Item, e: EpgEntry): List<String> =
        if (e.id.isBlank()) emptyList() else listOf(link("tv_archive", "auto /media/" + e.id + ".mpg"))
}

/* ---------------------------------------------------------------- M3U playlist */

class M3uProvider(private val p: Portal) : Provider {
    private var cache: List<Item>? = null
    private var cats: Map<Section, List<Category>> = emptyMap()

    private val loadMutex = kotlinx.coroutines.sync.Mutex()

    // One download at a time (the home asks several sections at once), read line by line straight from the
    // network (a big list never sits in memory as one huge text) and parsed off the screen thread, so the app
    // never freezes while a list loads.
    private suspend fun load(): List<Item> {
        cache?.let { return it }
        return loadMutex.withLock {
            cache?.let { return@withLock it }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { parse() }
        }
    }

    private suspend fun parse(): List<Item> {
        val items = ArrayList<Item>()
        val catSets = HashMap<Section, LinkedHashMap<String, Category>>()
        var info: String? = null
        var idx = 0
        fun attr(inf: String, n: String): String {
            val key = "$n=\""
            val i = inf.indexOf(key, ignoreCase = true)
            if (i < 0) return ""
            val e = inf.indexOf('"', i + key.length)
            return if (e < 0) "" else inf.substring(i + key.length, e)
        }
        fun line(raw: String) {
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF", true) -> { info = line }
                line.isEmpty() || line.startsWith("#") -> Unit
                else -> {
                    val inf = info ?: ""
                    // the name is after the last comma that is outside the quoted attributes
                    var cut = -1
                    var inQ = false
                    for (k in inf.indices) {
                        val ch = inf[k]
                        if (ch == '"') inQ = !inQ else if (ch == ',' && !inQ) { cut = k; break }
                    }
                    if (cut < 0) cut = inf.lastIndexOf(',')
                    val name = (if (cut >= 0) inf.substring(cut + 1) else "").trim().ifBlank { "Channel ${idx + 1}" }
                    val group = attr(inf, "group-title").ifBlank { "—" }
                    val lower = line.lowercase()
                    val section = when {
                        lower.contains("/movie/") -> Section.MOVIES
                        lower.contains("/series/") -> Section.SERIES
                        else -> Section.LIVE
                    }
                    val catId = section.name + "|" + group
                    catSets.getOrPut(section) { LinkedHashMap() }.getOrPut(catId) { Category(catId, group) }
                    idx++
                    items += Item(
                        id = idx.toString(), name = name, section = section, categoryId = catId,
                        logo = attr(inf, "tvg-logo"), number = attr(inf, "tvg-chno").toIntOrNull() ?: idx,
                        url = line, epgId = attr(inf, "tvg-id"),
                    )
                    info = null
                }
            }
        }
        Providers.m3uLoaded.intValue = 0
        var first = true
        try { Net.eachLine(p.url.trim()) { raw ->
            if (first && raw.isNotBlank()) {
                first = false
                // a login / error web page instead of a list: say so instead of reading it as channels
                if (raw.trimStart().startsWith("<")) throw IllegalStateException("M3U: link does not return a playlist")
            }
            val before = idx
            line(raw)
            if (idx != before && idx % 2000 == 0) Providers.m3uLoaded.intValue = idx
        } } finally { Providers.m3uLoaded.intValue = 0 }
        if (items.isEmpty()) throw java.io.IOException("M3U: empty or invalid playlist")
        cats = catSets.mapValues { it.value.values.toList() }
        cache = items
        return items
    }

    override suspend fun account(): AccountInfo {
        load()
        return AccountInfo()
    }

    override suspend fun categories(section: Section): List<Category> {
        load()
        return cats[section] ?: emptyList()
    }

    override suspend fun items(section: Section, categoryId: String): List<Item> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
        val all = load().filter { it.section == section && (categoryId == "*" || it.categoryId == categoryId) }
        if (section == Section.LIVE) Providers.sortByNumber(all) else all
    }

    // totals for the home tiles, from the list already read (no second download)
    override suspend fun count(section: Section): Int? = load().count { it.section == section }

    override suspend fun episodes(series: Item): List<Episode> =
        listOf(Episode(id = series.id, season = 1, number = 1, title = series.name, url = series.url))

    override suspend fun streamUrls(item: Item): List<String> = listOf(item.url)

    override suspend fun episodeUrls(series: Item, ep: Episode): List<String> = listOf(ep.url.ifBlank { series.url })

    override suspend fun epg(item: Item): List<EpgEntry> = emptyList()
}


/**
 * An M3U link that belongs to an Xtream panel: opened through the panel's API (categories load on demand, no
 * huge list download, EPG and replay). If the API does not answer, the plain M3U list is used instead.
 */
class XtreamLinkProvider(xtreamPortal: Portal, private val m3u: M3uProvider) : Provider {
    private val xtream = XtreamProvider(xtreamPortal)
    @Volatile private var chosen: Provider? = null
    private val pickMutex = kotlinx.coroutines.sync.Mutex()
    private suspend fun pick(): Provider = chosen ?: pickMutex.withLock {
        chosen ?: (try { xtream.account(); xtream } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            m3u
        }).also { chosen = it }
    }
    override suspend fun account(): AccountInfo = pick().let { if (it === xtream) xtream.account() else m3u.account() }
    override suspend fun categories(section: Section) = pick().categories(section)
    override suspend fun items(section: Section, categoryId: String) = pick().items(section, categoryId)
    override suspend fun episodes(series: Item) = pick().episodes(series)
    override suspend fun streamUrls(item: Item) = pick().streamUrls(item)
    override suspend fun episodeUrls(series: Item, ep: Episode) = pick().episodeUrls(series, ep)
    override suspend fun epg(item: Item) = pick().epg(item)
    override suspend fun count(section: Section) = pick().count(section)
    override suspend fun archiveEpg(item: Item, dayStart: Long, dayEnd: Long) = pick().archiveEpg(item, dayStart, dayEnd)
    override suspend fun warmUp() { pick().warmUp() }
    override suspend fun archiveUrls(item: Item, e: EpgEntry) = pick().archiveUrls(item, e)
    override fun playHeaders(): Map<String, String> = (chosen ?: xtream).playHeaders()
}
