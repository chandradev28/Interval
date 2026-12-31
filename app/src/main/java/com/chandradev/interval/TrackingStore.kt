package com.chandradev.interval

import android.content.Context
import android.util.AtomicFile
import androidx.compose.runtime.*
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class TrackerAccount(val generation: String, val name: String, val photo: String?, val lastSync: Long)
internal enum class TrackOption(val label: String) {
    Playback("Automatic scrobbling"), History("Sync watched history"), Ratings("Sync ratings"),
    Lists("Sync watchlists"), Episodes("Sync episode progress")
}

private fun Tracker.trackKey(id: String) = "tracking-$name-$id"
private fun Throwable.userMessage() = when (this) {
    is TrackFailure -> reason
    is IOException -> "Connection failed. Check your network."
    else -> "Could not process the account data. Try reconnecting."
}

// Only non-secret media IDs and changes are queued. The queue and cache cannot be
// reused by another account, including reconnects to the same service.
internal class TrackingStore private constructor(private val context: Context) {
    companion object {
        @Volatile private var instance: TrackingStore? = null
        fun get(context: Context): TrackingStore = instance ?: synchronized(this) {
            instance ?: TrackingStore(context.applicationContext).also { instance = it }
        }
    }

    private val vault = ProviderVault(context)
    private val prefs = context.getSharedPreferences("tracking", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val locks = Tracker.entries.associateWith { Mutex() }
    private val sessions = mutableMapOf<Tracker, Job>()
    private val callbacks = mutableMapOf<Tracker, Channel<String>>()
    val browserUrls = mutableStateMapOf<Tracker, String>()
    private val refreshing = mutableMapOf<Tracker, Job>()
    private val sources = mutableStateMapOf<Tracker, TrackSnapshot>()
    private val options = mutableStateMapOf<String, Boolean>()
    private val queue = mutableMapOf<Tracker, MutableList<TrackChange>>()
    val accounts = mutableStateMapOf<Tracker, TrackerAccount>()
    val messages = mutableStateMapOf<Tracker, String>()
    val links = mutableStateMapOf<Tracker, LinkCode>()
    val busy = mutableStateMapOf<Tracker, Boolean>()
    val pending = mutableStateMapOf<Tracker, Int>()
    var revision by mutableIntStateOf(0)
        private set
    var privacy by mutableStateOf(prefs.getBoolean("private", false))
        private set
    var threshold by mutableIntStateOf(prefs.getInt("threshold", 90))
        private set
    var library by mutableStateOf(selected("library"))
        private set
    var progress by mutableStateOf(selected("progress"))
        private set
    var log by mutableStateOf(prefs.getString("log", "").orEmpty().lines().filter { it.isNotBlank() })
        private set
    var confirmRemove by mutableStateOf<Title?>(null)
    private fun selected(key: String) = Tracker.entries.firstOrNull { prefs.getString(key, null) == it.name }
    private fun cache(id: String) = AtomicFile(File(context.noBackupFilesDir, "tracker-$id.json"))
    private fun readQueue(id: String): MutableList<TrackChange> = runCatching {
        val rows = JSONArray(prefs.getString("queue-$id", "[]") ?: "[]")
        MutableList(rows.length()) { TrackChange.parse(rows.getJSONObject(it)) }
    }.getOrDefault(mutableListOf())

    init {
        for (provider in Tracker.entries) {
            val id = prefs.getString(provider.name, null) ?: continue
            if (!File(context.noBackupFilesDir, "auth-" + provider.trackKey(id)).isFile) continue
            accounts[provider] = TrackerAccount(id, prefs.getString("name-$id", null) ?: provider.label,
                prefs.getString("photo-$id", null), prefs.getLong("sync-$id", 0))
            for (option in TrackOption.entries) options["$id-$option"] = prefs.getBoolean("$id-$option", true)
            queue[provider] = readQueue(id)
            pending[provider] = queue[provider]?.size ?: 0
            scope.launch {
                val snapshot = withContext(Dispatchers.IO) {
                    runCatching { TrackSnapshot.read(JSONObject(String(cache(id).readFully(), Charsets.UTF_8))) }.getOrNull()
                }
                if (snapshot != null && accounts[provider]?.generation == id && provider !in sources) {
                    publish(provider, snapshot, cached = true)
                }
            }
        }
        library = library?.takeIf { it in accounts }
        progress = progress?.takeIf { it in accounts }
    }

    fun snapshot(p: Tracker?) = p?.let { sources[it] }
    val collection get() = if (privacy) null else snapshot(library)
    val playback get() = if (privacy) null else snapshot(progress)
    fun enabled(p: Tracker, option: TrackOption) = accounts[p]?.let { options["${it.generation}-$option"] != false } == true
    fun change(p: Tracker, option: TrackOption, value: Boolean) {
        val id = accounts[p]?.generation ?: return
        options["$id-$option"] = value
        prefs.edit().putBoolean("$id-$option", value).apply()
        if (!value) {
            queue[p]?.removeAll { !allowed(p, it) }
            persist(p)
            if (option == TrackOption.Lists && library == p) select(false, null)
        }
        revision++
    }

    fun select(forProgress: Boolean, p: Tracker?) {
        if (p != null && (p !in sources || p !in accounts || !forProgress && !enabled(p, TrackOption.Lists))) return
        if (forProgress) progress = p else library = p
        prefs.edit().putString(if (forProgress) "progress" else "library", p?.name).apply()
        revision++
        if (p != null && !privacy) sync(p)
    }

    fun privateMode(value: Boolean) {
        privacy = value
        revision++
        prefs.edit().putBoolean("private", value).apply()
        if (value) {
            sessions.values.toList().forEach { it.cancel() }
            scope.launch(Dispatchers.IO) { Tracker.entries.forEach { vault.erase(pendingKey(it)) } }
            refreshing.values.toList().forEach { it.cancel() }
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
        } else refresh(true)
    }

    fun completion(value: Int) {
        threshold = value.coerceIn(50,100)
        prefs.edit().putInt("threshold", threshold).apply()
    }

    private fun note(p: Tracker, message: String) {
        messages[p] = message
        log = (listOf("${System.currentTimeMillis()}|${p.label}  $message") + log).take(30)
        prefs.edit().putString("log", log.joinToString("\n")).apply()
    }

    private fun pendingKey(p: Tracker) = "tracking-login-${p.name}"

    fun connect(p: Tracker, openBrowser: (String) -> Unit) {
        if (p.clientId.isBlank() || privacy || p in accounts || busy[p] == true) return
        startSession(p) { api ->
            if (p == Tracker.Mdb) {
                val link = withContext(Dispatchers.IO) { api.begin() }
                links[p] = link
                openBrowser(link.url)
                var interval = link.interval
                while (true) {
                    delay(interval * 1000L)
                    if (System.currentTimeMillis() >= link.expires) throw TrackFailure("Code expired. Connect again.")
                    try {
                        if (withContext(Dispatchers.IO) { api.poll(link) }) break
                    } catch (e: TrackFailure) {
                        if (e.status != 429) throw e
                        interval += 5
                    }
                }
            } else {
                val login = BrowserLogin(p, p.clientId, p.redirect)
                val channel = Channel<String>(Channel.CONFLATED)
                callbacks[p] = channel
                // Persist only in the vault so Android can reclaim the app while the browser is open.
                withContext(Dispatchers.IO) { vault.store(pendingKey(p), Credential(login.encode())) }
                val url = login.authorizeUrl()
                browserUrls[p] = url
                openBrowser(url)
                val fields = withTimeoutOrNull(15 * 60_000L) {
                    var result: JSONObject? = null
                    while (result == null) result = login.exchangeFields(channel.receive())
                    result
                } ?: throw TrackFailure("Sign-in expired. Connect again.")
                browserUrls.remove(p)
                withContext(Dispatchers.IO) {
                    vault.erase(pendingKey(p))
                    api.exchange(fields)
                }
            }
        }
    }

    fun receive(p: Tracker, callback: String) {
        if (privacy || p == Tracker.Mdb || p.clientId.isBlank() || p in accounts) return
        callbacks[p]?.let { it.trySend(callback); return }
        if (busy[p] == true) return
        // Cold start after Android killed the original browser session.
        scope.launch {
            val login = withContext(Dispatchers.IO) {
                runCatching { BrowserLogin.decode(vault.load(pendingKey(p)).key) }.getOrNull()
            } ?: return@launch
            if (busy[p] == true || p in accounts || privacy || login.client != p.clientId ||
                login.provider != p || login.redirect != p.redirect) return@launch
            val fields = try { login.exchangeFields(callback) } catch (e: TrackFailure) {
                note(p, e.reason)
                withContext(Dispatchers.IO) { vault.erase(pendingKey(p)) }
                return@launch
            } ?: return@launch
            startSession(p) { api ->
                withContext(Dispatchers.IO) {
                    vault.erase(pendingKey(p))
                    api.exchange(fields)
                }
            }
        }
    }

    private fun startSession(p: Tracker, authorize: suspend (TrackingApi) -> Unit) {
        busy[p] = true
        messages.remove(p)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val config = JSONObject().put("client", p.clientId)
                val api = TrackingApi(p, config)
                authorize(api)
                links.remove(p)
                val (name, image) = withContext(Dispatchers.IO) { api.account() }
                val id = UUID.randomUUID().toString()
                withContext(Dispatchers.IO) { vault.store(p.trackKey(id), Credential(config.toString())) }
                accounts[p] = TrackerAccount(id, name, image, 0)
                prefs.edit().putString(p.name, id).putString("name-$id", name).putString("photo-$id", image).apply()
                queue[p] = mutableListOf()
                note(p, "Connected")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { note(p, e.userMessage()) }
            finally {
                callbacks.remove(p)?.close()
                browserUrls.remove(p)
                links.remove(p)
                withContext(NonCancellable + Dispatchers.IO) { vault.erase(pendingKey(p)) }
                busy.remove(p)
                sessions.remove(p)
            }
            if (p in accounts) sync(p)
        }
        sessions[p] = job
        job.start()
    }

