// Ported from AETHER (app/src/main/kotlin/app/aether/PlaylistSync.kt, GPL-3.0) for keeping ONLINE's playlists in
// step with the online account's (D-115). Changed: pure Kotlin, with ONLINE's playlists, the account and where the
// ties are kept given by the app; playlists only (Podium's online likes are the account's already); a tie
// remembers the account it was made with and syncs only while that account is signed in; what went wrong is
// kept on the playlist's tie, for its page to say, rather than announced. Notes below that say "AETHER" are
// AETHER's own, kept.
package app.podium.core.transfer

import app.podium.core.common.Outcome
import app.podium.core.common.PodiumError
import app.podium.core.model.PlaylistId
import app.podium.core.model.Track
import app.podium.sources.api.AccountLibraryFacet
import app.podium.sources.api.AccountPlaylistsFacet
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** One song in one of ONLINE's playlists, as the sync reads it. */
data class SyncedEntry(val entryId: Long, val track: Track)

/** One of ONLINE's playlists, as the sync reads it. */
data class SyncedPlaylist(val id: String, val name: String, val entries: List<SyncedEntry>)

/** ONLINE's own playlists, as the sync reads and changes them. */
interface SyncShelf {
    fun playlist(id: String): Flow<SyncedPlaylist?>

    /** Every playlist's id, to notice one deleted. */
    val ids: Flow<Set<String>>

    suspend fun create(name: String, tracks: List<Track>): String
    suspend fun add(id: String, tracks: List<Track>)
    suspend fun remove(id: String, entryIds: List<Long>)
    suspend fun rename(id: String, name: String)
}

/** The signed-in account the sync writes to: who it is ([key]), what the service is called, and its playlists. */
data class SyncAccount(
    val key: String,
    val service: String,
    val playlists: AccountPlaylistsFacet,
    val library: AccountLibraryFacet?,
)

/** One playlist's tie to the account. */
data class SyncLink(
    /** The account's copy (a playlist id); null until it's been made there. */
    val remote: String? = null,
    /** The account it's tied to; null until the first sync. */
    val account: String? = null,
    val on: Boolean = false,
    /** What both held when they last agreed: songs' ids. */
    val base: Set<String> = emptySet(),
    /** The name both had then. */
    val name: String? = null,
    /** The name it had before this phone last renamed it there: read back, it's the account lagging, not a rename. */
    val renamedFrom: String? = null,
    /** Songs the account wouldn't take (offered twice and not kept): kept here only. */
    val refused: Set<String> = emptySet(),
    /** Offered once and not there when read back: offered again, and refused if they miss again. */
    val missed: Set<String> = emptySet(),
    /** When they last agreed; 0, never. */
    val at: Long = 0,
    /** Why the last sync didn't happen, in words for the listener; null when it did. */
    val problem: String? = null,
)

/** Where the ties are kept. */
interface SyncLinks {
    fun load(): Map<String, SyncLink>
    fun save(all: Map<String, SyncLink>)
}

/** What making one of the account's playlists one of ONLINE's came to. */
sealed interface Adopted {
    data class Ok(val id: String) : Adopted
    data class Failed(val reason: String) : Adopted
}

/**
 * ONLINE's playlists kept in step with the listener's online account, each for as long as its sync is on.
 *
 * On, a playlist made here is made there too (private), and from then on what either side gains or lets go
 * of goes to the other ([SyncPlan]), and so does its name: when it's turned on, when this phone comes
 * online signed in, when its page is opened, and a moment after it's changed here. Off, it stays as it last
 * was, and changes stay where they're made; on again, it catches up from where both last agreed. Deleting a
 * playlist here only ends its sync: its copy in the account stays.
 *
 * Every change to the account is read back before it's counted, so a song the account wouldn't take is
 * kept here only (and not offered again), and a step that didn't take is made again next time. A list is
 * never changed from a part of the other: reading the account's copy fails whole or answers whole.
 */
