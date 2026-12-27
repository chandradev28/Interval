package com.chandradev.interval

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal enum class BadgePosition { Top, Bottom }
internal enum class StreamBackground { Normal, Cinematic }

internal data class StreamLayout(
    val showSize: Boolean = true,
    val position: BadgePosition = BadgePosition.Bottom,
    val showInPlayer: Boolean = false,
    val background: StreamBackground = StreamBackground.Cinematic,
    val showLogo: Boolean = true,
    val packs: List<FusionPack> = emptyList(),
    val activeUrl: String? = null,
    val playerUrl: String? = null
) {
    val activePack get() = packs.find { it.url == activeUrl } ?: packs.firstOrNull()
    val playerPack get() = if (showInPlayer) packs.find { it.url == playerUrl } ?: activePack else null

    fun install(pack: FusionPack, replacing: String? = null): StreamLayout {
        val old = packs.find { it.url == (replacing ?: pack.url) }
        require(replacing == null || old != null)
        require(old != null || packs.size < FUSION_LIMIT)
        require(packs.none { it.url == pack.url && it != old })
        val next = if (old == null) packs + pack else packs.map { if (it == old) pack else it }
        return copy(packs = next,
            activeUrl = if (replacing == null || activeUrl == replacing) pack.url else activeUrl,
            playerUrl = if (replacing != null && playerUrl == replacing) pack.url else playerUrl)
    }

    fun remove(url: String): StreamLayout {
        val next = packs.filterNot { it.url == url }
        return copy(packs = next, activeUrl = activeUrl.takeUnless { it == url } ?: next.firstOrNull()?.url,
            playerUrl = playerUrl.takeUnless { it == url }, showInPlayer = showInPlayer && next.isNotEmpty())
    }

    fun options(): String = JSONObject().put("showSize", showSize).put("position", position.name)
        .put("showInPlayer", showInPlayer).put("background", background.name).put("showLogo", showLogo)
        .put("urls", JSONArray(packs.map { it.url })).put("active", activePack?.url)
        .put("player", playerUrl).toString()
}

internal fun readStreamLayout(raw: String?, payload: (Int) -> String?): StreamLayout {
    val data = runCatching { JSONObject(raw ?: return StreamLayout()) }.getOrNull() ?: return StreamLayout()
    val urls = data.optJSONArray("urls") ?: JSONArray()
    val packs = (0 until minOf(FUSION_LIMIT, urls.length())).mapNotNull { index ->
        val json = payload(index) ?: return@mapNotNull null
        runCatching { parseFusionPack(urls.getString(index), json) }.getOrNull()
    }.distinctBy { it.url }
    return StreamLayout(
        showSize = data.optBoolean("showSize", true),
        position = BadgePosition.entries.find { it.name == data.text("position") } ?: BadgePosition.Bottom,
        showInPlayer = data.optBoolean("showInPlayer") && packs.isNotEmpty(),
        background = StreamBackground.entries.find { it.name == data.text("background") } ?: StreamBackground.Cinematic,
        showLogo = data.optBoolean("showLogo", true),
        packs = packs,
        activeUrl = packs.find { it.url == data.text("active") }?.url ?: packs.firstOrNull()?.url,
        playerUrl = packs.find { it.url == data.text("player") }?.url
    )
}

// The player and the main activity share this state. Pack JSON stays out of the frequently
// written playback history file. Parse it only when the first stream surface needs it.
internal object StreamLayouts {
    private lateinit var storage: SharedPreferences
    var current by mutableStateOf<StreamLayout?>(null)
        private set

    suspend fun load(prefs: SharedPreferences) {
        if (current != null) return
        val loaded = withContext(Dispatchers.IO) {
            readStreamLayout(prefs.getString("options", null)) { prefs.getString("pack-$it", null) }
        }
        if (current == null) {
            storage = prefs
            current = loaded
        }
    }

    fun save(layout: StreamLayout) {
        val edit = storage.edit().putString("options", layout.options())
        if (layout.packs != current?.packs) {
            repeat(FUSION_LIMIT) { edit.putString("pack-$it", layout.packs.getOrNull(it)?.payload) }
        }
        edit.apply()
        current = layout
    }
}

@Composable
internal fun rememberStreamLayout(): StreamLayout? {
    val app = LocalContext.current.applicationContext
    LaunchedEffect(app) {
        if (StreamLayouts.current == null) StreamLayouts.load(app.getSharedPreferences("stream-layout", 0))
    }
    return StreamLayouts.current
}
