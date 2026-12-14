package app.podium.transfer

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import app.podium.core.database.OnlineLibraryStore
import app.podium.core.model.PlaylistId
import app.podium.core.model.SourceId
import app.podium.core.model.Track
import app.podium.core.transfer.Adopted
import app.podium.core.transfer.FileSyncLinks
import app.podium.core.transfer.PlaylistSync
import app.podium.core.transfer.SyncAccount
import app.podium.core.transfer.SyncShelf
import app.podium.core.transfer.SyncedEntry
import app.podium.core.transfer.SyncedPlaylist
import app.podium.feature.online.PlaylistSyncStatus
import app.podium.feature.online.SyncedHere
import app.podium.sources.api.AuthState
import app.podium.sources.api.MusicEnvironment
import app.podium.sources.api.SourceRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import java.io.File

/**
 * ONLINE's own playlists kept in step with the signed-in account's (D-115): the app's side of
 * [PlaylistSync]. Only ONLINE's playlists are ever kept in step; local playlists and local music
 * never reach the account (D-34).
 */
class OnlinePlaylistSync(
    context: Context,
    scope: CoroutineScope,
    private val registry: SourceRegistry,
    private val store: OnlineLibraryStore,
) {
    private val shelf = object : SyncShelf {
        override fun playlist(id: String): Flow<SyncedPlaylist?> = store.playlist(id).map { d ->
            d?.let { SyncedPlaylist(it.info.id, it.info.name, it.entries.map { e -> SyncedEntry(e.entryId, e.track) }) }
        }

        override val ids: Flow<Set<String>> = store.playlists().map { all -> all.map { it.id }.toSet() }

        override suspend fun create(name: String, tracks: List<Track>): String {
            val source = tracks.firstOrNull()?.source?.sourceId ?: registry.ordered(MusicEnvironment.ONLINE).firstOrNull()?.descriptor?.id ?: SourceId("online")
            return store.createPlaylist(name, source, tracks)
        }

        override suspend fun add(id: String, tracks: List<Track>) {
            store.add(id, tracks)
        }

        override suspend fun remove(id: String, entryIds: List<Long>) = entryIds.forEach { store.remove(id, it) }

        override suspend fun rename(id: String, name: String) = store.rename(id, name)
    }

    /** The signed-in online account that can change its playlists, if there's one. */
    private val account: StateFlow<SyncAccount?> = registry.connectedSources
        .map { all ->
            val signedIn = all.firstOrNull { it.enabled && it.descriptor.environment == MusicEnvironment.ONLINE }
                ?.let { c -> (c.authenticationState as? AuthState.SignedIn)?.let { c.descriptor.id to it.accountKey } }
                ?: return@map null
            val source = registry.get(signedIn.first) ?: return@map null
            val playlists = source.accountPlaylists ?: return@map null
            SyncAccount("${signedIn.first.value}:${signedIn.second}", source.descriptor.displayName, playlists, source.accountLibrary)
        }
        .distinctUntilChanged { a, b -> a?.key == b?.key && a?.playlists === b?.playlists }
        .stateIn(scope, SharingStarted.Eagerly, null)

    val sync = PlaylistSync(
        scope = scope,
        shelf = shelf,
        store = FileSyncLinks(File(context.filesDir, "playlist-sync.json")),
        account = account,
        online = connected(context),
    )

    fun start() = sync.start()

    /** How ONLINE's playlist [id] stands with the account; null while none is signed in. Opening it brings it up to date. */
    fun status(id: String): Flow<PlaylistSyncStatus?> =
        combine(account, sync.links, sync.syncing) { acc, links, syncing ->
            acc ?: return@combine null
            val link = links[id]
            PlaylistSyncStatus(service = acc.service, on = link?.on == true, syncing = id in syncing, problem = link?.problem)
        }.distinctUntilChanged().onStart { sync.refresh(id) }

    fun setOn(id: String, on: Boolean) = sync.setOn(id, on)

    val available: Boolean get() = account.value != null

    suspend fun keepHere(id: PlaylistId): SyncedHere = when (val r = sync.adopt(id)) {
        is Adopted.Ok -> SyncedHere.Ok(r.id, store.playlist(r.id).first()?.info?.name ?: "Playlist")
        is Adopted.Failed -> SyncedHere.Failed(r.reason)
    }

    private companion object {
        /** Whether the phone has a network with the internet on it, as it changes. */
        fun connected(context: Context): Flow<Boolean> = callbackFlow {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            if (cm == null) {
                trySend(true)
                awaitClose {}
                return@callbackFlow
            }
            fun now(): Boolean = cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { trySend(now()) }
                override fun onLost(network: Network) { trySend(now()) }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { trySend(now()) }
            }
            trySend(now())
            runCatching { cm.registerDefaultNetworkCallback(callback) }.onFailure { trySend(true) }
            awaitClose { runCatching { cm.unregisterNetworkCallback(callback) } }
        }.distinctUntilChanged()
    }
}
