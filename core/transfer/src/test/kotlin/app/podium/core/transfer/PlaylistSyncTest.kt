package app.podium.core.transfer

import app.podium.core.common.Outcome
import app.podium.core.common.PodiumError
import app.podium.core.model.PlaylistId
import app.podium.core.model.SourceId
import app.podium.core.model.Track
import app.podium.sources.api.AccountPlaylist
import app.podium.sources.api.AccountPlaylistEntry
import app.podium.sources.api.AccountPlaylistsFacet
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import java.nio.file.Files as NioFiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** ONLINE's playlists kept in step with the account's (D-115). */
class PlaylistSyncTest {
    private class Shelf : SyncShelf {
        val state = MutableStateFlow<Map<String, SyncedPlaylist>>(emptyMap())
        private var nextEntry = 1L
        override fun playlist(id: String): Flow<SyncedPlaylist?> = state.map { it[id] }
        override val ids: Flow<Set<String>> = state.map { it.keys }
        override suspend fun create(name: String, tracks: List<Track>): String {
            val id = "p${state.value.size + 1}"
            state.update { it + (id to SyncedPlaylist(id, name, tracks.map { t -> SyncedEntry(nextEntry++, t) })) }
            return id
        }
        override suspend fun add(id: String, tracks: List<Track>) = state.update { m ->
            val p = m.getValue(id)
            m + (id to p.copy(entries = p.entries + tracks.map { SyncedEntry(nextEntry++, it) }))
        }
        override suspend fun remove(id: String, entryIds: List<Long>) = state.update { m ->
            val p = m.getValue(id)
            m + (id to p.copy(entries = p.entries.filter { it.entryId !in entryIds }))
        }
        override suspend fun rename(id: String, name: String) = state.update { m -> m + (id to m.getValue(id).copy(name = name)) }
        fun songs(id: String) = state.value.getValue(id).entries.map { it.track.title }
    }

    private class Remote(var name: String, val songs: MutableList<Track>, val editable: Boolean = true)

    private class Account : AccountPlaylistsFacet {
        val lists = LinkedHashMap<String, Remote>()
        val refuse = HashSet<String>()
        var made = 0
        var unreadable = false
        override suspend fun playlist(id: PlaylistId): Outcome<AccountPlaylist> =
            if (unreadable) Outcome.Failure(PodiumError.NotFound("playlist")) else lists[id.value]?.let { r -> Outcome.Success(AccountPlaylist(id, r.name, r.songs.mapIndexed { i, t -> AccountPlaylistEntry(t, "e$i") }, r.editable)) }
                ?: Outcome.Failure(PodiumError.NotFound("playlist"))
        override suspend fun create(name: String, tracks: List<Track>): Outcome<PlaylistId> {
            val id = PlaylistId.of(SourceId("ytmusic"), "PL${++made}")
            lists[id.value] = Remote(name, tracks.filter { it.id.value !in refuse }.toMutableList())
            return Outcome.Success(id)
        }
        override suspend fun add(id: PlaylistId, tracks: List<Track>): Outcome<Unit> {
            val r = lists[id.value] ?: return Outcome.Failure(PodiumError.NotFound("playlist"))
            tracks.filter { it.id.value !in refuse && r.songs.none { s -> s.id == it.id } }.forEach { r.songs += it }
            return Outcome.Success(Unit)
        }
        override suspend fun remove(id: PlaylistId, entries: List<AccountPlaylistEntry>): Outcome<Unit> {
            val r = lists[id.value] ?: return Outcome.Failure(PodiumError.NotFound("playlist"))
            r.songs.removeAll { s -> entries.any { it.track.id == s.id } }
            return Outcome.Success(Unit)
        }
        override suspend fun rename(id: PlaylistId, name: String): Outcome<Unit> {
            lists[id.value]?.name = name
            return Outcome.Success(Unit)
        }
    }

    private class Memory : SyncLinks {
        var saved: Map<String, SyncLink> = emptyMap()
        override fun load() = saved
        override fun save(all: Map<String, SyncLink>) { saved = all }
    }

    private val a = song("ytm:aaaaaaaaaaa", "Alpha", listOf("A"))
    private val b = song("ytm:bbbbbbbbbbb", "Beta", listOf("B"))
    private val c = song("ytm:ccccccccccc", "Gamma", listOf("C"))
    private val d = song("ytm:ddddddddddd", "Delta", listOf("D"))

    /** The sync's own scope on the test's clock: the test's background scope doesn't move with advanceUntilIdle. */
    private class World(scope: TestScope) {
        val job = Job()
        val shelf = Shelf()
        val account = Account()
        val signedIn = MutableStateFlow<SyncAccount?>(SyncAccount("me", "YouTube Music", account, null))
        val sync = PlaylistSync(
            CoroutineScope(StandardTestDispatcher(scope.testScheduler) + job), shelf, Memory(), signedIn, MutableStateFlow(true),
            now = { scope.testScheduler.currentTime + 1 },
            io = StandardTestDispatcher(scope.testScheduler),
            startDelayMs = 0, settleMs = 10, madeWaitsMs = listOf(10),
        ).also { it.start() }
    }

    private fun world(body: suspend TestScope.(World) -> Unit) = runTest {
        val w = World(this)
        try { body(w) } finally { w.job.cancel() }
    }