class PlaylistSync(
    private val scope: CoroutineScope,
    private val shelf: SyncShelf,
    private val store: SyncLinks,
    private val account: StateFlow<SyncAccount?>,
    private val online: Flow<Boolean>,
    private val now: () -> Long = System::currentTimeMillis,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val startDelayMs: Long = START_DELAY_MS,
    private val settleMs: Long = SETTLE_MS,
    private val madeWaitsMs: List<Long> = MADE_WAITS_MS,
) {
    private val _links = MutableStateFlow(runCatching { store.load() }.getOrDefault(emptyMap()))

    /** Every playlist's tie, by its id. */
    val links: StateFlow<Map<String, SyncLink>> = _links.asStateFlow()

    private val _syncing = MutableStateFlow<Set<String>>(emptySet())

    /** The playlists being brought into step right now. */
    val syncing: StateFlow<Set<String>> = _syncing.asStateFlow()

    private val queue = Channel<String>(Channel.UNLIMITED)
    private val waiting = ConcurrentHashMap.newKeySet<String>()

    /** Playlists turned on by the listener a moment ago, whose first sync should say if it can't be done. */
    private val asked = ConcurrentHashMap.newKeySet<String>()

    /** What each playlist was left as by its last sync, so the sync's own changes don't start it again. */
    private val leftAs = ConcurrentHashMap<String, Any>()

    fun start() {
        // Requests are worked through one at a time, so the account is never asked two things at once.
        scope.launch(io) {
            for (key in queue) {
                waiting.remove(key)
                run(key)
            }
        }
        // Signed in and online: every playlist that's on, brought up to date (and again each time the phone is back).
        scope.launch {
            combine(account, online) { acc, up -> acc?.key.takeIf { up } }
                .distinctUntilChanged()
                .collect { key ->
                    if (key == null) return@collect
                    delay(startDelayMs)
                    links.value.filterValues { it.on }.keys.forEach(::request)
                }
        }
        // A change made here to a playlist that's on goes there once it has settled.
        scope.launch {
            links.map { all -> all.filterValues { it.on }.keys }.distinctUntilChanged().collectLatest { keys ->
                coroutineScope { keys.forEach { key -> launch { watch(key) } } }
            }
        }
        // A playlist deleted here takes its tie with it; its copy in the account stays.
        scope.launch {
            shelf.ids.collect { here ->
                val gone = links.value.keys.filter { it !in here }
                if (gone.isNotEmpty()) change { it - gone.toSet() }
            }
        }
    }

    /** Whether playlists can be kept in step now: an account that can change its playlists is signed in. */
    val available: Boolean get() = account.value != null

    /** The service's name, for saying where a playlist is kept in step; null while none is signed in. */
    val service: String? get() = account.value?.service

    /** Asks for [key] to be brought into step, if it's on; it waits its turn. */
    fun request(key: String) {
        if (links.value[key]?.on != true) return
        if (waiting.add(key)) queue.trySend(key)
    }

    /** A playlist's page opened: brought up to date, if it's on and hasn't been for a minute. */
    fun refresh(key: String) {
        val link = links.value[key] ?: return
        if (link.on && now() - link.at > FRESH_MS) request(key)
    }

    /**
     * Turns [key]'s sync on (and makes its copy in the account, if it has none) or off. On with another
     * account than the one it was kept with, it starts afresh with this one: made there, joined with what's
     * here, nothing taken from either.
     */
    fun setOn(key: String, on: Boolean) {
        if (on) {
            val current = account.value?.key
            change { all ->
                val before = all[key] ?: SyncLink()
                val link = if (before.account != null && current != null && before.account != current) SyncLink() else before
                all + (key to link.copy(on = true, problem = null))
            }
            asked += key
            request(key)
        } else {
            change { all -> all[key]?.let { all + (key to it.copy(on = false, problem = null)) } ?: all }
        }
    }

    /**
     * One of the account's own playlists made one of ONLINE's, kept in step with it: its songs as the
     * account has them.
     */
    suspend fun adopt(remote: PlaylistId): Adopted = withContext(io) {
        val acc = account.value ?: return@withContext Adopted.Failed("Sign in to keep playlists in sync.")
        links.value.entries.firstOrNull { it.value.remote == remote.value && it.value.account == acc.key }?.let { return@withContext Adopted.Ok(it.key) }
        val there = acc.playlists.playlist(remote)
        val got = (there as? Outcome.Success)?.value ?: return@withContext Adopted.Failed(words((there as Outcome.Failure).error, acc.service))
        if (!got.editable) return@withContext Adopted.Failed("This playlist isn't yours to change on ${acc.service}, so it can't be kept in sync. Add its songs to a playlist of your own instead.")
        val tracks = got.entries.map { it.track }
        val id = shelf.create(got.name, tracks)
        leftAs[id] = tracks.map { it.id.value } to got.name
        change { it + (id to SyncLink(remote = remote.value, account = acc.key, on = true, base = tracks.map { t -> t.id.value }.toSet(), name = got.name, at = now())) }
        Adopted.Ok(id)
    }

    /** The account's playlists one of ONLINE's is kept in step with, by the playlist each is kept as. */
    fun linkedRemotes(): Map<String, String> {
        val acc = account.value?.key ?: return emptyMap()
        return links.value.filter { (_, l) -> l.on && l.remote != null && l.account == acc }.entries.associate { (key, l) -> l.remote!! to key }
    }

    // --- One playlist ---------------------------------------------------------------------------------------

    private suspend fun run(key: String) {
        val link = links.value[key] ?: return
        val acc = account.value ?: return
        if (!link.on) return
        if (link.account != null && link.account != acc.key) {
            problem(key, "This playlist is kept in sync with another ${acc.service} account. Sign in to it, or turn Sync off and on to keep it with this one.")
            return
        }
        _syncing.update { it + key }
        try {
            playlist(key, acc, link)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Nothing is lost: what both last agreed on stands, and the next sync starts from there.
            problem(key, "Something went wrong keeping this playlist in sync. It will try again.")
        } finally {
            asked -= key
            _syncing.update { it - key }
        }
    }

    private suspend fun playlist(key: String, acc: SyncAccount, start: SyncLink) {
        val local = shelf.playlist(key).first() ?: return
        var link = start.copy(account = acc.key)
        // Not in the account yet: made there with what it holds now. Its id is kept at once, so it's
        // never made twice.
        if (link.remote == null) {
            val made = acc.playlists.create(local.name, local.entries.map { it.track })
            val remoteId = (made as? Outcome.Success)?.value ?: return note(key, (made as Outcome.Failure).error, acc)
            link = link.copy(remote = remoteId.value)
            change { all -> all[key]?.let { all + (key to it.copy(remote = remoteId.value, account = acc.key)) } ?: all }
        }
        val remoteId = PlaylistId(link.remote!!)
        // A playlist just made can't be read back for a moment (AETHER measured: not at once, whole a second later).
        var there = acc.playlists.playlist(remoteId)
        if (start.remote == null) for (wait in madeWaitsMs) {
            if (there is Outcome.Success) break
            delay(wait)
            there = acc.playlists.playlist(remoteId)
        }
        val remote = (there as? Outcome.Success)?.value ?: return gone(key, (there as Outcome.Failure).error, link, acc)
        if (!remote.editable) {
            // Another account's, now: left as it is here.
            change { all -> all[key]?.let { all + (key to it.copy(on = false, problem = "This playlist can't be changed in this ${acc.service} account, so it's no longer kept in sync.")) } ?: all }
            return
        }
        val entries = local.entries
        val here = entries.map { it.track }.filter { it.source.sourceId == remoteId.sourceId }
        val theirs = remote.entries.associateBy { it.track.id.value }
        val plan = SyncPlan.of(link.base, here.map { it.id.value }, remote.entries.map { it.track.id.value }, link.refused)

        // Its name. The account can answer with the name it had a moment before a rename (seen once by
        // AETHER): that's this phone's rename not shown yet, so it's sent again rather than taken back.
        var name = link.name ?: local.name
        var renamedFrom = link.renamedFrom
        val step = SyncPlan.name(link.name, local.name, remote.name).let {
            if (it is SyncPlan.Name.Pull && it.name == link.renamedFrom) SyncPlan.Name.Push(local.name) else it
        }
        when (step) {
            SyncPlan.Name.Same -> { name = local.name; renamedFrom = null }
            is SyncPlan.Name.Push -> if (acc.playlists.rename(remoteId, step.name) is Outcome.Success) {
                renamedFrom = remote.name.takeIf { it != step.name }
                name = step.name
            }
            is SyncPlan.Name.Pull -> { shelf.rename(key, step.name); name = step.name; renamedFrom = null }
        }

        // There.
        val mine = here.associateBy { it.id.value }
        val added = plan.push.isNotEmpty() && acc.playlists.add(remoteId, plan.push.mapNotNull { mine[it] }) is Outcome.Success
        val taken = plan.unpush.isNotEmpty() && acc.playlists.remove(remoteId, plan.unpush.mapNotNull { theirs[it] }) is Outcome.Success

        // Here: what came there goes at the end, in the account's order.
        if (plan.pull.isNotEmpty()) shelf.add(key, plan.pull.mapNotNull { theirs[it]?.track })
        if (plan.unpull.isNotEmpty()) {
            val drop = plan.unpull.toSet()
            shelf.remove(key, entries.filter { it.track.id.value in drop }.map { it.entryId })
        }

        // What the account holds now, read back if it was changed.
        var pushed = if (added) plan.push.toSet() else emptySet()
        var unpushed = if (taken) plan.unpush.toSet() else emptySet()
        var refused = link.refused - theirs.keys
        var missed = emptySet<String>()
        if (added || taken) {
            val after = (acc.playlists.playlist(remoteId) as? Outcome.Success)?.value?.entries?.map { it.track.id.value }?.toSet()
            if (after == null) {
                // Not known: both steps are made again next time (neither does anything twice).
                pushed = emptySet()
                unpushed = emptySet()
            } else {
                val notKept = pushed - after
                refused = refused + (notKept intersect link.missed)
                missed = notKept - refused
                pushed = pushed intersect after
                unpushed = unpushed - after
            }
        }
        val base = plan.base(pushed = pushed, unpushed = unpushed)
        // What this sync left it as, from what it was and its own changes (read back, it would count a change
        // the listener made meanwhile as the sync's, and never send it).
        val dropped = plan.unpull.toSet()
        leftAs[key] = (entries.map { it.track.id.value }.filter { it !in dropped } + plan.pull.filter { it in theirs }) to
            (if (step is SyncPlan.Name.Pull) step.name else local.name)
        val failed = (plan.push.isNotEmpty() && !added) || (plan.unpush.isNotEmpty() && !taken)
        change { all ->
            all[key]?.let {
                all + (
                    key to it.copy(
                        remote = link.remote, account = acc.key, base = base, name = name, renamedFrom = renamedFrom,
                        refused = refused, missed = missed, at = now(),
                        problem = if (failed) "Some changes didn't reach ${acc.service}. They'll be sent again next time." else null,
                    )
                )
            } ?: all
        }
    }

    // --- Watching for changes made here -----------------------------------------------------------------

    /**
     * Each playlist as it stands, against what its last sync left it as: a change made before this began
     * watching (a song added the moment it was turned on, or while the app was closed) counts as well.
     */
    @OptIn(FlowPreview::class)
    private suspend fun watch(key: String) {
        shelf.playlist(key)
            .map { p -> p?.let { it.entries.map { e -> e.track.id.value } to it.name } }
            .distinctUntilChanged()
            .debounce(settleMs)
            .filter { it != null && it != leftAs[key] }
            .collect { request(key) }
    }

    // --- When it can't be done ----------------------------------------------------------------------------

    /**
     * The account's copy couldn't be read: gone, or not now. A playlist deleted in the account doesn't read
     * as missing (AETHER measured: its page reads as unreadable, as a moment's trouble does), so one that has
     * been in step before is looked for in the account's library: not listed there, it's gone. One never yet
     * in step isn't judged so, since a playlist just made can't be read for a moment either.
     */
    private suspend fun gone(key: String, error: PodiumError, link: SyncLink, acc: SyncAccount) {
        // Never yet in step, it's never judged gone: it would be made a second time.
        val missing = link.at > 0 && link.remote != null &&
            (error is PodiumError.NotFound || (error is PodiumError.Server && !listed(acc, link.remote)))
        if (missing) {
            change { all ->
                all[key]?.let {
                    all + (key to SyncLink(problem = "This playlist is gone from ${acc.service}. It stays here; turn Sync on to make it there again."))
                } ?: all
            }
        } else {
            note(key, error, acc)
        }
    }

    /** Whether the account's library lists [remote]; when the library can't be read, it's taken to. */
    private suspend fun listed(acc: SyncAccount, remote: String): Boolean {
        val all = (acc.library?.playlists(0, LIBRARY_LIMIT) as? Outcome.Success)?.value?.takeIf { it.isNotEmpty() } ?: return true
        return all.any { it.id.value == remote || it.id.providerKey.removePrefix("VL") == PlaylistId(remote).providerKey.removePrefix("VL") }
    }

    private fun note(key: String, error: PodiumError, acc: SyncAccount) {
        // A passing trouble is only said when the listener has just turned it on, or for a sign-in to do.
        val auth = error is PodiumError.AuthRequired || error is PodiumError.AuthExpired
        if (auth || key in asked) problem(key, words(error, acc.service))
    }

    private fun words(error: PodiumError, service: String): String = when (error) {
        is PodiumError.AuthRequired, is PodiumError.AuthExpired -> "Sign in to $service again to keep this playlist in sync."
        is PodiumError.NotFound -> "$service doesn't have this playlist any more."
        else -> "Couldn't reach $service. It will sync when it can."
    }

    private fun problem(key: String, text: String) = change { all -> all[key]?.let { all + (key to it.copy(problem = text)) } ?: all }

    // --- Kept on the phone ----------------------------------------------------------------------------

    private fun change(transform: (Map<String, SyncLink>) -> Map<String, SyncLink>) {
        val next = synchronized(this) {
            val after = transform(_links.value)
            _links.value = after
            after
        }
        scope.launch(io) { save(next) }
    }

    @Synchronized
    private fun save(all: Map<String, SyncLink>) {
        if (all != _links.value) return
        runCatching { store.save(all) }
    }

    companion object {
        /** After the app opens: its first screens come first. */
        const val START_DELAY_MS = 6_000L

        /** A change here is sent once nothing more has changed for this long. */
        const val SETTLE_MS = 2_000L

        /** A playlist synced this recently isn't asked again for its page being opened. */
        const val FRESH_MS = 60_000L

        /** Waits before reading back a playlist just made in the account. */
        val MADE_WAITS_MS = listOf(1_000L, 2_000L, 4_000L)

        private const val LIBRARY_LIMIT = 500
    }
}

