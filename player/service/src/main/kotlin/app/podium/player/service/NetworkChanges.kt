package app.podium.player.service

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * The phone's default network changing to another one (D-111): Wi-Fi to mobile data, one Wi-Fi to
 * another. Not the first network seen, and not the same one coming back.
 */
object NetworkChanges {
    fun of(context: Context): Flow<Unit> = callbackFlow {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: run {
            close()
            return@callbackFlow
        }
        var last: Network? = null
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val previous = last
                last = network
                if (previous != null && previous != network) trySend(Unit)
            }
        }
        runCatching { connectivity.registerDefaultNetworkCallback(callback) }.onFailure {
            close()
            return@callbackFlow
        }
        awaitClose { runCatching { connectivity.unregisterNetworkCallback(callback) } }
    }
}