    @Test fun `turned on, a playlist is made in the account with its songs, and both agree`() = world { w ->
        val id = w.shelf.create("Mix", listOf(a, b))
        w.sync.setOn(id, true)
        advanceUntilIdle()
        val link = w.sync.links.value.getValue(id)
        val remote = w.account.lists.getValue(link.remote!!)
        assertEquals(listOf("Alpha", "Beta"), remote.songs.map { it.title })
        assertEquals("Mix", remote.name)
        assertEquals(setOf(a.id.value, b.id.value), link.base)
        assertEquals("me", link.account)
        assertNull(link.problem)
        assertEquals(1, w.account.made, "made once, never twice")
    }

    @Test fun `what either side gains or lets go goes to the other`() = world { w ->
        val id = w.shelf.create("Mix", listOf(a, b))
        w.sync.setOn(id, true)
        advanceUntilIdle()
        val remote = w.account.lists.getValue(w.sync.links.value.getValue(id).remote!!)
        // Here: C added. There: B taken out, D added.
        w.shelf.add(id, listOf(c))
        remote.songs.remove(b)
        remote.songs += d
        advanceUntilIdle()
        assertEquals(listOf("Alpha", "Gamma", "Delta"), w.shelf.songs(id))
        assertEquals(listOf("Alpha", "Delta", "Gamma"), remote.songs.map { it.title })
    }

    @Test fun `a rename on either side goes to the other`() = world { w ->
        val id = w.shelf.create("Mix", listOf(a))
        w.sync.setOn(id, true)
        advanceUntilIdle()
        val remote = w.account.lists.getValue(w.sync.links.value.getValue(id).remote!!)
        w.shelf.rename(id, "Morning")
        advanceUntilIdle()
        assertEquals("Morning", remote.name)
        remote.name = "Evening"
        w.sync.request(id)
        advanceUntilIdle()
        assertEquals("Evening", w.shelf.state.value.getValue(id).name)
    }

    @Test fun `a song the account won't take stays here only, and isn't offered for ever`() = world { w ->
        w.account.refuse += c.id.value
        val id = w.shelf.create("Mix", listOf(a))
        w.sync.setOn(id, true)
        advanceUntilIdle()
        w.shelf.add(id, listOf(c))
        advanceUntilIdle()
        w.sync.request(id)
        advanceUntilIdle()
        val link = w.sync.links.value.getValue(id)
        assertTrue(c.id.value in link.refused, "refused once it missed twice")
        assertEquals(listOf("Alpha", "Gamma"), w.shelf.songs(id), "kept here")
    }

    @Test fun `another account signed in writes nothing and says why`() = world { w ->
        val id = w.shelf.create("Mix", listOf(a))
        w.sync.setOn(id, true)
        advanceUntilIdle()
        w.signedIn.value = SyncAccount("someone else", "YouTube Music", w.account, null)
        w.shelf.add(id, listOf(b))
        advanceUntilIdle()
        assertEquals(listOf("Alpha"), w.account.lists.values.single().songs.map { it.title })
        assertTrue(w.sync.links.value.getValue(id).problem!!.contains("another"))
    }

    @Test fun `an account's own playlist becomes one of ONLINE's, kept in step, and another's doesn't`() = world { w ->
        val mine = PlaylistId.of(SourceId("ytmusic"), "PLmine")
        val theirs = PlaylistId.of(SourceId("ytmusic"), "PLtheirs")
        w.account.lists[mine.value] = Remote("Road", mutableListOf(a, b))
        w.account.lists[theirs.value] = Remote("Charts", mutableListOf(c), editable = false)
        val ok = assertIs<Adopted.Ok>(w.sync.adopt(mine))
        assertEquals(listOf("Alpha", "Beta"), w.shelf.songs(ok.id))
        assertEquals(mine.value, w.sync.links.value.getValue(ok.id).remote)
        assertEquals(ok, w.sync.adopt(mine), "the same playlist adopted again is the same copy")
        assertTrue(assertIs<Adopted.Failed>(w.sync.adopt(theirs)).reason.contains("isn't yours"))
        assertEquals(mapOf(mine.value to ok.id), w.sync.linkedRemotes())
    }

    @Test fun `a copy gone from the account ends the sync, and the playlist stays`() = world { w ->
        val id = w.shelf.create("Mix", listOf(a))
        w.sync.setOn(id, true)
        advanceUntilIdle()
        w.account.lists.clear()
        w.sync.request(id)
        advanceUntilIdle()
        val link = w.sync.links.value.getValue(id)
        assertFalse(link.on)
        assertNull(link.remote)
        assertNotNull(link.problem)
        assertEquals(listOf("Alpha"), w.shelf.songs(id))
    }

    @Test fun `a playlist just made that can't be read yet is never made twice`() = world { w ->
        val id = w.shelf.create("Mix", listOf(a))
        w.account.unreadable = true
        w.sync.setOn(id, true)
        advanceUntilIdle()
        val link = w.sync.links.value.getValue(id)
        assertTrue(link.on)
        assertNotNull(link.remote, "its copy is kept")
        w.account.unreadable = false
        w.sync.request(id)
        advanceUntilIdle()
        assertEquals(1, w.account.made)
        assertNull(w.sync.links.value.getValue(id).problem)
    }

    @Test fun `ties outlive the app`() {
        val file = NioFiles.createTempFile("sync", ".json").toFile().also { it.delete(); it.deleteOnExit() }
        val link = SyncLink(remote = "ytmusic|PL1", account = "me", on = true, base = setOf("x", "y"), name = "Mix", at = 5, problem = "Couldn't reach it")
        FileSyncLinks(file).save(mapOf("p1" to link))
        assertEquals(mapOf("p1" to link), FileSyncLinks(file).load())
    }
}