/** The ties kept in a file of their own (JSON), written whole to a new file and moved into place. */
class FileSyncLinks(private val file: File) : SyncLinks {
    override fun load(): Map<String, SyncLink> {
        if (!file.exists()) return emptyMap()
        val root = Json.parseToJsonElement(file.readText()).jsonObject
        return root.mapValues { (_, v) ->
            val o = v.jsonObject
            SyncLink(
                remote = o.text("remote"),
                account = o.text("account"),
                on = o["on"]?.jsonPrimitive?.booleanOrNull ?: false,
                base = o.texts("base"),
                name = o.text("name"),
                renamedFrom = o.text("renamedFrom"),
                refused = o.texts("refused"),
                missed = o.texts("missed"),
                at = o["at"]?.jsonPrimitive?.longOrNull ?: 0,
                problem = o.text("problem"),
            )
        }
    }

    override fun save(all: Map<String, SyncLink>) {
        val json = JsonObject(
            all.mapValues { (_, l) ->
                buildJsonObject {
                    put("remote", l.remote)
                    put("account", l.account)
                    put("on", l.on)
                    put("base", JsonArray(l.base.map(::JsonPrimitive)))
                    put("name", l.name)
                    put("renamedFrom", l.renamedFrom)
                    put("refused", JsonArray(l.refused.map(::JsonPrimitive)))
                    put("missed", JsonArray(l.missed.map(::JsonPrimitive)))
                    put("at", l.at)
                    put("problem", l.problem)
                }
            },
        )
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, file.name + ".new")
        temp.writeText(json.toString())
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
    }

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun JsonObject.texts(key: String): Set<String> =
        (get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { s -> s.isNotEmpty() } }?.toSet().orEmpty()
}
