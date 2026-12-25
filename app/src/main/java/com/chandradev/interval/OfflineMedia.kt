package com.chandradev.interval

import android.app.DownloadManager
import com.nuvio.app.features.player.credentialHeader
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal const val OFFLINE_SOURCE = "offline"
private const val PREFIX = "offline-entry-"

internal fun StreamChoice.downloadable(): Boolean {
    // DownloadManager cannot restrict private request headers to the original host.
    if (youtube || mimeType != null || headers.keys.any(::credentialHeader)) return false
    val path = runCatching { httpsUrl(url).path.lowercase() }.getOrNull() ?: return false
    return listOf(".m3u8", ".m3u", ".mpd", ".ism", "/manifest").none { path.endsWith(it) }
}

// Extensionless URLs may return a streaming playlist or a provider error instead of a video.
internal fun videoHeader(bytes: ByteArray): Boolean {
    if (bytes.size < 12) return false
    val signature = String(bytes, Charsets.ISO_8859_1)
    return signature.substring(4,8) in listOf("ftyp", "moov", "mdat", "free", "wide") ||
        signature.startsWith("\u001aE\u00df\u00a3") || signature.startsWith("FLV") ||
        signature.startsWith("OggS") || signature.startsWith("RIFF") && signature.substring(8,12) == "AVI " ||
        bytes.size > 376 && listOf(0,188,376).all { bytes[it].toInt() == 0x47 }
}

internal data class OfflineEntry(val key: String, val name: String, val description: String,
    val token: String, val video: Long, val subtitle: Long, val language: String) {
    val titleId get() = key.substringBeforeLast(':')
    fun encode() = JSONObject().put("name", name).put("description", description).put("token", token)
        .put("video", video).put("subtitle", subtitle).put("language", language).toString()
    companion object {
        fun read(key: String, json: String): OfflineEntry = with(JSONObject(json)) {
            OfflineEntry(key, getString("name"), getString("description"),
                UUID.fromString(getString("token")).toString(), getLong("video"), optLong("subtitle"), optString("language"))
        }
    }
}

internal data class SavedVideo(val entry: OfflineEntry, val status: String, val bytes: Long,
    val total: Long, val file: File? = null, val caption: CaptionLink? = null, val busy: Boolean = false)

internal class OfflineMedia(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val manager get() = app.getSystemService(DownloadManager::class.java)!!
    private fun file(token: String, ext: String) =
        File(requireNotNull(app.getExternalFilesDir(Environment.DIRECTORY_MOVIES)), "$token.$ext")
    private fun enqueue(url: String, name: String, target: File, headers: Map<String,String>): Long {
        val request = DownloadManager.Request(Uri.parse(httpsUrl(url).toString()))
            .setTitle(name).setDestinationUri(Uri.fromFile(target))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverRoaming(false)
            .setAllowedOverMetered(!prefs.getBoolean("wifi-download", false))
        headers.forEach { (key, value) -> request.addRequestHeader(key, value) }
        return manager.enqueue(request)
    }

    // Keep signed URLs and request headers out of Interval's saved library.
    fun start(key: String, name: String, choice: StreamChoice, caption: CaptionLink?) = synchronized(lock) {
        require(choice.downloadable() && !prefs.contains(PREFIX + key))
        val token = UUID.randomUUID().toString()
        val video = enqueue(choice.url, name, file(token, "video"), choice.headers)
        var sub = 0L
        try {
            if (caption != null) sub = enqueue(caption.url, "$name · Subtitles", file(token, "sub"), emptyMap())
            val entry = OfflineEntry(key, name, choice.name, token, video, sub, caption?.label.orEmpty())
            prefs.edit().putString(PREFIX + key, entry.encode()).putBoolean("offline-title-" + entry.titleId, true).apply()
        } catch (e: Exception) {
            manager.remove(video)
            if (sub != 0L) manager.remove(sub)
            throw e
        }
    }

    fun remove(entry: OfflineEntry) = synchronized(lock) {
        val current = prefs.getString(PREFIX + entry.key, null) ?: return@synchronized
        if (OfflineEntry.read(entry.key, current).token != entry.token) return@synchronized
        manager.remove(entry.video)
        if (entry.subtitle != 0L) manager.remove(entry.subtitle)
        for (ext in listOf("video", "sub")) {
            val f = file(entry.token, ext)
            check(!f.exists() || f.delete())
        }
        val edit = prefs.edit().remove(PREFIX + entry.key)
        if (prefs.all.keys.none { it != PREFIX + entry.key && it.startsWith(PREFIX + entry.titleId + ":") })
            edit.remove("offline-title-" + entry.titleId)
        edit.apply()
    }

    private fun state(entry: OfflineEntry): SavedVideo {
        val missing = SavedVideo(entry, "File missing", 0, 0)
        fun status(id: Long) = manager.query(DownloadManager.Query().setFilterById(id))?.use { c ->
            if (!c.moveToFirst()) return@use null
            fun number(key: String) = c.getLong(c.getColumnIndexOrThrow(key))
            Triple(number(DownloadManager.COLUMN_STATUS).toInt(),
                number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR), number(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
        }
        val (code, bytes, total) = status(entry.video) ?: return missing
        when (code) {
            DownloadManager.STATUS_FAILED -> return SavedVideo(entry, "Download failed", bytes, total)
            DownloadManager.STATUS_SUCCESSFUL -> Unit
            else -> return SavedVideo(entry, when (code) {
                DownloadManager.STATUS_RUNNING -> "Downloading"
                DownloadManager.STATUS_PAUSED -> "Waiting to resume"
                else -> "Queued"
            }, bytes, total, busy = true)
        }
        val video = file(entry.token, "video")
        if (!video.isFile) return missing
        val header = video.inputStream().use { input -> ByteArray(512).also { input.read(it) } }
        if (!videoHeader(header)) return SavedVideo(entry, "Unsupported file", bytes, total)
        val ready = SavedVideo(entry, "Downloaded", bytes, total, video)
        if (entry.subtitle == 0L) return ready
        val sub = file(entry.token, "sub")
        return when (status(entry.subtitle)?.first) {
            DownloadManager.STATUS_SUCCESSFUL -> if (sub.isFile && sub.length() in 1..2_000_000L)
                ready.copy(caption = CaptionLink(entry.language, sub.toURI().toString()))
                else ready.copy(status = "Subtitle unavailable")
            DownloadManager.STATUS_FAILED, null -> ready.copy(status = "Subtitle unavailable")
            else -> ready.copy(status = "Saving subtitles", busy = true)
        }
    }

    fun list(key: String?): List<SavedVideo> {
        val keys = if (key != null) listOf(PREFIX + key) else prefs.all.keys.filter { it.startsWith(PREFIX) }
        return keys.mapNotNull { k ->
            val json = prefs.getString(k, null) ?: return@mapNotNull null
            val entry = OfflineEntry.read(k.removePrefix(PREFIX), json)
            try { state(entry) } catch (_: Exception) { SavedVideo(entry, "Storage unavailable", 0, 0) }
        }.sortedByDescending { it.entry.video }
    }

    companion object { private val lock = Any() }
}

@Composable
internal fun savedVideos(key: String? = null, revision: Int): List<SavedVideo>? {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state = remember(key) { mutableStateOf<List<SavedVideo>?>(null) }
    LaunchedEffect(key, revision, lifecycle) {
        val store = OfflineMedia(context)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do {
                val rows = withContext(Dispatchers.IO) { store.list(key) }
                state.value = rows
                if (rows.none { it.busy }) break
                delay(1200)
            } while (isActive)
        }
    }
    return state.value
}
