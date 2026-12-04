package com.cor.iptv

import android.content.Context
import android.content.SharedPreferences
import kotlin.random.Random

class Store(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("cor_iptv", Context.MODE_PRIVATE)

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

    fun recipe(portalId: Long): String? = p.getString("recipe_$portalId", null)
    fun setRecipe(portalId: Long, r: String) = p.edit().putString("recipe_$portalId", r).apply()

    fun nextId(): Long = (portals.maxOfOrNull { it.id } ?: 0L) + 1L
}