    fun cancel(p: Tracker) { sessions[p]?.cancel() }

    fun disconnect(p: Tracker) {
        val id = accounts.remove(p)?.generation ?: return
        if (library == p) select(false, null)
        if (progress == p) select(true, null)
        refreshing.remove(p)?.cancel()
        sources.remove(p)
        queue.remove(p)
        pending.remove(p)
        busy.remove(p)
        confirmRemove = null
        val edit = prefs.edit().remove(p.name).remove("name-$id").remove("photo-$id").remove("sync-$id").remove("list-$id").remove("queue-$id")
        prefs.all.keys.filter { it.startsWith("shelf-$id-") || it.startsWith("change-$id-") }.forEach { edit.remove(it) }
        TrackOption.entries.forEach { edit.remove("$id-$it"); options.remove("$id-$it") }
        edit.apply()
        scope.launch(Dispatchers.IO) {
            locks.getValue(p).withLock {
                vault.erase(p.trackKey(id))
                cache(id).delete()
            }
        }
        note(p, "Disconnected")
        revision++
    }

    private fun api(p: Tracker, id: String): TrackingApi {
        val name = p.trackKey(id)
        return TrackingApi(p, JSONObject(vault.load(name).key)) { vault.store(name, Credential(it.toString())) }
    }

    fun refresh(force: Boolean = false) {
        if (privacy) return
        for ((p,a) in accounts.toMap()) {
            if (force || System.currentTimeMillis() - a.lastSync > 900_000 || pending.getOrDefault(p,0) > 0) sync(p)
        }
    }

