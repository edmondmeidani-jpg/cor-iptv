package com.cor.iptv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class Screen { LANG, HOME, LIVE, MOVIES, SERIES, SERIES_DETAIL, PLAYER, PORTALS, SETTINGS, SEARCH, FAVORITES, REPLAY }

class AppState(val store: Store) {
    init { Providers.kv = store.prefs }
    /** Country / category last opened in each section, kept while you watch and come back. */
    val lastCat = HashMap<Section, String>()
    var lang by mutableStateOf(store.lang)
    var portals by mutableStateOf(store.portals)
    var activeId by mutableStateOf(store.activeId)
    var screen by mutableStateOf(if (store.lang.isBlank()) Screen.LANG else Screen.HOME)
    private val stack = ArrayList<Screen>()

    var favs by mutableStateOf(store.favorites)
    var account by mutableStateOf<AccountInfo?>(null)
    var accountError by mutableStateOf(false)

    val categories = mutableStateMapOf<Section, List<Category>>()
    val items = mutableStateMapOf<String, List<Item>>()
    /** Whole-list sizes shown on the home cards. */
    val counts = mutableStateMapOf<Section, Int>()
    val unlocked = mutableStateMapOf<String, Boolean>()

    /** Player queue. */
    var playList by mutableStateOf<List<Item>>(emptyList())
    var playIndex by mutableStateOf(0)
    var playSeries by mutableStateOf<Item?>(null)
    var playEpisodes by mutableStateOf<List<Episode>>(emptyList())
    var playEpisodeIndex by mutableStateOf(0)

    var currentSeries by mutableStateOf<Item?>(null)

    var pinAction by mutableStateOf<(() -> Unit)?>(null)
    var exitAsk by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    var dataVersion by mutableStateOf(0)

    private var providerCache: Pair<Long, Provider>? = null
    /** One player for the whole app: the live preview and the full screen share it, so switching is instant. */
    private var sharedPlayer: StreamController? = null
    fun player(ctx: android.content.Context): StreamController =
        sharedPlayer?.takeIf { !it.isReleased } ?: StreamController(ctx.applicationContext, store).also { sharedPlayer = it }

    fun s(key: String) = I18n.t(lang.ifBlank { "en" }, key)

    val activePortal: Portal?
        get() = portals.firstOrNull { it.id == activeId } ?: portals.firstOrNull()

    fun provider(): Provider? {
        val p = activePortal ?: return null
        val c = providerCache
        if (c != null && c.first == p.id) return c.second.also { Providers.alive = it }
        val pr = Providers.create(p, store.deviceMac)
        Providers.alive = pr
        providerCache = p.id to pr
        return pr
    }

    fun go(to: Screen) {
        if (to == screen) return
        stack.add(screen)
        screen = to
    }

    /** Returns false when there is nowhere to go back to (home). */
    fun back(): Boolean {
        if (stack.isEmpty()) return false
        screen = stack.removeAt(stack.size - 1)
        return true
    }

    fun home() {
        stack.clear()
        screen = Screen.HOME
    }

    fun setLanguage(l: String) {
        lang = l
        store.lang = l
    }

    fun savePortals(list: List<Portal>) {
        portals = list
        store.portals = list
        if (list.none { it.id == activeId }) useHome(list.firstOrNull()?.id ?: -1L)
    }

    fun addPortal(p: Portal) {
        val np = p.copy(id = store.nextId())
        savePortals(portals + np)
        if (portals.size == 1) usePortal(np.id)
    }

    fun usePortal(id: Long) {
        useHome(id)
    }

    private fun useHome(id: Long) {
        activeId = id
        store.activeId = id
        reload()
    }

    fun reload() {
        providerCache = null
        categories.clear()
        items.clear()
        counts.clear()
        account = null
        accountError = false
        dataVersion++
    }

    fun isFav(item: Item) = favs.contains(item.key)

    fun toggleFav(item: Item) {
        favs = if (favs.contains(item.key)) favs - item.key else favs + item.key
        store.favorites = favs
    }

    fun isLocked(cat: Category?): Boolean =
        cat != null && cat.isAdult && store.parental && unlocked[cat.id] != true

    fun requirePin(action: () -> Unit) {
        pinAction = action
    }

    var recent by mutableStateOf<List<Item>>(emptyList())
    fun loadRecent() { recent = store.recent(activePortal?.id ?: -1L) }
    fun addRecent(it: Item) {
        if (it.isReplay || it.section == Section.LIVE) return
        store.addRecent(activePortal?.id ?: -1L, it)
        loadRecent()
    }

    fun play(list: List<Item>, index: Int) {
        list.getOrNull(index)?.let { addRecent(it) }
        playSeries = null
        playEpisodes = emptyList()
        playList = list
        playIndex = index.coerceIn(0, (list.size - 1).coerceAtLeast(0))
        go(Screen.PLAYER)
    }

    fun playEpisode(series: Item, eps: List<Episode>, index: Int) {
        addRecent(series)
        playList = emptyList()
        playSeries = series
        playEpisodes = eps
        playEpisodeIndex = index
        go(Screen.PLAYER)
    }
}
