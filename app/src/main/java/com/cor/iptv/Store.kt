package com.cor.iptv

import android.content.Context
import android.content.SharedPreferences
import kotlin.random.Random

class Store(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("cor_iptv", Context.MODE_PRIVATE)
    val prefs: SharedPreferences get() = p

    var portals: List<Portal>
        get() = Json.portalsFromString(p.getString("portals", null))
        set(v) = p.edit().putString("portals", Json.portalsToString(v)).apply()

    var activeId: Long
        get() = p.getLong("active", -1L)
        set(v) = p.edit().putLong("active", v).apply()

    var lang: String
        get() = p.getString("lang", "") ?: ""
        set(v) = p.edit().putString("lang", v).apply()

    var pin: String
        get() = p.getString("pin", "0000") ?: "0000"
        set(v) = p.edit().putString("pin", v).apply()

    var parental: Boolean
        get() = p.getBoolean("parental", true)
        set(v) = p.edit().putBoolean("parental", v).apply()

    var favorites: Set<String>
        get() = p.getStringSet("favs", emptySet())?.toSet() ?: emptySet()
        set(v) = p.edit().putStringSet("favs", v).apply()

    /** Last films / series watched on a portal (newest first), for "Continue Watching". */
    fun recent(pid: Long): List<Item> = runCatching {
        val a = org.json.JSONArray(p.getString("recent_$pid", "[]"))
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Item(id = o.optString("id"), name = o.optString("name"), section = Section.valueOf(o.optString("sec", "MOVIES")),
                categoryId = o.optString("cat"), logo = o.optString("logo"), extension = o.optString("ext"), cmd = o.optString("cmd"), year = o.optString("year"))
        }
    }.getOrDefault(emptyList())

    fun addRecent(pid: Long, it: Item) {
        val list = (listOf(it) + recent(pid).filter { x -> x.key != it.key }).take(12)
        val a = org.json.JSONArray()
        list.forEach { x ->
            a.put(org.json.JSONObject().put("id", x.id).put("name", x.name).put("sec", x.section.name).put("cat", x.categoryId)
                .put("logo", x.logo).put("ext", x.extension).put("cmd", x.cmd).put("year", x.year))
        }
        p.edit().putString("recent_$pid", a.toString()).apply()
    }

    /** Stable device MAC used for MAG/Stalker portals (format 00:1A:79:XX:XX:XX). */
    val deviceMac: String
        get() {
            val saved = p.getString("mac", null)
            if (saved != null) return saved
            val r = Random(System.nanoTime())
            val mac = "00:1A:79:" + (1..3).joinToString(":") { "%02X".format(r.nextInt(256)) }
            p.edit().putString("mac", mac).apply()
            return mac
        }

    /* ---- player options ---- */
    private fun i(k: String, d: Int) = p.getInt(k, d)
    private fun b(k: String, d: Boolean) = p.getBoolean(k, d)
    private fun str(k: String, d: String) = p.getString(k, d) ?: d

    /** 0 = auto, otherwise the highest picture height allowed (2160, 1080, 720, 480). */
    var maxRes: Int get() = i("maxRes", 0); set(v) = p.edit().putInt("maxRes", v).apply()
    var afr: Boolean get() = b("afr", false); set(v) = p.edit().putBoolean("afr", v).apply()
    /** TiviMate-style playback options. */
    var tunnel: Boolean get() = b("tunnel", false); set(v) = p.edit().putBoolean("tunnel", v).apply()
    var streamFmt: Int get() = i("fmt", 0); set(v) = p.edit().putInt("fmt", v).apply()
    /** 0 fit, 1 zoom, 2 stretch, 3 16:9, 4 4:3 */
    var aspect: Int get() = i("aspect", 0); set(v) = p.edit().putInt("aspect", v).apply()
    /** 0 small, 1 normal, 2 large, 3 smart (automatic, default) */
    var buffer: Int get() = i("buffer2", 3); set(v) = p.edit().putInt("buffer2", v).apply()
    var autoReconnect: Boolean get() = b("reconnect", true); set(v) = p.edit().putBoolean("reconnect", v).apply()
    var audioDelay: Int get() = i("aDelay", 0); set(v) = p.edit().putInt("aDelay", v).apply()
    var subDelay: Int get() = i("sDelay", 0); set(v) = p.edit().putInt("sDelay", v).apply()
    var pipAuto: Boolean get() = b("pip", true); set(v) = p.edit().putBoolean("pip", v).apply()
    /** "" internal, "vlc", "mx", "ask" */
    var extPlayer: String get() = str("ext", ""); set(v) = p.edit().putString("ext", v).apply()
    /** "" auto, or a language code */
    var audioLang: String get() = str("aLang", ""); set(v) = p.edit().putString("aLang", v).apply()
    /** "" auto, "off", or a language code */
    var subLang: String get() = str("sLang", ""); set(v) = p.edit().putString("sLang", v).apply()

    var smartOpt: Boolean get() = b("smartOpt", true); set(v) = p.edit().putBoolean("smartOpt", v).apply()
    var preferSoftware: Boolean get() = b("preferSw", false); set(v) = p.edit().putBoolean("preferSw", v).apply()
    var decoderErrors: Int get() = i("decErr", 0); set(v) = p.edit().putInt("decErr", v).apply()

    /** Portals whose streams only show a picture with "unmarked keyframe" mode: start them in that mode at once. */
    fun nonIdr(portalId: Long): Boolean = p.getBoolean("nonidr_$portalId", false)
    fun setNonIdr(portalId: Long) { p.edit().putBoolean("nonidr_$portalId", true).apply() }

    fun recipe(portalId: Long): String? = p.getString("recipe_$portalId", null)
    fun setRecipe(portalId: Long, r: String) = p.edit().putString("recipe_$portalId", r).apply()

    fun nextId(): Long = (portals.maxOfOrNull { it.id } ?: 0L) + 1L
}