    fun sync(p: Tracker, listId: Long? = null) {
        val account = accounts[p] ?: return
        if (privacy || busy[p] == true) return
        val id = account.generation
        busy[p] = true
        refreshing[p] = scope.launch {
            try {
                flush(p)
                val list = listId ?: sources[p]?.listId ?: prefs.getLong("list-$id",0)
                val snapshot = withContext(Dispatchers.IO) {
                    locks.getValue(p).withLock {
                        val api = api(p, id)
                        val tmdb = runCatching { vault.read(Provider.TMDB) }.getOrNull()
                        val resolved = mutableMapOf<Pair<String, Boolean>, Int?>()
                        val decoder = TrackingDecoder { identifier, series ->
                            if (tmdb == null) null else resolved.getOrPut(identifier to series) {
                                val type = if (identifier.startsWith("tt")) "imdb_id" else "tvdb_id"
                                runCatching {
                                    val found = ProviderApi.tmdb(tmdb, "find/$identifier?external_source=$type")
                                    found.rows(if (series) "tv_results" else "movie_results").firstOrNull()?.optInt("id")?.takeIf { it > 0 }
                                }.getOrNull()
                            }
                        }
                        val result = api.pull(list, decoder).withNextEpisodes(tmdb)
                        currentCoroutineContext().ensureActive()
                        val file = cache(id)
                        val out = file.startWrite()
                        try {
                            out.write(result.json().toString().toByteArray())
                            file.finishWrite(out)
                        } catch (e: Exception) { file.failWrite(out); throw e }
                        result
                    }
                }
                if (accounts[p]?.generation != id || privacy) return@launch
                val time = System.currentTimeMillis()
                accounts[p] = account.copy(lastSync = time)
                prefs.edit().putLong("sync-$id", time).putLong("list-$id", snapshot.listId).apply()
                publish(p, snapshot)
                note(p, "Synced ${snapshot.records.size} titles" +
                    if (snapshot.skipped > 0) " · ${snapshot.skipped} unmatched entries" else "")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { if (accounts[p]?.generation == id) note(p, e.userMessage()) }
            finally { if (accounts[p]?.generation == id) { busy.remove(p); refreshing.remove(p) } }
        }
    }

    // Watchlists have no concept of Paused or Gave Up on Trakt and MDBList.
    // Keep those labels local to this account and this list. A fresh server
    // response decides membership once any pending writes have been delivered.
    private fun publish(p: Tracker, snapshot: TrackSnapshot, cached: Boolean = false) {
        val id = accounts[p]?.generation ?: return
        val prefix = "$id-${snapshot.listId}-"
        val rows = snapshot.records.toMutableMap()
        if (p != Tracker.Simkl) {
            for (key in snapshot.saved) {
                val label = prefs.getString("shelf-$prefix$key", null) ?: continue
                LibraryShelf.entries.find { it.name == label }?.let { rows[key] = rows.getValue(key).copy(shelf = it) }
            }
        }
        val pendingIds = queue[p].orEmpty().filter { it.action == TrackAction.List && it.list == snapshot.listId }
            .mapTo(mutableSetOf()) { it.target.id }
        val edit = prefs.edit()
        for ((key, value) in prefs.all) {
            if (!key.startsWith("change-$prefix") || value !is String) continue
            val titleId = key.removePrefix("change-$prefix")
            if (!cached && titleId !in pendingIds) {
                edit.remove(key)
                if (titleId !in snapshot.saved) edit.remove("shelf-$prefix$titleId")
                continue
            }
            val row = runCatching { TrackingRow.read(JSONObject(value)) }.getOrNull() ?: continue
            rows[titleId] = (rows[titleId] ?: row).copy(shelf = row.shelf, listed = row.listed)
        }
        edit.apply()
        sources[p] = snapshot.copy(records = rows)
        revision++
    }

    fun membership(title: Title, shelf: LibraryShelf?, confirmed: Boolean = false): Boolean {
        val p = library ?: return false
        if (privacy) return false
        if (collection == null) {
            note(p, "Sync your library before editing it.")
            return true
        }
        if (p == Tracker.Simkl && shelf == null && !confirmed) { confirmRemove = title; return true }
        val old = collection ?: return false
        val change = TrackChange(title.trackTarget(), TrackAction.List, shelf = shelf, list = old.listId)
        if (!enqueue(p, change)) return true
        val row = (old.records[title.id] ?: TrackingRow(title)).copy(shelf = shelf, listed = change.time)
        val key = "${accounts.getValue(p).generation}-${old.listId}-${title.id}"
        val edit = prefs.edit().putString("shelf-$key", shelf?.name)
        if (title.tmdbId != null) edit.putString("change-$key", TrackingRow(title, shelf, change.time).json().toString())
        edit.apply()
        sources[p] = old.copy(records = old.records + (title.id to row))
        revision++
        return true
    }

    private fun allowed(p: Tracker, c: TrackChange): Boolean {
        if (c.target.series && c.action != TrackAction.List && c.action != TrackAction.Rating &&
            !enabled(p, TrackOption.Episodes)) return false
        return enabled(p, when (c.action) {
            TrackAction.List -> TrackOption.Lists
            TrackAction.Rating -> TrackOption.Ratings
            TrackAction.History -> TrackOption.History
            else -> TrackOption.Playback
        })
    }

    fun send(change: TrackChange) = sendAll(listOf(change))

    fun sendAll(changes: List<TrackChange>) {
        if (privacy || changes.isEmpty()) return
        for (p in accounts.keys.toList()) {
            var changed = false
            for (event in changes) {
                val change = if (event.action == TrackAction.Stop && !enabled(p, TrackOption.History))
                    event.copy(action = TrackAction.Pause) else event
                if (enqueue(p, change, save = false)) changed = true
            }
            if (changed) { persist(p); schedule() }
        }
    }

    private fun enqueue(p: Tracker, change: TrackChange, save: Boolean = true): Boolean {
        if (!allowed(p, change) || privacy) return false
        if (change.target.ids().length() == 0) {
            note(p, "No supported title identifier")
            return false
        }
        val items = queue[p] ?: return false
        // Keep completed plays across rewatches, replacing only stale unsent positions.
        items.removeAll { it.slot == change.slot && it.action != TrackAction.Stop }
        items.add(change)
        if (save) { persist(p); schedule() }
        return true
    }

    private fun persist(p: Tracker) {
        val id = accounts[p]?.generation ?: return
        val changes = queue[p].orEmpty()
        prefs.edit().putString("queue-$id", JSONArray(changes.map { it.json() }).toString()).apply()
        pending[p] = changes.size
    }

    private fun schedule() {
        val work = OneTimeWorkRequestBuilder<TrackingWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, work)
    }

