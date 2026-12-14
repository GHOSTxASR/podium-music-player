package app.podium.player.service

import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import java.io.File

/**
 * Where the player's bytes come from (D-111), under the queue's resolver:
 *
 * - a whole online file the source vouches for ([app.podium.sources.api.PlayableMedia.cacheable]; the
 *   resolver marks it with its cache key) goes through the stream cache, so a retry, a seek back or the
 *   song again soon reads what was already fetched instead of fetching it again;
 * - everything else (music on the phone, manifests, live stations, a stream without a key) is read as
 *   before, never cached.
 *
 * googlevideo's streams are fetched as bounded ranges either way ([ChunkedDataSource]).
 */
@UnstableApi
internal class StreamDataSourceFactory(context: Context, private val cache: Cache?) : DataSource.Factory {
    private val direct: DataSource.Factory = DefaultDataSource.Factory(
        context,
        // No user agent of its own: a source's own (in the stream's headers) is what's sent.
        ChunkedDataSource.Factory(DefaultHttpDataSource.Factory()),
    )
    private val cached: DataSource.Factory? = cache?.let {
        CacheDataSource.Factory()
            .setCache(it)
            .setUpstreamDataSourceFactory(direct)
            // A cache that can't be read or written never stops a song: it's read from the network instead.
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    override fun createDataSource(): DataSource = RoutingDataSource(direct.createDataSource(), cached?.createDataSource())

    /** Opens each request through the cache or straight from where it is, as the request is marked. */
    private class RoutingDataSource(private val direct: DataSource, private val cached: DataSource?) : DataSource {
        private var open: DataSource? = null

        override fun addTransferListener(transferListener: TransferListener) {
            direct.addTransferListener(transferListener)
            cached?.addTransferListener(transferListener)
        }

        override fun open(dataSpec: DataSpec): Long {
            val through = cached?.takeIf { dataSpec.key != null && dataSpec.uri.scheme.let { it == "https" || it == "http" } } ?: direct
            open = through
            return through.open(dataSpec)
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int = requireNotNull(open).read(buffer, offset, length)

        override fun getUri(): Uri? = open?.uri

        override fun getResponseHeaders(): Map<String, List<String>> = open?.responseHeaders ?: emptyMap()

        override fun close() {
            val closing = open
            open = null
            closing?.close()
        }
    }
}

/**
 * The stream cache (D-111): songs heard online, kept in the app's cache directory (which the phone may
 * clear when it needs room) up to [MAX_BYTES], the least recently heard dropped first. One per process.
 */
@UnstableApi
object StreamCache {
    /** About fifty songs at YouTube Music's usual rates. */
    const val MAX_BYTES = 256L * 1024 * 1024

    fun create(context: Context): Cache = SimpleCache(
        File(context.cacheDir, "streams"),
        LeastRecentlyUsedCacheEvictor(MAX_BYTES),
        StandaloneDatabaseProvider(context),
    )
}