    private val sending = Tracker.entries.associateWith { Mutex() }
    private suspend fun flush(p: Tracker) = sending.getValue(p).withLock {
        val id = accounts[p]?.generation ?: return@withLock
        while (!privacy && accounts[p]?.generation == id) {
            val items = queue[p]?.takeIf { it.isNotEmpty() } ?: break
            val batch = items.historyBatch()
            val change = batch.first()
            try {
                if (allowed(p, change) && !(change.action == TrackAction.Start &&
                        System.currentTimeMillis() - change.time > 300_000)) {
                    withContext(Dispatchers.IO) {
                        locks.getValue(p).withLock {
                            currentCoroutineContext().ensureActive()
                            if (!privacy && accounts[p]?.generation == id && allowed(p, change))
                                api(p, id).send(change, batch)
                        }
                    }
                }
            } catch (e: TrackFailure) {
                if (e.status !in listOf(400,404,422)) throw e
                note(p, e.reason)
            }
            if (accounts[p]?.generation != id) break
            if (privacy) break
            queue[p]?.removeAll(batch.toSet())
            persist(p)
            if (!queue[p].isNullOrEmpty()) delay(1050)
        }
    }

    suspend fun deliver(): Boolean = withContext(Dispatchers.Main.immediate) {
        val blocked = mutableSetOf<Tracker>()
        for (p in accounts.keys.toList()) {
            if (queue[p].isNullOrEmpty() || privacy) continue
            try {
                flush(p)
                if (!privacy && p in accounts && messages[p] == null) note(p, "Changes sent")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                note(p, e.userMessage())
                if (e is TrackFailure && e.status in listOf(401,403)) blocked.add(p)
            }
        }
        !privacy && queue.any { (p, items) -> p !in blocked && items.isNotEmpty() }
    }
}

private const val WORK = "interval-tracking-outbox"
class TrackingWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val store = withContext(Dispatchers.Main) { TrackingStore.get(applicationContext) }
        return if (store.deliver()) Result.retry() else Result.success()
    }
}
